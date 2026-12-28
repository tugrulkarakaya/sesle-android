import Foundation

private let models: [String: SpeechModel] = [
    "TURBO": .turbo, "FULL": .full, "OPENAI_FULL": .openAIFull, "OR_TURBO": .routerTurbo,
    "OR_FULL": .routerFull, "GEMINI_LITE": .geminiLite, "GEMINI_FLASH": .geminiFlash,
    "CF_DIRECT": .cloudflare, "CF_TURBO": .workersAI, "SCRIBE": .scribe, "LIVE": .live
]
private let providers: [String: WritingProvider] = [
    "GROQ": .groq, "OPENAI": .openAI, "OPENROUTER": .router, "GEMINI": .gemini,
    "ANTHROPIC": .anthropic, "CLOUDFLARE": .cloudflare, "WORKER": .worker
]
private let priorities: [String: RoutingPriority] = ["AUTO": .automatic, "CHEAPEST": .price, "FASTEST": .speed]
private let roles: [String: WritingTask] = ["EDIT": .smart, "COMPOSE": .compose, "REVISE": .revise]

private func name<T: Equatable>(_ value: T, in table: [String: T]) throws -> String {
    guard let id = table.first(where: { $0.value == value })?.key else { throw LibraryError.invalidData }
    return id
}

public struct TransferSettings: Codable, Sendable {
    private struct Writer: Codable, Sendable {
        let provider, model: String
        let separate: Bool?
    }
    private let speech, priority, editor, language: String
    private let smart: Bool
    private let tones: [String: String]
    private let writers: [String: Writer]
    public init(_ p: Preferences) throws {
        speech = try name(p.model, in: models)
        priority = try name(p.routingPriority ?? .automatic, in: priorities)
        editor = p.routerEditor == .custom ? p.customRouterEditor ?? "" : (p.routerEditor ?? .standard).rawValue
        smart = p.smart
        language = p.language
        var styles = [String: String]()
        for group in Audience.allCases {
            styles[group.rawValue.uppercased()] = (p.tones[group.rawValue] ?? "formal")
                .uppercased().replacingOccurrences(of: " ", with: "_")
        }
        tones = styles
        var routes = [String: Writer]()
        for (id, task) in roles where !p.followsSpeech(task) {
            let route = p.route(task)
            routes[id] = Writer(provider: try name(route.provider, in: providers), model: route.modelID,
                                separate: route.separateKey)
        }
        writers = routes
        _ = try applying(to: p)
    }

    private func validRouter(_ id: String) -> Bool {
        id.utf8.count <= 128 && !id.contains("..") &&
            id.range(of: #"^[a-zA-Z0-9][a-zA-Z0-9._-]*/[a-zA-Z0-9][a-zA-Z0-9._-]*(?::free)?$"#,
                     options: .regularExpression) != nil
    }

    public func applying(to local: Preferences, keys: [TransferKey] = []) throws -> Preferences {
        guard let model = models[speech], let route = priorities[priority], validRouter(editor),
              language.isEmpty || language.range(of: "^[a-z]{2}$", options: .regularExpression) != nil
        else { throw LibraryError.invalidData }
        var p = local
        p.model = model
        p.models[model.rawValue] = nil
        p.editors[model.rawValue] = nil
        p.routingPriority = route
        p.routerEditor = RouterEditor(rawValue: editor) ?? .custom
        p.customRouterEditor = editor
        p.smart = smart
        p.language = language
        for group in Audience.allCases {
            guard let tone = tones[group.rawValue.uppercased()]?.lowercased().replacingOccurrences(of: "_", with: " "),
                  group.options.contains(tone) else { throw LibraryError.invalidData }
            p.tones[group.rawValue] = tone
        }
        p.writingOverrides = [:]
        for (role, item) in writers {
            guard let task = roles[role], let target = providers[item.provider],
                  target == .router ? validRouter(item.model) : target.presets.contains(item.model)
            else { throw LibraryError.invalidData }
            let separate = item.separate ?? keys.contains { $0.service == target && $0.writingOnly }
            p.writingOverrides?[task.rawValue] = WritingRoute(target, item.model, workerURL: p.workerURL,
                                                              separateKey: separate)
        }
        return p
    }
}

public struct TransferKey: Codable, Sendable {
    private let provider: String
    public let key: String
    public let host: String?
    public let writingOnly: Bool
    public var service: WritingProvider? { providers[provider] }
    public var account: String {
        (writingOnly ? "writing." : "") + (host.map { "worker." + $0.lowercased() } ?? "provider." + (service?.rawValue ?? ""))
    }
    public init(service: WritingProvider, key: String, host: String?, writingOnly: Bool) throws {
        provider = try name(service, in: providers)
        self.key = key
        self.host = host
        self.writingOnly = writingOnly
        try validate()
    }
    func validate() throws {
        guard let service, (service == .worker) == (host != nil) else { throw LibraryError.invalidData }
        if let model = service.service {
            _ = try model.endpoint(key: key, workerURL: host ?? "")
        } else if !key.hasPrefix("sk-ant-") || !(19...512).contains(key.utf8.count) {
            throw LibraryError.invalidData
        }
    }
}

public enum SharePart: CaseIterable, Sendable { case notes, dictionary, snippets }

/// Only a reviewed selection can enter a copy. Never serialize StudioData or a sync link.
public struct LibraryShare: Codable, Sendable {
    private let format: String
    public let library: LibrarySnapshot
    public let settings: TransferSettings?
    private let keys: [TransferKey]?
    public var credentials: [TransferKey] { keys ?? [] }
    private static let prefix = Data("SESLECOPY1".utf8)

    public init(_ local: LibrarySnapshot, parts: Set<SharePart>, settings: TransferSettings? = nil,
                credentials: [TransferKey] = []) throws {
        format = "sesle-library-share-1"
        library = LibrarySnapshot(notes: parts.contains(.notes) ? local.notes : [],
                                  phrases: local.phrases.filter { parts.contains($0.snippet ? .snippets : .dictionary) })
        self.settings = settings
        keys = credentials.isEmpty ? nil : credentials
        try validate(protectedKeys: !credentials.isEmpty)
    }

    private func validate(protectedKeys: Bool) throws {
        guard format == "sesle-library-share-1", library.revision == nil,
              !library.notes.isEmpty || !library.phrases.isEmpty || settings != nil || !credentials.isEmpty,
              keys == nil || (protectedKeys && (1...14).contains(credentials.count)),
              Set(credentials.map(\.account)).count == credentials.count else { throw LibraryError.invalidData }
        try library.validate()
        for item in credentials { try item.validate() }
        _ = try settings?.applying(to: Preferences())
    }

    static func parse(_ data: Data, protectedKeys: Bool = false) throws -> Self {
        guard data.count <= LibraryExchange.maxBytes else { throw LibraryError.limitExceeded }
        let result = try JSONDecoder().decode(Self.self, from: data)
        try result.validate(protectedKeys: protectedKeys)
        return result
    }

    public func adding(to local: LibrarySnapshot) throws -> LibrarySnapshot {
        let notes = Set(local.notes), phrases = Set(local.phrases)
        let result = LibrarySnapshot(notes: local.notes + library.notes.filter { !notes.contains($0) },
                                     phrases: local.phrases + library.phrases.filter { !phrases.contains($0) })
        try result.validate()
        return result
    }

    private static let symbols = Array("23456789ABCDEFGHJKLMNPQRSTUVWXYZ".utf8)

    public static func validCode(_ code: String) -> Bool {
        switch code.utf8.count {
        case 4: return code.utf8.allSatisfy { (48...57).contains($0) }
        case 20: return code.utf8.allSatisfy { symbols.contains($0) }
        default: return false
        }
    }

    public static func codeLength(_ data: Data) throws -> Int {
        guard data.count >= prefix.count + 55, data.count <= LibraryExchange.maxBytes, data.starts(with: prefix),
              [4,20].contains(data[prefix.count]) else { throw LibraryError.invalidData }
        return Int(data[prefix.count])
    }

    #if canImport(CryptoKit) && canImport(CommonCrypto) && canImport(Security)
    public func seal() throws -> (Data, String) {
        let length = credentials.isEmpty ? 4 : 20
        let alphabet = credentials.isEmpty ? Array("0123456789".utf8) : Self.symbols
        let code = String(decoding: (0..<length).map { _ in alphabet[Int.random(in: alphabet.indices)] }, as: UTF8.self)
        var raw = try JSONEncoder().encode(self)
        defer { raw.resetBytes(in: raw.startIndex..<raw.endIndex) }
        let data = try Self.prefix + Data([UInt8(length)]) + LibraryCipher.encrypt(raw, password: "Sesle-copy-v1/" + code)
        guard data.count <= LibraryExchange.maxBytes else { throw LibraryError.limitExceeded }
        return (data, code)
    }

    public static func open(_ data: Data, code: String) throws -> Self {
        guard try codeLength(data) == code.utf8.count, validCode(code) else {
            throw LibraryError.invalidData
        }
        var raw = try LibraryCipher.decrypt(Data(data.dropFirst(prefix.count + 1)), password: "Sesle-copy-v1/" + code)
        defer { raw.resetBytes(in: raw.startIndex..<raw.endIndex) }
        return try parse(raw, protectedKeys: code.count == 20)
    }
    #endif
}
