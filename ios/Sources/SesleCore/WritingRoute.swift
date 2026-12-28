import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

public enum WritingTask: String, CaseIterable, Codable, Sendable {
    case smart, compose, revise
}

/// Speech never goes to a text-only provider. Keys stay in the provider's own Keychain account.
public enum WritingProvider: String, CaseIterable, Codable, Sendable {
    case groq = "Groq", router = "OpenRouter", anthropic = "Anthropic"
    case openAI = "OpenAI", gemini = "Gemini", cloudflare = "Cloudflare Direct", worker = "Cloudflare"

    // The original Worker raw value is part of saved routes.
    public var title: String { self == .worker ? "Cloudflare Worker" : rawValue }

    public static let largeWorker = "@cf/openai/gpt-oss-120b"
    public static let haiku = "claude-haiku-5-5"
    public static let sonnet = "claude-sonnet-5-6"

    public var presets: [String] {
        switch self {
        case .groq: return [RouterEditor.standard.rawValue, RouterEditor.large.rawValue]
        case .router: return ModelCatalog.active?.writers ?? RouterEditor.allCases.filter { $0 != .custom }.map(\.rawValue)
        case .anthropic: return [Self.haiku, Self.sonnet]
        case .openAI: return [SpeechModel.openAIFull.editorID]
        case .gemini: return [SpeechModel.geminiLite.editorID, SpeechModel.geminiFlash.editorID]
        case .cloudflare, .worker: return [SpeechModel.workersAI.editorID, Self.largeWorker]
        }
    }

    var service: SpeechModel? {
        switch self {
        case .groq: return .turbo
        case .router: return .routerTurbo
        case .openAI: return .openAIFull
        case .gemini: return .geminiLite
        case .cloudflare: return .cloudflare
        case .worker: return .workersAI
        case .anthropic: return nil
        }
    }

    public static func name(_ id: String) -> String {
        switch id {
        case RouterEditor.standard.rawValue, SpeechModel.workersAI.editorID: return "GPT-OSS 20B"
        case RouterEditor.large.rawValue, largeWorker: return "GPT-OSS 120B"
        case RouterEditor.luna.rawValue, SpeechModel.openAIFull.editorID: return "GPT-6 Luna"
        case RouterEditor.haiku.rawValue, haiku: return "Claude Haiku 5.5"
        case RouterEditor.sonnet.rawValue, sonnet: return "Claude Sonnet 5.6"
        case SpeechModel.geminiLite.editorID: return "Gemini 3.5 Flash-Lite"
        case SpeechModel.geminiFlash.editorID: return "Gemini 3.8 Flash"
        default: return id
        }
    }
}

public struct WritingRoute: Equatable, Codable, Sendable {
    public let provider: WritingProvider
    public let modelID: String
    public let workerURL: String
    public let separateKey: Bool

    public init(_ provider: WritingProvider, _ modelID: String, workerURL: String = "", separateKey: Bool = false) {
        self.separateKey = separateKey
        self.provider = provider
        self.modelID = modelID.trimmingCharacters(in: .whitespacesAndNewlines)
        self.workerURL = provider == .worker ? workerURL.trimmingCharacters(in: .whitespacesAndNewlines) : ""
    }

    public var account: String {
        let service = provider == .worker ? "worker." + workerURL.lowercased() : "provider." + provider.rawValue
        return separateKey ? "writing." + service : service
    }

    public var title: String {
        let name = WritingProvider.name(modelID)
        return provider == .gemini && name.hasPrefix("Gemini ") ? name : provider.title + " · " + name
    }

    /// Verification is always repeated on save, including after changing a Worker token.
    public func availableWorkerModels(key: String) async throws -> [String] {
        guard provider == .worker else { throw SpeechError.invalidModel }
        let client = try SpeechClient(model: .workersAI, key: key, workerURL: workerURL)
        let available = try await client.capabilities(writing: true)
        return provider.presets.filter(available.contains)
    }
}

extension Preferences {
    public var speechID: String {
        let custom = transcriptionID.trimmingCharacters(in: .whitespacesAndNewlines)
        return custom.isEmpty ? model.transcriptionID : custom
    }

    public var defaultWriter: WritingRoute {
        let custom = editorID.trimmingCharacters(in: .whitespacesAndNewlines)
        // All speech services have a matching text service. Never substitute a different provider.
        let provider = WritingProvider(rawValue: model.provider)!
        return WritingRoute(provider, custom.isEmpty ? model.editorID : custom, workerURL: workerURL)
    }

    public func followsSpeech(_ task: WritingTask) -> Bool { writingOverrides?[task.rawValue] == nil }

    public func route(_ task: WritingTask) -> WritingRoute {
        writingOverrides?[task.rawValue] ?? defaultWriter
    }

    public mutating func resetWriter(_ task: WritingTask) { writingOverrides?[task.rawValue] = nil }

    public mutating func copyWriting(from saved: Preferences) {
        writingOverrides = saved.writingOverrides
        workerModels = saved.workerModels
    }

    public func workerEditors(_ account: String) -> [String] {
        workerModels?[account] ?? [SpeechModel.workersAI.editorID]
    }

    mutating func rememberWorker(_ account: String, models: [String]) {
        if workerModels == nil { workerModels = [:] }
        workerModels?[account] = WritingProvider.worker.presets.filter(models.contains)
    }

    public mutating func verifyWriter(_ route: WritingRoute, task: WritingTask, key: String) async throws {
        try await verifyWriter(route, task: task, key: key, send: { try await SpeechHTTP.send($0) })
    }

    mutating func verifyWriter(_ route: WritingRoute, task: WritingTask, key: String,
                               send: @escaping SpeechTransport) async throws {
        let client = try WritingClient(route: route, key: key, send: send)
        let models = try await client.verify()
        try Task.checkCancellation()
        if route.provider == .worker { rememberWorker(route.account, models: models) }
        if writingOverrides == nil { writingOverrides = [:] }
        writingOverrides?[task.rawValue] = route
    }

    public func writer(_ task: WritingTask, key: String) throws -> WritingClient {
        try writer(task, key: key, send: { try await SpeechHTTP.send($0) })
    }

    func writer(_ task: WritingTask, key: String, send: @escaping SpeechTransport) throws -> WritingClient {
        let path = route(task)
        if path.provider == .worker {
            if followsSpeech(task), requiresWorkerVerification { throw SpeechError.workerUpgrade }
            guard workerEditors(path.account).contains(path.modelID) else { throw SpeechError.invalidModel }
        }
        return try WritingClient(route: path, key: key, send: send)
    }
}

/// Exposes just the text operations. A caller cannot accidentally upload a recording to this route.
public struct WritingClient: Sendable {
    private enum Service: Sendable {
        case shared(SpeechClient)
        case anthropic(Anthropic)
    }
    private let service: Service

    init(_ client: SpeechClient) { service = .shared(client) }

    fileprivate init(route: WritingRoute, key: String, send: @escaping SpeechTransport) throws {
        guard !route.modelID.isEmpty else { throw SpeechError.invalidModel }
        if let model = route.provider.service {
            service = .shared(try SpeechClient(model: model, key: key, workerURL: route.workerURL,
                editorModel: route.modelID, workerLarge: route.provider == .worker, send: send))
        } else {
            service = .anthropic(try Anthropic(key: key, model: route.modelID, send: send))
        }
    }

    fileprivate func verify() async throws -> [String] {
        switch service {
        case .shared(let client): return try await client.capabilities(writing: true)
        case .anthropic(let client): return try await client.verify()
        }
    }

    func generate(instruction: String, input: String, drafts: Bool = false) async throws -> String {
        switch service {
        case .shared(let client): return try await client.generate(instruction: instruction, input: input, drafts: drafts)
        case .anthropic(let client): return try await client.generate(instruction: instruction, input: input, drafts: drafts)
        }
    }
}

private struct Anthropic: Sendable {
    let key: String
    let model: String
    let send: SpeechTransport

    init(key: String, model: String, send: @escaping SpeechTransport) throws {
        let token = key.trimmingCharacters(in: .whitespacesAndNewlines)
        guard token.range(of: #"^sk-ant-[A-Za-z0-9_.-]{12,505}$"#, options: .regularExpression) != nil
            else { throw SpeechError.invalidKey }
        guard WritingProvider.anthropic.presets.contains(model) else { throw SpeechError.invalidModel }
        self.key = token
        self.model = model
        self.send = send
    }

    private func matches(_ info: SpeechJSON, field: String) -> Bool {
        guard let id = info[field] as? String, info["error"] == nil || info["error"] is NSNull else { return false }
        return id == model || id.range(of: "^" + model + "-[0-9]{8}$", options: .regularExpression) != nil
    }

    func verify() async throws -> [String] {
        let info = try await request("models/\(model)")
        guard matches(info, field: "id") else { throw SpeechError.invalidModel }
        return [model]
    }

    func generate(instruction: String, input: String, drafts: Bool) async throws -> String {
        guard input.utf16.count <= 32_768 else { throw SpeechError.tooLarge }
        let reply = try await request("messages", payload: [
            "model": model, "system": instruction, "max_tokens": input.utf16.count < 1200 ? 2048 : 8192,
            "output_config": ["effort": "low"], "messages": [["role": "user", "content": input]]
        ])
        guard reply["stop_reason"] as? String == "end_turn", reply["role"] as? String == "assistant",
              matches(reply, field: "model"),
              let blocks = reply["content"] as? [SpeechJSON] else { throw SpeechError.invalidResponse }
        let text = try blocks.compactMap { block -> String? in
            if ["thinking", "redacted_thinking"].contains(block["type"] as? String ?? "") { return nil }
            guard block["type"] as? String == "text", let text = block["text"] as? String
            else { throw SpeechError.invalidResponse }
            return text
        }.joined()
        return try SpeechClient.checked(text, limit: drafts ? 131_072 : 32_768)
    }

    private func request(_ path: String, payload: SpeechJSON? = nil) async throws -> SpeechJSON {
        guard let url = URL(string: "https://api.anthropic.com/v1/" + path) else { throw SpeechError.invalidModel }
        var req = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: payload == nil ? 15 : 120)
        req.setValue(key, forHTTPHeaderField: "x-api-key")
        req.setValue("2023-06-01", forHTTPHeaderField: "anthropic-version")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        req.setValue("no-store", forHTTPHeaderField: "Cache-Control")
        if let payload {
            req.httpMethod = "POST"
            req.httpBody = try SpeechClient.json(payload)
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        return try await SpeechClient.response(req, router: false, send: send)
    }
}
