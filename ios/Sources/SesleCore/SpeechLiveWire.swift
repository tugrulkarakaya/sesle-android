import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

enum LiveWire {
    private static let languages = Set("""
        en tr es de fr pt it nl ar ru hi ja ko zh pl sv no da fi el cs hu ro uk bg hr sr sk ca he id ms vi th ta ur
        """.split(separator: " ").map(String.init))

    static func request(workerURL: String, key: String, language: String) throws -> URLRequest {
        let token = key.trimmingCharacters(in: .whitespacesAndNewlines)
        let origin = try SpeechModel.live.endpoint(key: token, workerURL: workerURL)
        let hint = language.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard hint.isEmpty || languages.contains(hint) else { throw SpeechError.invalidInput }
        guard var parts = URLComponents(string: origin), parts.scheme == "https" else {
            throw SpeechError.invalidWorker
        }
        parts.scheme = "wss"
        parts.path = "/live"
        if !hint.isEmpty { parts.queryItems = [URLQueryItem(name: "language", value: hint)] }
        guard let url = parts.url else { throw SpeechError.invalidWorker }
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 30)
        request.setValue("Bearer " + token, forHTTPHeaderField: "Authorization")
        request.httpShouldHandleCookies = false
        return request
    }

    /// Only plain committed segments count. A timestamped copy is not a second acknowledgement.
    static func segment(_ message: String) throws -> String? {
        guard message.utf8.count <= SpeechHTTP.maxResponse,
              let object = try? JSONSerialization.jsonObject(with: Data(message.utf8)) as? [String: Any],
              let kind = object["message_type"] as? String else { throw SpeechError.invalidResponse }
        switch kind {
        case "committed_transcript":
            guard object["error"] == nil, let text = object["text"] as? String else {
                throw SpeechError.invalidResponse
            }
            return text.trimmingCharacters(in: .whitespacesAndNewlines)
        case "session_started", "keepalive", "partial_transcript", "committed_transcript_with_timestamps":
            guard object["error"] == nil else { throw SpeechError.invalidResponse }
            return nil
        case "auth_error", "unaccepted_terms": throw SpeechError.http(403)
        case "quota_exceeded": throw SpeechError.http(402)
        case "throttled", "rate_limited", "queue_overflow", "resource_exhausted": throw SpeechError.http(429)
        case "insufficient_audio_activity": throw SpeechError.noSpeech
        case "invalid_request", "input_error", "chunk_size_exceeded": throw SpeechError.invalidInput
        case "session_time_limit_exceeded": throw SpeechError.timeout
        default: throw SpeechError.invalidResponse
        }
    }
}

struct LiveFrame: Sendable {
    let pcm: Data
    let commit: Bool
    let final: Bool

    func message() throws -> String {
        let object: [String: Any] = ["message_type": "input_audio_chunk", "sample_rate": 16_000,
                                     "audio_base_64": pcm.base64EncodedString(), "commit": commit]
        return String(decoding: try JSONSerialization.data(withJSONObject: object), as: UTF8.self)
    }
}

/// Preserve the final frame for Stop, including at exact multiples of 200 ms.
/// Hold a 20-second boundary until the next segment can contain at least 400 ms.
struct LiveFramer {
    static let frameBytes = 6_400
    static let maxBytes = 300 * 32_000
    private var sent = 0
    private var buffer = Data()

    mutating func feed(_ bytes: Data, final: Bool = false) throws -> [LiveFrame] {
        guard bytes.count <= Self.maxBytes - sent - buffer.count else { throw SpeechError.tooLarge }
        buffer.append(bytes)
        if final {
            guard !buffer.isEmpty else { throw SpeechError.noSpeech }
            guard buffer.count.isMultiple(of: 2) else { throw SpeechError.invalidInput }
        }
        var frames: [LiveFrame] = []
        let size = Self.frameBytes
        while buffer.count > size || (final && !buffer.isEmpty) {
            let n = min(buffer.count, size)
            let boundary = (sent + n).isMultiple(of: 20 * 32_000)
            let shortTail = buffer.count - n < size * 2
            if boundary && shortTail && !final { break }
            let last = final && buffer.count == n
            frames.append(LiveFrame(pcm: Data(buffer.prefix(n)), commit: last || (boundary && !shortTail), final: last))
            buffer.removeFirst(n)
            sent += n
        }
        return frames
    }
}

protocol LiveSocket: Sendable {
    func send(_ text: String) async throws
    func receive() async throws -> String
    func cancel()
}

private final class RefuseLiveRedirects: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest,
                    completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}

final class WorkerSocket: LiveSocket, @unchecked Sendable {
    private let session: URLSession
    private let task: URLSessionWebSocketTask

    init(_ request: URLRequest) {
        let config = URLSessionConfiguration.ephemeral
        config.urlCache = nil
        config.httpCookieStorage = nil
        config.urlCredentialStorage = nil
        config.timeoutIntervalForResource = 340
        let session = URLSession(configuration: config, delegate: RefuseLiveRedirects(), delegateQueue: nil)
        self.session = session
        task = session.webSocketTask(with: request)
        task.maximumMessageSize = SpeechHTTP.maxResponse
        task.resume()
    }

    func send(_ text: String) async throws {
        do { try await task.send(.string(text)) }
        catch { throw mapped(error) }
    }

    func receive() async throws -> String {
        let message: URLSessionWebSocketTask.Message
        do { message = try await task.receive() }
        catch { throw mapped(error) }
        switch message {
        case .string(let text): return text
        case .data(let data):
            guard let text = String(data: data, encoding: .utf8) else { throw SpeechError.invalidResponse }
            return text
        @unknown default: throw SpeechError.invalidResponse
        }
    }

    private func mapped(_ error: Error) -> SpeechError {
        if let code = (task.response as? HTTPURLResponse)?.statusCode, (300...599).contains(code) {
            return .http(code)
        }
        return (error as? URLError)?.code == .timedOut ? .timeout : .network
    }

    func cancel() {
        task.cancel(with: .goingAway, reason: nil)
        session.invalidateAndCancel()
    }
}
