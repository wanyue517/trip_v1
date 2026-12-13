import AVFoundation
import Foundation
import Observation
import Speech

@MainActor
@Observable
public final class SpeechCaptureManager {
    public var isListening = false
    public var transcript = ""
    public var statusText = "正在聆听 · 实时转写中"
    public var hintText = "松开话筒结束录音，可直接修改转写文字"

    private let speechRecognizer = SFSpeechRecognizer(locale: Locale(identifier: "zh-CN"))
    private let audioEngine = AVAudioEngine()
    private var recognitionRequest: SFSpeechAudioBufferRecognitionRequest?
    private var recognitionTask: SFSpeechRecognitionTask?
    private var fallbackTimer: Timer?

    private let demoChunks = [
        "想去成都", "和重庆玩，", "不坐飞机，", "想看大熊猫", "和吃地道美食。"
    ]
    private var chunkIndex = 0

    public init() {}

    public func startListening() {
        stopAudioEngineOnly()
        transcript = ""
        isListening = true
        statusText = "正在聆听 · 实时转写中"
        hintText = "松开话筒结束录音，可直接修改转写文字"

        SFSpeechRecognizer.requestAuthorization { [weak self] authStatus in
            Task { @MainActor in
                guard let self else { return }
                if authStatus == .authorized, self.startRealSpeechEngine() {
                    return
                }
                // Graceful fallback when running in simulator or permission denied
                self.startFallbackStreaming()
            }
        }
    }

    public func stopListening() {
        isListening = false
        stopAudioEngineOnly()
        fallbackTimer?.invalidate()
        fallbackTimer = nil
        statusText = "转写完成 · 可直接修改"
        hintText = "已停止录音，可点击文字补充细节或直接生成路线"
    }

    public func cancel() {
        isListening = false
        stopAudioEngineOnly()
        fallbackTimer?.invalidate()
        fallbackTimer = nil
        transcript = ""
    }

    private func startRealSpeechEngine() -> Bool {
        guard let speechRecognizer, speechRecognizer.isAvailable else { return false }
        do {
            let audioSession = AVAudioSession.sharedInstance()
            try audioSession.setCategory(.record, mode: .measurement, options: .duckOthers)
            try audioSession.setActive(true, options: .notifyOthersOnDeactivation)

            let request = SFSpeechAudioBufferRecognitionRequest()
            request.shouldReportPartialResults = true
            self.recognitionRequest = request

            let inputNode = audioEngine.inputNode
            let recordingFormat = inputNode.outputFormat(forBus: 0)
            inputNode.removeTap(onBus: 0)
            inputNode.installTap(onBus: 0, bufferSize: 1024, format: recordingFormat) { buffer, _ in
                request.append(buffer)
            }

            audioEngine.prepare()
            try audioEngine.start()

            recognitionTask = speechRecognizer.recognitionTask(with: request) { [weak self] result, error in
                Task { @MainActor in
                    guard let self else { return }
                    if let result {
                        self.transcript = result.bestTranscription.formattedString
                    }
                    if error != nil || (result?.isFinal ?? false) {
                        self.stopAudioEngineOnly()
                    }
                }
            }
            return true
        } catch {
            stopAudioEngineOnly()
            return false
        }
    }

    private func startFallbackStreaming() {
        chunkIndex = 0
        fallbackTimer?.invalidate()
        fallbackTimer = Timer.scheduledTimer(withTimeInterval: 0.28, repeats: true) { [weak self] timer in
            Task { @MainActor in
                guard let self else {
                    timer.invalidate()
                    return
                }
                if self.chunkIndex < self.demoChunks.count {
                    self.transcript += self.demoChunks[self.chunkIndex]
                    self.chunkIndex += 1
                } else {
                    timer.invalidate()
                    if !self.isListening {
                        self.statusText = "转写完成 · 可直接修改"
                    }
                }
            }
        }
    }

    private func stopAudioEngineOnly() {
        if audioEngine.isRunning {
            audioEngine.stop()
            audioEngine.inputNode.removeTap(onBus: 0)
        }
        recognitionRequest?.endAudio()
        recognitionRequest = nil
        recognitionTask?.cancel()
        recognitionTask = nil
    }
}
