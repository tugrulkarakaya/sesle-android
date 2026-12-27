import XCTest
import SesleCore
@testable import SesleTelemetry

final class TelemetryTests: XCTestCase {
    let token = "phc_" + String(repeating: "x", count: 20)
    let dsn = String(repeating: "a", count: 32) + "@o12.ingest.de.sentry.io/345"
    var settings: [String: Any] {
        ["SeslePostHogToken": token, "SeslePostHogRegion": "eu", "SesleSentryDSN": dsn]
    }
    func sample(_ outcome: Outcome = .success) -> SesleTelemetry.Measurement {
        .init(model: .turbo, action: .edit, writer: .groq, outcome: outcome, elapsedMS: 850, writingMS: 320)
    }

    @MainActor func testBuildWithoutKeysOrWithInvalidHostsDoesNothing() async {
        let invalid = ["SeslePostHogToken": token, "SeslePostHogRegion": "other", "SesleSentryDSN": dsn + "?x"]
        for values in [[:], invalid] {
            let telemetry = Telemetry(settings: values, defaults: .standard)
            XCTAssertFalse(telemetry.needsNotice)
            XCTAssertTrue(telemetry.requests(sample()).isEmpty)
        }
    }

    @MainActor func testIndependentSwitchesAndNoticeSurviveRestart() async throws {
        let suite = UUID().uuidString
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let first = Telemetry(settings: ["SesleSentryDSN": dsn], defaults: defaults)
        XCTAssertTrue(first.needsNotice)
        XCTAssertTrue(first.requests(sample()).isEmpty)
        first.markShown()
        XCTAssertEqual(first.requests(sample()).count, 1)
        first.set(.sentry, enabled: false)
        let next = Telemetry(settings: settings, defaults: defaults)
        XCTAssertTrue(next.needsNotice)
        XCTAssertTrue(next.requests(sample()).isEmpty)
        next.markShown()
        XCTAssertFalse(next.needsNotice)
        XCTAssertEqual(next.requests(sample()).map { $0.0 }, [.posthog])
        next.set(.posthog, enabled: false)
        XCTAssertTrue(next.requests(sample(.failure)).isEmpty)
        next.set(.sentry, enabled: true)
        XCTAssertEqual(next.requests(sample(.failure)).count, 2)
    }

    func testPostHogAnonymousEvents() throws {
        let adapter = try XCTUnwrap(PostHog(token: token, region: "us"))
        func event() throws -> [String: Any] {
            let request = try XCTUnwrap(adapter.requests(sample()).first)
            XCTAssertEqual(request.url?.host, "us.i.posthog.com")
            return try XCTUnwrap(JSONSerialization.jsonObject(with: XCTUnwrap(request.httpBody)) as? [String: Any])
        }
        let row = try event()
        XCTAssertNotEqual(row["distinct_id"] as? String, try event()["distinct_id"] as? String)
        let properties = try XCTUnwrap(row["properties"] as? [String: Any])
        XCTAssertEqual(Set(properties.keys), ["issue", "provider", "platform", "writer", "speech_model", "outcome", "mode",
            "$process_person_profile", "$geoip_disable", "stop_to_result_ms", "writing_ms", "speech_ms"])
        XCTAssertEqual(properties["$process_person_profile"] as? Bool, false)
        XCTAssertEqual(properties["speech_ms"] as? Int, 530)
    }

    func testBoundedErrorCategories() {
        XCTAssertEqual(Issue(.http(429)), .quota)
        XCTAssertEqual(Issue(.http(1234567)), .service)
        XCTAssertEqual(Issue(nil), .unknown)
    }

    func testSentryTraceAndFailure() throws {
        let adapter = try XCTUnwrap(Sentry(dsn: dsn))
        XCTAssertEqual(try adapter.requests(sample()).count, 1)
        let requests = try adapter.requests(sample(.failure))
        XCTAssertEqual(requests.count, 2)
        XCTAssertEqual(requests.first?.url?.absoluteString, "https://o12.ingest.de.sentry.io/api/345/envelope/")
        for (index, request) in requests.enumerated() {
            let rows = try XCTUnwrap(request.httpBody).split(separator: 10).map {
                try XCTUnwrap(JSONSerialization.jsonObject(with: Data($0)) as? [String: Any])
            }
            XCTAssertEqual(rows.count, 3)
            XCTAssertEqual(rows[0]["event_id"] as? String, rows[2]["event_id"] as? String)
            XCTAssertEqual(rows[1]["type"] as? String, index == 0 ? "transaction" : "event")
            if index == 0 { XCTAssertEqual((rows[2]["spans"] as? [Any])?.count, 2) }
            else { XCTAssertEqual(rows[2]["message"] as? String, "Voice processing failure") }
        }
    }
}
