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
    private var committedSegments: [String] = []
    private var currentUtterance = ""
    private var lastPartialAt: Date?

    public init() {}

    /// True when both Speech Recognition and Microphone permissions are already granted,
    /// allowing 0ms audio capture on touchesBegan with zero permission-alert risk on quick taps.
    public var isAuthorizedForInstantStart: Bool {
        SFSpeechRecognizer.authorizationStatus() == .authorized
            && AVAudioApplication.shared.recordPermission == .granted
    }

    /// Warms up SFSpeechRecognizer and (if already authorized) AVAudioSession + AVAudioEngine off the main thread
    /// so subsequent hold-to-speak starts in ~30-50ms instead of ~700-1000ms.
    public func prewarm() {
        let speechAuthed = SFSpeechRecognizer.authorizationStatus() == .authorized
        let micAuthed = AVAudioApplication.shared.recordPermission == .granted
        audio.prewarm(prepareAudioHardware: speechAuthed && micAuthed)
    }

    public func startListening() {
        let token = UUID()
        activeSessionToken = token
        committedSegments = []
        currentUtterance = ""
        lastPartialAt = nil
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
        stopAudioEngineAsync(deactivateSession: false)
    }

    public func cancel() {
        isListening = false
        activeSessionToken = UUID()
        committedSegments = []
        currentUtterance = ""
        lastPartialAt = nil
        transcript = ""
        stopAudioEngineAsync(deactivateSession: false)
    }

    /// Call on view disappear to cleanly deactivate AVAudioSession and restore other audio apps.
    public func releaseAudioSession() {
        isListening = false
        activeSessionToken = UUID()
        stopAudioEngineAsync(deactivateSession: true)
    }

    private func startEngineAsync(sessionToken: UUID) {
        audio.start { [weak self] text, isFinal, hasError in
            Task { @MainActor in
                guard let self, self.activeSessionToken == sessionToken else { return }
                self.mergeIncomingTranscript(text, isFinal: isFinal)
                if hasError {
                    self.stopListening()
                }
            }
        }
    }

    /// Preserves prior sentences when iOS SFSpeechRecognizer resets its partial buffer after a pause.
    private func mergeIncomingTranscript(_ rawText: String?, isFinal: Bool) {
        let now = Date()
        let incoming = (rawText ?? "").trimmingCharacters(in: .whitespacesAndNewlines)

        if incoming.isEmpty {
            if !currentUtterance.isEmpty {
                committedSegments.append(currentUtterance)
                currentUtterance = ""
            }
            rebuildTranscript()
            return
        }

        if !currentUtterance.isEmpty {
            let pauseElapsed = lastPartialAt.map { now.timeIntervalSince($0) } ?? 0
            let sharedPrefixLen = commonPrefixLength(currentUtterance, incoming)
            let looksLikeResetAfterPause =
                (pauseElapsed >= 0.7 && sharedPrefixLen == 0)
                || (currentUtterance.count >= 4 && incoming.count + 2 < currentUtterance.count && sharedPrefixLen < 2)
                || (currentUtterance.count >= 5 && sharedPrefixLen == 0 && !incoming.contains(currentUtterance))

            if looksLikeResetAfterPause {
                committedSegments.append(currentUtterance)
            }
        }

        currentUtterance = incoming
        lastPartialAt = now

        if isFinal && !currentUtterance.isEmpty {
            committedSegments.append(currentUtterance)
            currentUtterance = ""
        }
        rebuildTranscript()
    }

    private func rebuildTranscript() {
        var parts = committedSegments
        if !currentUtterance.isEmpty {
            parts.append(currentUtterance)
        }
        transcript = parts.joined(separator: "，")
    }

    private func commonPrefixLength(_ a: String, _ b: String) -> Int {
        zip(a, b).prefix { $0 == $1 }.count
    }

    private func stopAudioEngineAsync(deactivateSession: Bool) {
        audio.stop(deactivateSession: deactivateSession)
    }
}

// Only the serial queue touches the speech and audio objects, including prewarming and reuse.
private final class SpeechAudioWorker: @unchecked Sendable {
    private let queue = DispatchQueue(label: "com.qinglv.speech.audio", qos: .userInteractive)
    private var recognizer: SFSpeechRecognizer?
    private var engine: AVAudioEngine?
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?
    private var isSessionConfigured = false

    func prewarm(prepareAudioHardware: Bool) {
        queue.async { [self] in
            if recognizer == nil {
                recognizer = SFSpeechRecognizer(locale: Locale(identifier: "zh-CN"))
            }
            guard prepareAudioHardware else { return }
            do {
                try ensureAudioSessionActive()
                let eng = engine ?? AVAudioEngine()
                _ = eng.inputNode.outputFormat(forBus: 0)
                eng.prepare()
                self.engine = eng
            } catch {
                // Best-effort prewarm; start() will retry cleanly.
            }
        }
    }

    func start(update: @escaping @Sendable (String?, Bool, Bool) -> Void) {
        queue.async { [self] in
            teardown(deactivateSession: false)
            if recognizer == nil {
                recognizer = SFSpeechRecognizer(locale: Locale(identifier: "zh-CN"))
            }
            guard let recognizer, recognizer.isAvailable else {
                update(nil, false, true)
                return
            }
            do {
                try ensureAudioSessionActive()
                let eng = engine ?? AVAudioEngine()
                self.engine = eng

                let input = eng.inputNode
                input.removeTap(onBus: 0)
                let format = input.outputFormat(forBus: 0)
                guard format.channelCount > 0, format.sampleRate > 0 else {
                    update(nil, false, true)
                    return
                }

                let request = SFSpeechAudioBufferRecognitionRequest()
                request.shouldReportPartialResults = true
                if recognizer.supportsOnDeviceRecognition {
                    request.requiresOnDeviceRecognition = true
                }
                input.installTap(onBus: 0, bufferSize: 1024, format: format) { buffer, _ in
                    request.append(buffer)
                }
                self.request = request
                if !eng.isRunning {
                    eng.prepare()
                    try eng.start()
                }
                task = recognizer.recognitionTask(with: request) { result, error in
                    update(result?.bestTranscription.formattedString, result?.isFinal == true, error != nil)
                }
            } catch {
                teardown(deactivateSession: true)
                update(nil, false, true)
            }
        }
    }

    func stop(deactivateSession: Bool) {
        queue.async { [self] in teardown(deactivateSession: deactivateSession) }
    }

    private func ensureAudioSessionActive() throws {
        let session = AVAudioSession.sharedInstance()
        if !isSessionConfigured {
            try session.setCategory(.playAndRecord, mode: .measurement, options: [.duckOthers, .defaultToSpeaker, .allowBluetooth])
            isSessionConfigured = true
        }
        try session.setActive(true)
    }

    private func teardown(deactivateSession: Bool) {
        if let eng = engine {
            eng.inputNode.removeTap(onBus: 0)
            if eng.isRunning {
                eng.stop()
            }
        }
        request?.endAudio()
        task?.cancel()
        request = nil
        task = nil
        if deactivateSession {
            engine = nil
            isSessionConfigured = false
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        }
    }
}
