import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif

/// Only Chat Completions identifiers and price estimates. Never used to build a URL.
public struct ModelCatalog: Sendable {
    public let revision: Int
    public let ratesDate: String
    public let writers: [String]
    let tokenRates: [String: [Double]]
    let audio: [String: [Double]]

    private struct Snapshot: Decodable {
        struct Range: Decodable {
            let min: Int
            let max: Int?
            func contains(_ build: Int) -> Bool { min > 0 && min <= build && build <= (max ?? Int.max) }
        }
        struct Writer: Decodable {
            let id: String
            let capability: String
            let builds: [String: Range]?
            let usdPerMillion: [Double]?
        }
        let schema: Int
        let revision: Int
        let ratesDate: String
        let builds: [String: Range]
        let openRouterWriters: [Writer]
        let audioUSDPerHour: [String: [Double]]
    }

    public enum Invalid: Error { case signature, content, rollback }

    init(payload: Data, build: Int) throws {
        let data = try JSONDecoder().decode(Snapshot.self, from: payload)
        guard data.schema == 1, (1...2147483647).contains(data.revision),
              data.builds["ios"]?.contains(build) == true, (1...64).contains(data.openRouterWriters.count),
              data.ratesDate.range(of: #"^[0-9]{4}-[0-9]{2}-[0-9]{2}$"#, options: .regularExpression) != nil
        else { throw Invalid.content }
        func valid(_ pair: [Double]) -> Bool { pair.count == 2 && pair.allSatisfy { (0...10000).contains($0) } }
        var ids = [String]()
        var prices = [String: [Double]]()
        var seen = Set<String>()
        for item in data.openRouterWriters {
            let name = item.id
            guard name.utf8.count <= 128, !name.contains(".."), seen.insert(name).inserted,
                  name.range(of: #"^[a-zA-Z0-9][a-zA-Z0-9._-]*/[a-zA-Z0-9][a-zA-Z0-9._-]*(?::free)?\z"#,
                             options: .regularExpression) != nil else { throw Invalid.content }
            guard item.capability == "chat-v1" else { continue }
            if let bounds = item.builds, bounds["ios"]?.contains(build) != true { continue }
            ids.append(name)
            if let pair = item.usdPerMillion {
                guard valid(pair) else { throw Invalid.content }
                prices[name] = pair
            }
        }
        guard !ids.isEmpty, data.audioUSDPerHour.values.allSatisfy({ valid($0) && $0[0] <= $0[1] })
        else { throw Invalid.content }
        writers = ids
        tokenRates = prices
        audio = data.audioUSDPerHour
        revision = data.revision
        ratesDate = data.ratesDate
    }

    #if canImport(CryptoKit)
    public static func verified(_ data: Data, build: Int) throws -> ModelCatalog {
        struct Envelope: Decodable { let payload: Data; let signature: Data }
        guard data.count <= 65536 else { throw Invalid.content }
        let file = try JSONDecoder().decode(Envelope.self, from: data)
        let pin = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAED8S3b+MF986auIBnzri5oelxckDs4SF3bOHFkHIVhvztWj6OZNwZhKZqlCsUh1ujBsLudEzQEL+sXB8IltBqQg=="
        guard let der = Data(base64Encoded: pin) else { throw Invalid.signature }
        let key = try P256.Signing.PublicKey(derRepresentation: der)
        let signature = try P256.Signing.ECDSASignature(derRepresentation: file.signature)
        guard key.isValidSignature(signature, for: file.payload) else { throw Invalid.signature }
        return try ModelCatalog(payload: file.payload, build: build)
    }
    #endif

    private final class Storage: @unchecked Sendable {
        let lock = NSLock()
        var current: ModelCatalog?
    }
    private static let cache = Storage()
    public static var active: ModelCatalog? {
        cache.lock.withLock { cache.current }
    }

    public func activate() {
        Self.cache.lock.withLock { Self.cache.current = self }
    }
}
