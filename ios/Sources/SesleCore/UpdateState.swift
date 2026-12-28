import Foundation

public enum UpdateSource: String, Codable, Sendable {
    case github, appStore, testFlight, marketplace

    public var automaticallyChecked: Bool { self == .github || self == .appStore }

    public static func countryCode(_ region: String) -> String? {
        // StoreKit uses ISO 3166 alpha-3. Lookup requires alpha-2.
        guard [2, 3].contains(region.utf8.count), region.uppercased().utf8.allSatisfy({ (65...90).contains($0) }),
              let code = Locale(identifier: "en_" + region.uppercased()).region?.identifier,
              code.count == 2 else { return nil }
        return code
    }

    public func lookup(bundle: String, country: String) -> URL? {
        switch self {
        case .github:
            return URL(string: "https://api.github.com/repositories/1512836154/releases?per_page=30")
        case .appStore:
            guard !bundle.isEmpty, let region = Self.countryCode(country) else { return nil }
            var parts = URLComponents(string: "https://itunes.apple.com/lookup")
            parts?.queryItems = [URLQueryItem(name: "bundleId", value: bundle),
                                 URLQueryItem(name: "country", value: region)]
            return parts?.url
        case .testFlight, .marketplace: return nil
        }
    }
}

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
    public private(set) var source: UpdateSource?
    private var storeID: UInt64?
    private var storeCountry: String?

    /// Preserve model validators and the verified snapshot when installation channels change.
    public mutating func select(_ source: UpdateSource?, country: String? = nil) {
        let storefront = source == .appStore ? country : nil
        guard self.source != source || storeCountry != storefront else { return }
        self.source = source
        storeCountry = storefront
        storeID = nil
        release = nil
        app = Status()
    }

    public mutating func readStore(_ data: Data, bundle: String) throws {
        struct Lookup: Decodable {
            struct Item: Decodable {
                let bundleId: String
                let version: String
                let trackId: UInt64
            }
            let results: [Item]
        }
        let lookup = try JSONDecoder().decode(Lookup.self, from: data)
        guard source == .appStore, let item = lookup.results.first(where: { $0.bundleId == bundle }),
              item.trackId > 0, Self.parts(item.version, allowShort: true) != nil else {
            throw URLError(.cannotParseResponse)
        }
        storeID = item.trackId
        release = item.version
    }

    public func destination(over installed: String) -> URL? {
        guard let version = available(over: installed) else { return nil }
        switch source {
        case .github:
            return URL(string: "https://github.com/tugrulkarakaya/sesle-android/releases/tag/ios-v" + version)
        case .appStore:
            guard let storeID else { return nil }
            return URL(string: "https://apps.apple.com/app/id" + String(storeID))
        default: return nil
        }
    }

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

    private static func parts(_ version: String, allowShort: Bool = false) -> [Int]? {
        let components = version.split(separator: ".", omittingEmptySubsequences: false)
        guard components.count == 3 || (allowShort && (1...2).contains(components.count)), components.allSatisfy({ part in
            (1...8).contains(part.utf8.count) && (part.count == 1 || part.first != "0") &&
                part.utf8.allSatisfy { (48...57).contains($0) }
        }) else { return nil }
        return components.compactMap { Int($0) } + Array(repeating: 0, count: 3 - components.count)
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
        guard let release, let candidate = Self.parts(release, allowShort: source == .appStore),
              let current = Self.parts(installed, allowShort: true),
              current.lexicographicallyPrecedes(candidate) else { return nil }
        return release
    }
}
