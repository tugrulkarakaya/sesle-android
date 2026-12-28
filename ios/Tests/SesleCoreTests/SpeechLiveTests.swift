import Foundation
import XCTest
@testable import SesleCore

private final class LiveFixture: LiveSocket, @unchecked Sendable {
    private let lock = NSLock()
    private let incoming = AsyncStream.makeStream(of: String.self)
    private var packets: [String] = []
    private var commits = 0
    private var closes = 0
    private let reply: Bool
    private let disconnected: Bool

    init(reply: Bool = true, disconnected: Bool = false) {
        self.reply = reply
        self.disconnected = disconnected
    }

    var sent: [String] { lock.withLock { packets } }
    var closeCount: Int { lock.withLock { closes } }

    func send(_ text: String) async throws {
        let json = try JSONSerialization.jsonObject(with: Data(text.utf8)) as? [String: Any]
        lock.withLock {
            packets.append(text)
            guard !disconnected, reply, json?["commit"] as? Bool == true else { return }
            commits += 1
            incoming.continuation.yield(#"{"message_type":"partial_transcript","text":"ignore"}"#)
            incoming.continuation.yield(#"{"message_type":"committed_transcript","text":" segment \#(commits) "}"#)
        }
        if disconnected { throw NSError(domain: "sensitive provider text", code: 1) }
    }

    func receive() async throws -> String {
        for await message in incoming.stream { return message }
        throw SpeechError.network
    }

    func cancel() {
        lock.withLock { closes += 1 }
        incoming.continuation.finish()
    }
}

final class SpeechLiveTests: XCTestCase {
    private let origin = "https://example.workers.dev"
    private let key = String(repeating: "x", count: 40)

    func testAuthenticatedWebSocketUsesOnlyTheValidatedWorker() throws {
        let request = try LiveWire.request(workerURL: origin + "/", key: key, language: "TR")
        XCTAssertEqual(request.url?.absoluteString, "wss://example.workers.dev/live?language=tr")
        XCTAssertEqual(request.value(forHTTPHeaderField: "Authorization"), "Bearer " + key)
        XCTAssertFalse(request.httpShouldHandleCookies)
        let auto = try LiveWire.request(workerURL: origin, key: key, language: "")
        XCTAssertEqual(auto.url?.absoluteString, "wss://example.workers.dev/live")
        for endpoint in ["http://example.org", "wss://example.org", "https://user@example.org",
                         origin + ":8443", origin + "/live", origin + "?x=1", origin + "#x"] {
            XCTAssertThrowsError(try LiveWire.request(workerURL: endpoint, key: key, language: ""))
        }
        XCTAssertThrowsError(try LiveWire.request(workerURL: origin, key: key, language: "en&x=y"))
        XCTAssertThrowsError(try LiveWire.request(workerURL: origin, key: "sk-" + key, language: ""))
    }

    func testExactFrameAndSplitSamplesRoundTripWithoutPaddingOrExtraCommit() throws {
        var framer = LiveFramer()
        let bytes = Data((0..<6_400).map { UInt8(truncatingIfNeeded: $0) })
        XCTAssertTrue(try framer.feed(bytes.prefix(399)).isEmpty)
        XCTAssertTrue(try framer.feed(bytes.dropFirst(399)).isEmpty)
        let frames = try framer.feed(Data(), final: true)
        XCTAssertEqual(frames.count, 1)
        let frame = try XCTUnwrap(frames.first)
        XCTAssertEqual(frame.pcm, bytes)
        XCTAssertTrue(frame.final && frame.commit)
        let object = try JSONSerialization.jsonObject(with: Data(frame.message().utf8)) as? [String: Any]
        XCTAssertEqual(object?["message_type"] as? String, "input_audio_chunk")
        XCTAssertEqual(object?["sample_rate"] as? Int, 16_000)
        XCTAssertEqual(object?["audio_base_64"] as? String, bytes.base64EncodedString())
        XCTAssertEqual(object?["commit"] as? Bool, true)
    }

    func testShortTailIsNotSplitIntoATinyStandaloneSegment() throws {
        for tail in [0, 2, 12_798, 12_800, 12_802] {
            var framer = LiveFramer()
            let bytes = Data(repeating: 47, count: 640_000 + tail)
            var frames = try framer.feed(bytes)
            frames += try framer.feed(Data(), final: true)
            XCTAssertEqual(frames.reduce(0) { $0 + $1.pcm.count }, bytes.count)
            XCTAssertTrue(frames.allSatisfy { (1...6_400).contains($0.pcm.count) })
            XCTAssertEqual(frames.filter { $0.commit }.count, tail < 12_800 ? 1 : 2)
            XCTAssertEqual(frames.filter { $0.final }.count, 1)
            XCTAssertTrue(try XCTUnwrap(frames.last).final)
        }
        var framer = LiveFramer()
        XCTAssertThrowsError(try framer.feed(Data(), final: true))
        XCTAssertThrowsError(try framer.feed(Data([1]), final: true))
        XCTAssertThrowsError(try framer.feed(Data(repeating: 0, count: LiveFramer.maxBytes + 1)))
    }

    func testPartialMessagesNeverLeakIntoTheResultAndErrorsAreSanitized() throws {
        for kind in ["session_started", "partial_transcript", "committed_transcript_with_timestamps", "keepalive"] {
            XCTAssertNil(try LiveWire.segment(#"{"message_type":"\#(kind)","text":"ignore"}"#))
        }
        let cases: [(String, SpeechError)] = [
            ("auth_error", .http(403)), ("quota_exceeded", .http(402)), ("throttled", .http(429)),
            ("insufficient_audio_activity", .noSpeech), ("invalid_request", .invalidInput),
            ("session_time_limit_exceeded", .timeout), ("unexpected", .invalidResponse)
        ]
        for (kind, expected) in cases {
            XCTAssertThrowsError(try LiveWire.segment(#"{"message_type":"\#(kind)","error":"private"}"#)) {
                XCTAssertEqual($0 as? SpeechError, expected)
                XCTAssertFalse($0.localizedDescription.contains("private"))
            }
        }
        XCTAssertThrowsError(try LiveWire.segment(#"{"message_type":"committed_transcript"}"#))
        XCTAssertThrowsError(try LiveWire.segment("broken"))
    }

    func testFinishDrainsAllFramesAndAggregatesEveryCommitExactlyOnce() async throws {
        let socket = LiveFixture()
        let connection = LiveConnection(socket: socket)
        let sent = Data((0..<653_040).map { UInt8(truncatingIfNeeded: $0) })
        for offset in stride(from: 0, to: sent.count, by: 2_004) {
            connection.append(sent[offset..<min(offset + 2_004, sent.count)])
        }
        let result = try await connection.finish()
        XCTAssertEqual(result, "segment 1 segment 2")
        var raw = Data()
        let packets = socket.sent
        for text in packets {
            let object = try JSONSerialization.jsonObject(with: Data(text.utf8)) as? [String: Any]
            let encoded = try XCTUnwrap(object?["audio_base_64"] as? String)
            raw.append(try XCTUnwrap(Data(base64Encoded: encoded)))
        }
        XCTAssertEqual(raw, sent)
        connection.append(sent)
        do { _ = try await connection.finish(); XCTFail("Repeated finish must not send twice") }
        catch { XCTAssertEqual(error as? SpeechError, .invalidInput) }
        XCTAssertEqual(socket.sent, packets)
        XCTAssertEqual(socket.closeCount, 1)
    }

    func testMissingFinalSegmentTimesOutAndCancelClosesOnlyOnce() async {
        let socket = LiveFixture(reply: false)
        let connection = LiveConnection(socket: socket, timeout: 80_000_000)
        connection.append(Data(repeating: 2, count: 320))
        do { _ = try await connection.finish(); XCTFail("Expected timeout") }
        catch { XCTAssertEqual(error as? SpeechError, .timeout) }
        XCTAssertEqual(socket.closeCount, 1)
        XCTAssertEqual(socket.sent.count, 1)

        let other = LiveFixture()
        let cancelled = LiveConnection(socket: other)
        cancelled.append(Data([0, 0]))
        cancelled.cancel()
        cancelled.cancel()
        do { _ = try await cancelled.finish(); XCTFail("Expected cancellation") }
        catch { XCTAssertTrue(error is CancellationError) }
        XCTAssertEqual(other.closeCount, 1)
        XCTAssertTrue(other.sent.isEmpty)
    }

    func testDisconnectedTransportNeverReplaysOrExposesProviderText() async {
        let socket = LiveFixture(disconnected: true)
        let connection = LiveConnection(socket: socket)
        connection.append(Data(repeating: 1, count: 32_000))
        do { _ = try await connection.finish(); XCTFail("Expected a transport error") }
        catch {
            XCTAssertEqual(error as? SpeechError, .network)
            XCTAssertFalse(error.localizedDescription.contains("sensitive"))
        }
        XCTAssertEqual(connection.failure, .network)
        XCTAssertEqual(socket.sent.count, 1)
        XCTAssertEqual(socket.closeCount, 1)
    }

    func testTaskCancellationInterruptsAnOutstandingFinalResponse() async {
        let socket = LiveFixture(reply: false)
        let connection = LiveConnection(socket: socket)
        connection.append(Data(repeating: 2, count: 6_400))
        let receiving = Task { try await connection.finish() }
        let cutoff = Date().addingTimeInterval(2)
        while socket.sent.isEmpty && Date() < cutoff { await Task.yield() }
        XCTAssertEqual(socket.sent.count, 1)
        receiving.cancel()
        do { _ = try await receiving.value; XCTFail("Expected cancellation") }
        catch { XCTAssertTrue(error is CancellationError) }
        XCTAssertEqual(socket.closeCount, 1)
    }
}
