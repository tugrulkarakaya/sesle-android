import XCTest
@testable import SesleCore

final class WeeklyStatsTests: XCTestCase {
    private let zone = TimeZone(identifier: "Europe/London")!
    private func date(_ value: String) -> Date { ISO8601DateFormatter().date(from: value)! }

    func testLocalSundayBoundaryAndDaylightSaving() {
        let first = date("2026-03-22T19:00:00Z")
        let second = date("2026-03-29T18:00:00Z")
        XCTAssertEqual(WeeklyStats.deadline(first, zone: zone), second)
        XCTAssertEqual(WeeklyStats.deadline(second.addingTimeInterval(-1), zone: zone), second)
        XCTAssertEqual(WeeklyStats.deadline(second, zone: zone), date("2026-04-05T18:00:00Z"))
    }

    func testPreviousWeekComparisonExpiresAndSkipsInactiveWeeks() {
        var weeks = WeeklyStats()
        let first = date("2026-03-18T11:00:00Z")
        let second = date("2026-03-24T11:00:00Z")
        weeks.record(words: 80, seconds: 30, at: first, zone: zone)
        XCTAssertNil(weeks.report(at: second, zone: zone))
        weeks.record(words: 60, seconds: 30, at: second, zone: zone)
        weeks.record(words: 40, seconds: 15, at: second, zone: zone)
        let report = weeks.report(at: second, zone: zone)
        XCTAssertEqual(report?.total.words, 100)
        XCTAssertEqual(report?.total.seconds, 45)
        XCTAssertEqual(report?.change, 25)
        let later = date("2026-04-11T11:00:00Z")
        weeks.record(words: 42, seconds: 12, at: later, zone: zone)
        XCTAssertNil(weeks.report(at: later, zone: zone)?.change)
    }

    func testStatisticsIndependentOfHistoryAndOldVaultMigration() throws {
        var data = StudioData()
        let old = try JSONEncoder().encode(data)
        data = try JSONDecoder().decode(StudioData.self, from: old)
        XCTAssertNil(data.weekly)
        data.preferences.history = false
        for _ in 1...12 { data.count("Private example", seconds: 3, privateNote: true) }
        XCTAssertEqual(data.weekly?.dictations, 10)
        XCTAssertEqual(data.weekly?.current?.words, 24)
        data.preferences.statistics = false
        data.count("Another example", seconds: 3, privateNote: true)
        XCTAssertEqual(data.weekly?.current?.seconds, 36)
        XCTAssertTrue(data.history.isEmpty)
        let encoded = try JSONEncoder().encode(data)
        XCTAssertFalse(String(decoding: encoded, as: UTF8.self).contains("Private example"))
        XCTAssertEqual(try JSONDecoder().decode(StudioData.self, from: encoded).weekly, data.weekly)
    }
}
