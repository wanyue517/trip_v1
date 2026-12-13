import AVFoundation
import Foundation
import Observation
import Speech

@MainActor
@Observable
public final class SpeechCaptureManager {
    public var isListening = false
    public var transcript = ""

    private let speechRecognizer = SFSpeechRecognizer(locale: Locale(identifier: "zh-CN"))
    private let audioQueue = DispatchQueue(label: "com.qinglv.speech.audio", qos: .userInitiated)
    private let audioEngine = AVAudioEngine()
    private var recognitionRequest: SFSpeechAudioBufferRecognitionRequest?
    private var recognitionTask: SFSpeechRecognitionTask?
    private var activeSessionToken = UUID()

    public init() {}

    /// Starts speech recognition immediately without blocking the main thread so hold-to-speak responds in 0ms.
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
                    }
                }
            }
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
        guard let speechRecognizer, speechRecognizer.isAvailable else { return }
        audioQueue.async { [weak self] in
            guard let self else { return }
            self.teardownEngineSync()

            do {
                let audioSession = AVAudioSession.sharedInstance()
                try audioSession.setCategory(.record, mode: .measurement, options: .duckOthers)
                try audioSession.setActive(true, options: .notifyOthersOnDeactivation)

                let request = SFSpeechAudioBufferRecognitionRequest()
                request.shouldReportPartialResults = true

                let inputNode = self.audioEngine.inputNode
                let recordingFormat = inputNode.outputFormat(forBus: 0)
                inputNode.removeTap(onBus: 0)
                inputNode.installTap(onBus: 0, bufferSize: 1024, format: recordingFormat) { buffer, _ in
                    request.append(buffer)
                }

                self.audioEngine.prepare()
                try self.audioEngine.start()

                let task = speechRecognizer.recognitionTask(with: request) { [weak self] result, error in
                    guard let self else { return }
                    let text = result?.bestTranscription.formattedString
                    let isFinal = result?.isFinal ?? false
                    Task { @MainActor in
                        guard self.activeSessionToken == sessionToken else { return }
                        if let text {
                            self.transcript = text
                        }
                        if error != nil || isFinal {
                            self.stopAudioEngineAsync()
                        }
                    }
                }

                Task { @MainActor in
                    guard self.activeSessionToken == sessionToken, self.isListening else {
                        self.stopAudioEngineAsync()
                        return
                    }
                    self.recognitionRequest = request
                    self.recognitionTask = task
                }
            } catch {
                self.teardownEngineSync()
            }
        }
    }

    private func stopAudioEngineAsync() {
        let req = recognitionRequest
        let task = recognitionTask
        recognitionRequest = nil
        recognitionTask = nil
        audioQueue.async { [weak self] in
            req?.endAudio()
            task?.cancel()
            self?.teardownEngineSync()
        }
    }

    private nonisolated func teardownEngineSync() {
        if audioEngine.isRunning {
            audioEngine.stop()
            audioEngine.inputNode.removeTap(onBus: 0)
        }
    }
}
