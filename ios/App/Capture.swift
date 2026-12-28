import AVFoundation
import Foundation
import SesleCore

/// Recording happens only in the host app. No pre-roll or permanent microphone session.
@MainActor final class Capture: NSObject, AVAudioRecorderDelegate {
    private var oldGain: (route: String, value: Float)?
    private var recorder: AVAudioRecorder?
    private var interruption: NSObjectProtocol?
    private let session = AVAudioSession.sharedInstance()
    private static let temporary = FileManager.default.temporaryDirectory.appending(path: "Voice", directoryHint: .isDirectory)
    enum Failure: Error { case failed, interrupted }
    var ended: ((Bool) -> Void)?
    static func clean() {
        try? FileManager.default.removeItem(at: temporary)
    }
    func start(limit: Int, quiet: Bool) throws -> URL {
        let directory = Self.temporary
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let url = directory.appending(path: UUID().uuidString + ".wav")
        do {
            try session.setCategory(.record, mode: quiet ? .measurement : .default, options: [.allowBluetooth])
            try session.setActive(true)
            if quiet && session.isInputGainSettable, let route = session.currentRoute.inputs.first?.uid {
                let value = session.inputGain
                if value < 1, (try? session.setInputGain(1)) != nil { oldGain = (route, value) }
            }
            let recorder = try AVAudioRecorder(url: url, settings: [
                AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: Double(VoiceWave.rate),
                AVNumberOfChannelsKey: 1, AVLinearPCMBitDepthKey: 16,
                AVLinearPCMIsBigEndianKey: false, AVLinearPCMIsFloatKey: false
            ])
            recorder.delegate = self
            recorder.isMeteringEnabled = true
            guard recorder.prepareToRecord() else { throw Failure.failed }
            try FileManager.default.setAttributes([.protectionKey: FileProtectionType.completeUnlessOpen],
                                                  ofItemAtPath: url.path)
            guard recorder.record(forDuration: TimeInterval(limit)) else { throw Failure.failed }
            self.recorder = recorder
            interruption = NotificationCenter.default.addObserver(
                forName: AVAudioSession.interruptionNotification, object: session, queue: .main
            ) { [weak self] event in
                guard let value = event.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
                      value == AVAudioSession.InterruptionType.began.rawValue else { return }
                Task { @MainActor in self?.ended?(false) }
            }
            return url
        } catch {
            stop()
            try? FileManager.default.removeItem(at: url)
            throw error
        }
    }
    func sample() -> (Double, Int) {
        guard let recorder else { return (0, 0) }
        recorder.updateMeters()
        return (max(0, min(1, (Double(recorder.averagePower(forChannel: 0)) + 54) / 50)), Int(recorder.currentTime))
    }
    func stop() {
        if let interruption { NotificationCenter.default.removeObserver(interruption) }
        interruption = nil
        recorder?.delegate = nil
        recorder?.stop()
        recorder = nil
        if let gain = oldGain, session.isInputGainSettable, session.currentRoute.inputs.first?.uid == gain.route {
            try? session.setInputGain(gain.value)
        }
        oldGain = nil
        try? session.setActive(false, options: .notifyOthersOnDeactivation)
    }
    nonisolated func audioRecorderDidFinishRecording(_ recorder: AVAudioRecorder, successfully flag: Bool) {
        Task { @MainActor [weak self] in
            guard let self, recorder === self.recorder else { return }
            ended?(flag)
        }
    }
    nonisolated func audioRecorderEncodeErrorDidOccur(_ recorder: AVAudioRecorder, error: Error?) {
        audioRecorderDidFinishRecording(recorder, successfully: false)
    }
}

enum AudioReader {
    /// Read one request at a time, even for a one-hour meeting.
    static func transcribe(url: URL, client: SpeechClient, language: String,
                           progress: @escaping @MainActor (Int) -> Void) async throws -> String {
        let file = try AVAudioFile(forReading: url, commonFormat: .pcmFormatInt16, interleaved: false)
        guard file.processingFormat.channelCount == 1, file.processingFormat.sampleRate == Double(VoiceWave.rate),
              file.length > 0 else { throw SpeechError.noSpeech }
        var parts = [String]()
        while file.framePosition < file.length {
            try Task.checkCancellation()
            let start = file.framePosition
            let capacity = min(VoiceWave.maxSamples, Int(file.length - start))
            guard let buffer = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: AVAudioFrameCount(capacity))
            else { throw SpeechError.invalidInput }
            try file.read(into: buffer)
            guard let channel = buffer.int16ChannelData?[0], buffer.frameLength > 0 else { throw SpeechError.invalidInput }
            let data = Data(bytes: channel, count: Int(buffer.frameLength) * 2)
            let samples = VoiceWave.split(data, more: file.length - file.framePosition > VoiceWave.rate)
            file.framePosition = start + Int64(samples)
            await progress(parts.count + 1)
            let wave = try VoiceWave.encode(data.prefix(samples * 2))
            do {
                let part = try await client.transcribe(wav: wave, language: language)
                parts.append(part)
            } catch SpeechError.noSpeech {
                continue
            }
        }
        guard !parts.isEmpty else { throw SpeechError.noSpeech }
        return parts.joined(separator: "\n")
    }
}
