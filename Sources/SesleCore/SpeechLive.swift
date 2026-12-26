import Foundation

/// One authenticated connection per recording. append never waits for a network operation.
public final class LiveConnection: @unchecked Sendable {
    private let channel: LiveChannel
    private let sender: Task<Void, Never>
    private let receiver: Task<String, Error>
    private let timeout: UInt64

    public convenience init(workerURL: String, key: String, language: String) throws {
        let request = try LiveWire.request(workerURL: workerURL, key: key, language: language)
        self.init(socket: WorkerSocket(request))
    }

    init(socket: LiveSocket, timeout: UInt64 = 15_000_000_000) {
        self.timeout = timeout
        let channel = LiveChannel(socket: socket)
        self.channel = channel
        sender = Task.detached {
            do {
                for await frame in channel.frames {
                    try channel.willSend(frame)
                    try await socket.send(frame.message())
                }
            } catch { channel.fail(error) }
        }
        receiver = Task.detached {
            var text = ""
            do {
                while true {
                    let response = try await socket.receive()
                    guard let part = try LiveWire.segment(response) else { continue }
                    let complete = try channel.acknowledge()
                    if !part.isEmpty {
                        if !text.isEmpty { text.append(" ") }
                        text.append(part)
                    }
                    guard text.utf16.count <= 32_768 else { throw SpeechError.tooLarge }
                    if complete {
                        guard !text.isEmpty else { throw SpeechError.noSpeech }
                        return try SpeechClient.checked(text)
                    }
                }
            } catch {
                channel.fail(error)
                throw channel.failure ?? SpeechError.network
            }
        }
    }

    public func append(_ pcm: Data) {
        channel.enqueue(pcm)
    }

    /// A host may check its recording ticker for an early handshake or streaming error.
    public var failure: SpeechError? { channel.failure as? SpeechError }

    public func finish() async throws -> String {
        if Task.isCancelled {
            cancel()
            throw CancellationError()
        }
        try channel.seal()
        let alarm = Task.detached { [channel, timeout] in
            do { try await Task.sleep(nanoseconds: timeout) } catch { return }
            channel.fail(SpeechError.timeout)
        }
        defer {
            alarm.cancel()
            channel.close()
        }
        return try await withTaskCancellationHandler {
            await sender.value
            if let failure = channel.failure { throw failure }
            let result = try await receiver.value
            try Task.checkCancellation()
            if let failure = channel.failure { throw failure }
            return result
        } onCancel: { self.cancel() }
    }

    public func cancel() {
        channel.fail(CancellationError())
        sender.cancel()
        receiver.cancel()
    }

    deinit { cancel() }
}

/// Serializes frame ownership and commit accounting only. Network I/O runs outside the lock.
private final class LiveChannel: @unchecked Sendable {
    let frames: AsyncStream<LiveFrame>
    private let output: AsyncStream<LiveFrame>.Continuation
    private let socket: LiveSocket
    private let lock = NSLock()
    private var framer = LiveFramer()
    private var sealed = false
    private var closed = false
    private var error: Error?
    private var pending = 0
    private var finalSent = false

    init(socket: LiveSocket) {
        self.socket = socket
        (frames, output) = AsyncStream.makeStream(of: LiveFrame.self)
    }

    var failure: Error? { lock.withLock { error } }

    func enqueue(_ pcm: Data) {
        do {
            try lock.withLock {
                guard !sealed, error == nil, !pcm.isEmpty else { return }
                for frame in try framer.feed(pcm) { output.yield(frame) }
            }
        } catch { fail(error) }
    }

    func seal() throws {
        try lock.withLock {
            if let error { throw error }
            guard !sealed else { throw SpeechError.invalidInput }
            sealed = true
            do {
                for frame in try framer.feed(Data(), final: true) { output.yield(frame) }
            } catch {
                self.error = error
            }
            output.finish()
        }
        if let failure { close(); throw failure }
    }

    func willSend(_ frame: LiveFrame) throws {
        try lock.withLock {
            if let error { throw error }
            if frame.commit { pending += 1 }
            finalSent = frame.final
        }
    }

    func acknowledge() throws -> Bool {
        try lock.withLock {
            if let error { throw error }
            guard pending > 0 else { throw SpeechError.invalidResponse }
            pending -= 1
            return finalSent && pending == 0
        }
    }

    func fail(_ cause: Error) {
        lock.withLock {
            guard error == nil else { return }
            if cause is CancellationError { error = CancellationError() }
            else { error = (cause as? SpeechError) ?? SpeechError.network }
            output.finish()
        }
        close()
    }

    func close() {
        let shouldClose = lock.withLock {
            guard !closed else { return false }
            closed = true
            return true
        }
        if shouldClose { socket.cancel() }
    }
}
