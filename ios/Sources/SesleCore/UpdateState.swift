import Foundation

/// Each endpoint keeps its own validator, success time and retry clock.
public struct UpdateState: Codable, Sendable {
    public init() {}

    public struct Status: Codable, Sendable {
        public private(set) var checked: Date?
        public private(set) var failure: Date?
        public private(set) var etag: String?

        public func due(at now: Date) -> Bool {
            guard let last = failure ?? checked else { return true }
            let age = now.timeIntervalSince(last)
            return age < 0 || age >= (failure == nil ? 86400 : 3600)
        }

        public mutating func success(_ date: Date, tag: String?) {
            checked = date
            failure = nil
            etag = tag
        }

        public mutating func failed(_ date: Date) { failure = date }
    }

    public var models = Status()
    public var app = Status()
    public private(set) var release: String?
    public private(set) var envelope: Data?
    public private(set) var revision = 0

    public mutating func invalidateCache() {
        models = Status()
        envelope = nil
    }

    public mutating func accept(_ catalog: ModelCatalog, data: Data) throws {
        guard catalog.revision > revision || (catalog.revision == revision && (envelope == data || envelope == nil))
        else { throw ModelCatalog.Invalid.rollback }
        envelope = data
        revision = catalog.revision
    }

    private static func parts(_ version: String) -> [Int]? {
        let components = version.split(separator: ".", omittingEmptySubsequences: false)
        guard components.count == 3, components.allSatisfy({ part in
            (1...8).contains(part.utf8.count) && (part.count == 1 || part.first != "0") &&
                part.utf8.allSatisfy { (48...57).contains($0) }
        }) else { return nil }
        return components.compactMap { Int($0) }
    }

    public mutating func readReleases(_ data: Data) throws {
        struct Release: Decodable {
            let tag_name: String
            let prerelease: Bool
            let draft: Bool
        }
        let releases = try JSONDecoder().decode([Release].self, from: data)
        var latest: String?
        var best = [Int]()
        for item in releases where !item.draft && !item.prerelease && item.tag_name.hasPrefix("ios-v") {
            let version = String(item.tag_name.dropFirst(5))
            guard let parts = Self.parts(version), best.lexicographicallyPrecedes(parts) else { continue }
            best = parts
            latest = version
        }
        release = latest
    }

    public func available(over installed: String) -> String? {
        guard let release, let candidate = Self.parts(release), let current = Self.parts(installed),
              current.lexicographicallyPrecedes(candidate) else { return nil }
        return release
    }
}
