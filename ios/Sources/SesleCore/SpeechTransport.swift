import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

typealias SpeechTransport = @Sendable (URLRequest) async throws -> (Data, Int)

private final class NoSpeechRedirect: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest,
                    completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}

enum SpeechHTTP {
    static let maxResponse = 1_048_576
    private static let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.urlCache = nil
        config.httpCookieStorage = nil
        config.urlCredentialStorage = nil
        config.timeoutIntervalForResource = 150
        return URLSession(configuration: config, delegate: NoSpeechRedirect(), delegateQueue: nil)
    }()

    static func send(_ request: URLRequest) async throws -> (Data, Int) {
        #if canImport(FoundationNetworking)
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw SpeechError.invalidResponse }
        return (data, http.statusCode)
        #else
        // Stop oversized replies from a user-selected Worker before buffering the full response.
        let (bytes, response) = try await session.bytes(for: request)
        guard let http = response as? HTTPURLResponse else { throw SpeechError.invalidResponse }
        guard (200...299).contains(http.statusCode) else {
            bytes.task.cancel()
            return (Data(), http.statusCode)
        }
        var data = Data()
        for try await byte in bytes {
            guard data.count < maxResponse else {
                bytes.task.cancel()
                throw SpeechError.invalidResponse
            }
            data.append(byte)
        }
        return (data, http.statusCode)
        #endif
    }
}
