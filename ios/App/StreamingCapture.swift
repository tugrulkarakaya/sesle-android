import AVFoundation
import CoreAudio
import Foundation
import SesleCore

/// Host-app microphone for Scribe Live. The sink receives headerless, little-endian mono PCM.
@MainActor final class StreamingCapture {
    var ended: ((Bool) -> Void)?

    private let session = AVAudioSession.sharedInstance()
    private var engine: AVAudioEngine?
    private var stream: LivePCMStream?
    private var observers: [NSObjectProtocol] = []
    private var watchdog: Task<Void, Never>?
    private var generation: UUID?
    private var originalGain: (route: String, value: Float)?
    private var finalSample: (Double, Int) = (0, 0)

    func start(quiet: Bool, onPCM: @escaping @Sendable (Data) -> Void) throws {
        guard generation == nil, AVAudioApplication.shared.recordPermission == .granted else {
            throw Capture.Failure.failed
        }
        let id = UUID()
        finalSample = (0, 0)
        generation = id
        do {
            try session.setCategory(.record, mode: quiet ? .measurement : .default, options: [.allowBluetooth])
            try session.setActive(true)
            guard session.isInputAvailable, session.inputNumberOfChannels > 0,
                  let route = session.currentRoute.inputs.first?.uid else { throw Capture.Failure.failed }
            if quiet && session.isInputGainSettable {
                let value = session.inputGain
                if value < 1, (try? session.setInputGain(1)) != nil { originalGain = (route, value) }
            }

            let engine = AVAudioEngine()
            let input = engine.inputNode
            let hardware = input.inputFormat(forBus: 0)
            let format = input.outputFormat(forBus: 0)
            guard hardware.channelCount > 0, hardware.sampleRate > 0, hardware.sampleRate == format.sampleRate,
                  (8_000...192_000).contains(format.sampleRate), (1...8).contains(format.channelCount),
                  format.streamDescription.pointee.mBytesPerFrame > 0 else { throw Capture.Failure.failed }
            let stream = try LivePCMStream(format: format, sink: onPCM) { [weak self] success in
                Task { @MainActor in self?.complete(id, success: success) }
            }
            self.engine = engine
            self.stream = stream
            stream.attach(to: input)
            observe(id, engine: engine, route: route)
            engine.prepare()
            try engine.start()
            guard engine.isRunning else { throw Capture.Failure.failed }

            // An invalidated route may silently stop delivering taps. Never leave a dead mic armed.
            let started = ProcessInfo.processInfo.systemUptime
            watchdog = Task { [weak self] in
                while !Task.isCancelled {
                    do { try await Task.sleep(for: .seconds(1)) } catch { return }
                    guard let self, self.generation == id else { return }
                    let now = ProcessInfo.processInfo.systemUptime
                    if !engine.isRunning || now - stream.lastAudio > 5 {
                        self.complete(id, success: false)
                        return
                    }
                    if now - started >= 300 {
                        self.complete(id, success: true)
                        return
                    }
                }
            }
        } catch {
            stop()
            throw error
        }
    }

    func sample() -> (Double, Int) { stream?.sample ?? finalSample }

    func stop() {
        _ = shutDown()
        finalSample = (0, 0)
    }

    private func complete(_ id: UUID, success: Bool) {
        guard generation == id else { return }
        let flushed = shutDown()
        ended?(success && flushed)
    }

    private func shutDown() -> Bool {
        guard generation != nil else { return true }
        generation = nil
        watchdog?.cancel()
        watchdog = nil
        for observer in observers { NotificationCenter.default.removeObserver(observer) }
        observers.removeAll()
        engine?.stop()
        engine?.inputNode.removeTap(onBus: 0)
        engine = nil
        let flushed = stream?.finish() ?? true
        finalSample = stream?.sample ?? (0, 0)
        stream = nil
        // The selected microphone may have changed while a Bluetooth input was disconnected.
        if let originalGain, session.isInputGainSettable, session.currentRoute.inputs.first?.uid == originalGain.route {
            try? session.setInputGain(originalGain.value)
        }
        originalGain = nil
        try? session.setActive(false, options: .notifyOthersOnDeactivation)
        return flushed
    }

    private func observe(_ id: UUID, engine: AVAudioEngine, route: String) {
        let center = NotificationCenter.default
        // Returning promptly on the posting thread avoids making the engine's graph queue
        // wait for a main-thread stop. Only the subsequent actor task touches the session.
        observers.append(center.addObserver(forName: AVAudioSession.interruptionNotification,
                                            object: session, queue: nil) { @Sendable [weak self] event in
            guard let raw = event.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
                  raw == AVAudioSession.InterruptionType.began.rawValue else { return }
            Task { @MainActor in self?.complete(id, success: false) }
        })
        observers.append(center.addObserver(forName: AVAudioSession.routeChangeNotification,
                                            object: session, queue: nil) { @Sendable [weak self] _ in
            Task { @MainActor in
                guard let self, self.generation == id, self.session.currentRoute.inputs.first?.uid != route else { return }
                self.complete(id, success: false)
            }
        })
        for name in [AVAudioSession.mediaServicesWereLostNotification, AVAudioSession.mediaServicesWereResetNotification,
                     Notification.Name.AVAudioEngineConfigurationChange] {
            let source: AnyObject? = name == .AVAudioEngineConfigurationChange ? engine : nil
            observers.append(center.addObserver(forName: name, object: source, queue: nil) { @Sendable [weak self] _ in
                Task { @MainActor in self?.complete(id, success: false) }
            })
        }
    }
}

/// The tap only copies into a bounded pool. The converter and its input cursor belong to one
/// serial worker. The lock protects admission, the pool and meter readings, never conversion.
private final class LivePCMStream: @unchecked Sendable {
    private let queue = DispatchQueue(label: "sesle.live.pcm", qos: .userInitiated)
    private let lock = NSLock()
    private let format: AVAudioFormat
    private let converter: AVAudioConverter
    private let chunk: AVAudioPCMBuffer
    private let output: AVAudioPCMBuffer
    private let sink: @Sendable (Data) -> Void
    private let signal: @Sendable (Bool) -> Void

    private final class Slot: @unchecked Sendable {
        let buffer: AVAudioPCMBuffer
        init(_ buffer: AVAudioPCMBuffer) { self.buffer = buffer }
    }

    private var pool: [Slot] = []
    private var accepting = true
    private var acquiredAt = ProcessInfo.processInfo.systemUptime
    private var meter: (Double, Int) = (0, 0)
    var sample: (Double, Int) { lock.withLock { meter } }
    var lastAudio: TimeInterval { lock.withLock { acquiredAt } }

    // Worker-only state.
    private var samples = 0
    private var failed = false
    private var source: AVAudioPCMBuffer?
    private var position: AVAudioFrameCount = 0

    init(format: AVAudioFormat, sink: @escaping @Sendable (Data) -> Void,
         signal: @escaping @Sendable (Bool) -> Void) throws {
        let capacity = AVAudioFrameCount(max(8192, format.sampleRate / 4))
        guard let target = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: Double(VoiceWave.rate),
                                         channels: 1, interleaved: false),
              let converter = AVAudioConverter(from: format, to: target),
              let chunk = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: capacity),
              let output = AVAudioPCMBuffer(pcmFormat: target, frameCapacity: 1600) else {
            throw Capture.Failure.failed
        }
        self.format = format
        self.converter = converter
        if format.channelCount > 1 { converter.downmix = true }
        self.chunk = chunk
        self.output = output
        self.sink = sink
        self.signal = signal
        for _ in 0..<8 {
            guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: capacity) else {
                throw Capture.Failure.failed
            }
            pool.append(Slot(buffer))
        }
    }

    func attach(to input: AVAudioInputNode) {
        // Use the route's actual format. Installing a 16 kHz tap on a 48 kHz device can trap.
        input.installTap(onBus: 0, bufferSize: 1024, format: nil) { [weak self] buffer, _ in
            self?.enqueue(buffer)
        }
    }

    private func enqueue(_ buffer: AVAudioPCMBuffer) {
        guard buffer.frameLength > 0 else { return }
        lock.withLock {
            guard accepting else { return }
            guard buffer.format == format, let slot = pool.popLast(),
                  copy(buffer, from: 0, count: buffer.frameLength, into: slot.buffer) else {
                // Changing routes or dropping audio mid-sentence is a failed take.
                accepting = false
                queue.async { self.fail() }
                return
            }
            queue.async {
                defer { self.lock.withLock { self.pool.append(slot) } }
                self.convert(slot.buffer)
            }
        }
    }

    func finish() -> Bool {
        lock.withLock { accepting = false }
        // Every accepted tap is already in the queue. Flush any resampler tail before the
        // caller commits the WebSocket stream. The sink must only enqueue, never wait for UI.
        return queue.sync {
            convert(nil)
            return !failed
        }
    }

    private func copy(_ input: AVAudioPCMBuffer, from offset: AVAudioFrameCount, count: AVAudioFrameCount,
                      into destination: AVAudioPCMBuffer) -> Bool {
        guard count > 0, count <= destination.frameCapacity, offset <= input.frameLength,
              count <= input.frameLength - offset else { return false }
        destination.frameLength = count
        let source = UnsafeMutableAudioBufferListPointer(input.mutableAudioBufferList)
        let target = UnsafeMutableAudioBufferListPointer(destination.mutableAudioBufferList)
        let stride = Int(format.streamDescription.pointee.mBytesPerFrame)
        let start = Int(offset) * stride, bytes = Int(count) * stride
        guard !source.isEmpty, source.count == target.count else { return false }
        for index in source.indices {
            guard let from = source[index].mData, let to = target[index].mData,
                  start + bytes <= Int(source[index].mDataByteSize), bytes <= Int(target[index].mDataByteSize) else {
                return false
            }
            to.copyMemory(from: from.advanced(by: start), byteCount: bytes)
        }
        return true
    }

    private func fail() {
        guard !failed else { return }
        failed = true
        lock.withLock { accepting = false }
        signal(false)
    }

    private func convert(_ input: AVAudioPCMBuffer?) {
        guard !failed, samples < VoiceWave.maxSamples else { return }
        source = input
        position = 0
        defer { source = nil }
        while samples < VoiceWave.maxSamples {
            output.frameLength = 0
            var error: NSError?
            let status = converter.convert(to: output, error: &error) { [self] requested, state in
                guard let source else { state.pointee = .endOfStream; return nil }
                let count = min(requested, source.frameLength - position)
                guard count > 0 else { state.pointee = .noDataNow; return nil }
                guard copy(source, from: position, count: count, into: chunk) else {
                    state.pointee = .noDataNow
                    return nil
                }
                position += count
                state.pointee = .haveData
                return chunk
            }
            guard status != .error, error == nil else { fail(); return }
            if output.frameLength > 0 {
                guard emit() else { fail(); return }
                if samples == VoiceWave.maxSamples {
                    lock.withLock { accepting = false }
                    signal(true)
                    return
                }
            }
            switch status {
            case .haveData:
                guard output.frameLength > 0 else { fail(); return }
            case .inputRanDry:
                if let input, position != input.frameLength { fail() }
                return
            case .endOfStream:
                if input != nil { fail() }
                return
            default:
                fail()
                return
            }
        }
    }

    private func emit() -> Bool {
        guard let pcm = output.int16ChannelData?[0] else { return false }
        let count = min(Int(output.frameLength), VoiceWave.maxSamples - samples)
        let signal = UnsafeBufferPointer(start: pcm, count: count)
        var power = 0.0
        for value in signal { power += Double(value) * Double(value) }
        let rms = sqrt(power / Double(count)) / 32768
        let level = max(0, min(1, (20 * log10(max(rms, 1e-6)) + 54) / 50))
        samples += count
        lock.withLock {
            acquiredAt = ProcessInfo.processInfo.systemUptime
            meter = (level, samples / VoiceWave.rate)
        }
        sink(Data(bytes: pcm, count: count * MemoryLayout<Int16>.size))
        return true
    }
}
