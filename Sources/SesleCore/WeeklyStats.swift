import Foundation

/// A bounded pair of local reporting periods. No audio, text, or individual event times.
public struct WeeklyStats: Codable, Equatable, Sendable {
    public struct Total: Codable, Equatable, Sendable {
        public let sunday: Int
        public var words: Int
        public var seconds: Int
    }
    public private(set) var current: Total?
    private var previous: Total?
    public private(set) var dictations = 0
    public init() {}

    public static func deadline(_ date: Date, zone: TimeZone = .current) -> Date {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = zone
        var match = DateComponents()
        match.hour = 19
        match.minute = 0
        match.second = 0
        match.weekday = 1
        return calendar.nextDate(after: date, matching: match, matchingPolicy: .nextTime)!
    }

    private static func day(_ date: Date, _ zone: TimeZone) -> Int {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = zone
        return cal.component(.year, from: date) * 10000 + cal.component(.month, from: date) * 100 +
            cal.component(.day, from: date)
    }

    public mutating func record(words: Int, seconds: Int, at date: Date, zone: TimeZone = .current) {
        let sunday = Self.deadline(date, zone: zone)
        let id = Self.day(sunday, zone)
        if current?.sunday != id {
            var cal = Calendar(identifier: .gregorian)
            cal.timeZone = zone
            let prior = Self.day(cal.date(byAdding: .day, value: -7, to: sunday)!, zone)
            previous = current?.sunday == prior ? current : nil
            current = Total(sunday: id, words: 0, seconds: 0)
        }
        current?.words += words
        current?.seconds += seconds
        dictations = min(dictations + 1, 10)
    }

    public func report(at date: Date, zone: TimeZone = .current) -> (date: Date, total: Total, change: Int?)? {
        guard let current else { return nil }
        let deadline = Self.deadline(date, zone: zone)
        guard current.sunday == Self.day(deadline, zone) else { return nil }
        var change: Int?
        if let prior = previous?.words, prior > 0 {
            change = Int((100 * Double(current.words - prior) / Double(prior)).rounded())
        }
        return (deadline, current, change)
    }
}
