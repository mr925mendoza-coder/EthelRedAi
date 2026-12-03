import Foundation
import Speech
import AVFoundation
import Combine

@MainActor
final class TalkerVoice: NSObject, ObservableObject {
    @Published private(set) var listening = false
    @Published private(set) var transcript = ""
    @Published private(set) var status = "Talker idle"
    let parser = WordParser()
    private let recognizer = SFSpeechRecognizer(locale: Locale(identifier: "en-US"))
    private let audioEngine = AVAudioEngine()
    private let synthesizer = AVSpeechSynthesizer()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?

    func requestPermissions() async {
        _ = await withCheckedContinuation { c in SFSpeechRecognizer.requestAuthorization { _ in c.resume() } }
        _ = await AVAudioApplication.requestRecordPermission()
    }
    func speak(_ text: String) { let u = AVSpeechUtterance(string: text); u.rate = 0.48; synthesizer.speak(u); status = text }
    func toggleListening(onCommand: @escaping (String) -> Void) {
        listening ? stopListening() : startListening(onCommand: onCommand)
    }
    private func startListening(onCommand: @escaping (String) -> Void) {
        guard let recognizer, recognizer.isAvailable else { status = "Speech recognizer unavailable"; return }
        task?.cancel(); request = SFSpeechAudioBufferRecognitionRequest(); guard let request else { return }
        let input = audioEngine.inputNode; input.removeTap(onBus: 0); input.installTap(onBus: 0, bufferSize: 1024, format: input.outputFormat(forBus: 0)) { [weak request] buffer, _ in request?.append(buffer) }
        audioEngine.prepare(); do { try audioEngine.start() } catch { status = error.localizedDescription; return }
        listening = true; status = "Listening…"
        task = recognizer.recognitionTask(with: request) { [weak self] result, error in
            guard let text = result?.bestTranscription.formattedString else { return }; Task { @MainActor in self?.transcript = text; if result?.isFinal == true { onCommand(text) } }
            if error != nil { Task { @MainActor in self?.stopListening() } }
        }
    }
    func stopListening() { audioEngine.stop(); audioEngine.inputNode.removeTap(onBus: 0); request?.endAudio(); task?.cancel(); task = nil; request = nil; listening = false; status = "Talker idle" }
}
