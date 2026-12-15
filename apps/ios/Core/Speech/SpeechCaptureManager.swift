import AVFoundation
import Foundation
import Observation
import Speech

@MainActor
@Observable
public final class SpeechCaptureManager {
    public var isListening = false
    public var transcript = ""

    private let audio = SpeechAudioWorker()
    private var activeSessionToken = UUID()

    public init() {}

    public func startListening() {
        let token = UUID()
        activeSessionToken = token
        transcript = ""
        isListening = true

        let status = SFSpeechRecognizer.authorizationStatus()
        if status == .authorized {
            startEngineAsync(sessionToken: token)
        } else if status == .notDetermined {
            SFSpeechRecognizer.requestAuthorization { [weak self] authStatus in
                Task { @MainActor in
                    guard let self, self.isListening, self.activeSessionToken == token else { return }
                    if authStatus == .authorized {
                        self.startEngineAsync(sessionToken: token)
                    } else {
                        self.isListening = false
                    }
                }
            }
        } else {
            isListening = false
        }
    }

    public func stopListening() {
        isListening = false
        activeSessionToken = UUID()
        stopAudioEngineAsync()
    }

    public func cancel() {
        isListening = false
        activeSessionToken = UUID()
        transcript = ""
        stopAudioEngineAsync()
    }

    private func startEngineAsync(sessionToken: UUID) {
        audio.start { [weak self] text, finished in
            Task { @MainActor in
                guard let self, self.activeSessionToken == sessionToken else { return }
                if let text { self.transcript = text }
                if finished { self.stopListening() }
            }
        }
    }

    private func stopAudioEngineAsync() {
        audio.stop()
    }
}

// Only the serial queue touches the speech and audio objects, including lazy initialization.
private final class SpeechAudioWorker: @unchecked Sendable {
    private let queue = DispatchQueue(label: "com.qinglv.speech.audio", qos: .userInitiated)
    private lazy var recognizer = SFSpeechRecognizer(locale: Locale(identifier: "zh-CN"))
    private var engine: AVAudioEngine?
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?

    func start(update: @escaping @Sendable (String?, Bool) -> Void) {
        queue.async { [self] in
            teardown()
            guard let recognizer, recognizer.isAvailable else {
                update(nil, true)
                return
            }
            do {
                let session = AVAudioSession.sharedInstance()
                try session.setCategory(.record, mode: .measurement, options: .duckOthers)
                try session.setActive(true)
                let engine = AVAudioEngine()
                let input = engine.inputNode
                let format = input.outputFormat(forBus: 0)
                guard format.channelCount > 0, format.sampleRate > 0 else {
                    try? session.setActive(false, options: .notifyOthersOnDeactivation)
                    update(nil, true)
                    return
                }

                let request = SFSpeechAudioBufferRecognitionRequest()
                request.shouldReportPartialResults = true
                input.installTap(onBus: 0, bufferSize: 1024, format: format) { buffer, _ in
                    request.append(buffer)
                }
                self.engine = engine
                self.request = request
                engine.prepare()
                try engine.start()
                task = recognizer.recognitionTask(with: request) { result, error in
                    update(result?.bestTranscription.formattedString, error != nil || result?.isFinal == true)
                }
            } catch {
                teardown()
                update(nil, true)
            }
        }
    }

    func stop() {
        queue.async { [self] in teardown() }
    }

    private func teardown() {
        guard let engine else { return }
        engine.stop()
        engine.inputNode.removeTap(onBus: 0)
        request?.endAudio()
        task?.cancel()
        self.engine = nil
        request = nil
        task = nil
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
}
