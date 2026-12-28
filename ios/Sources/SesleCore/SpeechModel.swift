import Foundation

/// OpenRouter STT supports provider priorities with fallback via provider.order.
public enum RoutingPriority: String, Codable, CaseIterable, Sendable {
    case automatic, price, speed

    var firstProvider: String? {
        switch self {
        case .automatic: return nil
        case .price: return "deepinfra/us"
        case .speed: return "groq"
        }
    }
}

public enum RouterEditor: String, Codable, CaseIterable, Sendable {
    case standard = "openai/gpt-oss-20b"
    case luna = "openai/gpt-6-luna"
    case large = "openai/gpt-oss-120b"
    case haiku = "anthropic/claude-haiku-5.5"
    case sonnet = "anthropic/claude-sonnet-5.6"
    case custom = ""
}

/// Each case is a complete route. Never reuse a stored route for a different provider.
public enum SpeechModel: String, CaseIterable, Codable, Sendable {
    case turbo, full, openAIFull, geminiLite, geminiFlash
    case routerTurbo, routerFull, cloudflare, workersAI, scribe, live

    public init(from decoder: Decoder) throws {
        let raw = try decoder.singleValueContainer().decode(String.self)
        switch raw {
        case "openAIMini": self = .openAIFull
        // Retired Worker routes stay disconnected until the user verifies the new route.
        case "edgeTurbo", "edgeFull": self = .workersAI
        default:
            guard let model = Self(rawValue: raw) else { throw SpeechError.invalidModel }
            self = model
        }
    }

    public var provider: String {
        switch self {
        case .turbo, .full: return "Groq"
        case .openAIFull: return "OpenAI"
        case .geminiLite, .geminiFlash: return "Gemini"
        case .routerTurbo, .routerFull: return "OpenRouter"
        case .cloudflare: return "Cloudflare Direct"
        case .workersAI, .scribe, .live: return "Cloudflare"
        }
    }

    public var title: String {
        switch self {
        case .turbo: return "Groq · Whisper Turbo"
        case .full: return "Groq · Whisper V3"
        case .openAIFull: return "OpenAI · GPT Transcribe"
        case .geminiLite: return "Gemini 3.5 Flash-Lite"
        case .geminiFlash: return "Gemini 3.8 Flash"
        case .routerTurbo: return "OpenRouter · Whisper Turbo"
        case .routerFull: return "OpenRouter · Whisper V3"
        case .cloudflare: return "Cloudflare Direct · Whisper Turbo"
        case .workersAI: return "Cloudflare Worker · Whisper Turbo"
        case .scribe: return "Cloudflare Worker · ElevenLabs Scribe V3"
        case .live: return "Cloudflare Worker · Scribe Live"
        }
    }

    public var transcriptionID: String {
        switch self {
        case .turbo: return "whisper-large-v3-turbo"
        case .full: return "whisper-large-v3"
        case .openAIFull: return "gpt-transcribe"
        case .routerTurbo: return "openai/whisper-large-v3-turbo"
        case .routerFull: return "openai/whisper-large-v3"
        case .geminiLite: return "gemini-3.5-flash-lite"
        case .geminiFlash: return "gemini-3.8-flash"
        case .cloudflare, .workersAI: return "@cf/openai/whisper-large-v3-turbo"
        case .scribe: return "elevenlabs/scribe-v3"
        case .live: return "scribe_v3_live"
        }
    }

    public var editorID: String {
        switch self {
        case .openAIFull: return "gpt-6-luna"
        case .geminiLite, .geminiFlash: return transcriptionID
        case .cloudflare, .workersAI, .scribe, .live: return "@cf/openai/gpt-oss-20b"
        default: return RouterEditor.standard.rawValue
        }
    }

    public var isRouter: Bool { self == .routerTurbo || self == .routerFull }
    public var isWorker: Bool { self == .workersAI || self == .scribe || self == .live }
    public var providerTitle: String { isWorker ? "Cloudflare Worker" : provider }

    func endpoint(key: String, workerURL: String) throws -> String {
        if self == .cloudflare {
            let credential = try CloudflareCredential(key)
            return "https://api.cloudflare.com/client/v4/accounts/\(credential.accountID)/ai"
        }
        guard (12...1024).contains(key.utf8.count),
              key.utf8.allSatisfy({ (33...126).contains($0) }) else { throw SpeechError.invalidKey }
        if key.lowercased().hasPrefix("sk-ant-") || (!isRouter && key.lowercased().hasPrefix("sk-or-")) { throw SpeechError.invalidKey }
        switch self {
        case .turbo, .full:
            guard key.hasPrefix("gsk_") else { throw SpeechError.invalidKey }
            return "https://api.groq.com/openai/v1"
        case .openAIFull:
            guard key.hasPrefix("sk-") else { throw SpeechError.invalidKey }
            return "https://api.openai.com/v1"
        case .routerTurbo, .routerFull:
            guard key.hasPrefix("sk-or-") else { throw SpeechError.invalidKey }
            return "https://openrouter.ai/api/v1"
        case .geminiLite, .geminiFlash:
            guard !["gsk_", "sk-", "sk_"].contains(where: key.hasPrefix) else { throw SpeechError.invalidKey }
            return "https://generativelanguage.googleapis.com/v1beta"
        default:
            guard (32...512).contains(key.utf8.count),
                  !["gsk_", "sk-", "sk_", "AIza", "AQ."].contains(where: key.hasPrefix)
            else { throw SpeechError.invalidKey }
            let origin = workerURL.trimmingCharacters(in: .whitespacesAndNewlines)
            // Restrict input to one HTTPS origin. No user info, paths, ports or encoded delimiters.
            guard let url = URL(string: origin), url.scheme?.lowercased() == "https",
                  let host = url.host?.lowercased(), host.utf8.count <= 253,
                  host.range(of: #"^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$"#,
                             options: .regularExpression) != nil,
                  ["https://\(host)", "https://\(host)/"].contains(origin.lowercased())
            else { throw SpeechError.invalidWorker }
            return "https://\(host)"
        }
    }
}

/// The two direct API fields form one Keychain item. A Worker token cannot be used here.
public struct CloudflareCredential: Sendable {
    public let accountID: String
    let token: String

    public init(_ stored: String) throws {
        let pair = stored.components(separatedBy: "\n")
        guard pair.count == 2, pair[0].utf8.count == 32,
              pair[0].utf8.allSatisfy({ (48...57).contains($0) || (97...102).contains($0) || (65...70).contains($0) }),
              pair[1].range(of: #"^[a-zA-Z0-9_.~-]{20,512}\z"#, options: .regularExpression) != nil,
              !["gsk_", "sk-", "sk_", "AIza", "AQ."].contains(where: pair[1].hasPrefix)
        else { throw SpeechError.invalidKey }
        accountID = pair[0].lowercased()
        token = pair[1]
    }

    /// A blank token can only reuse the original account, even while editing a saved connection.
    public static func entry(account: String, token: String, saved: String?) throws -> String {
        let id = account.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if token.isEmpty {
            guard let saved, try Self(saved).accountID == id else { throw SpeechError.invalidKey }
            return ""
        }
        let value = id + "\n" + token
        _ = try Self(value)
        return value
    }
}

/// Responses, provider messages, transcripts and credentials never become error descriptions.
public enum SpeechError: Error, LocalizedError, Equatable, Sendable {
    case invalidKey, invalidWorker, invalidModel, invalidInput, tooLarge, noSpeech
    case workerUpgrade, invalidResponse, unsafeEdit, timeout, network, http(Int)

    public var errorDescription: String? {
        switch self {
        case .invalidKey: return "Check the credential for this provider."
        case .invalidWorker: return "Check the HTTPS address of your Sesle Worker."
        case .workerUpgrade: return "Update your Sesle Worker to version 2, then verify the connection again."
        case .invalidModel: return "Check the selected model and your account’s access."
        case .invalidInput: return "Check the recording or text and try again."
        case .tooLarge, .http(413): return "Use a shorter recording or less text."
        case .noSpeech: return "No speech detected. Try speaking closer to the microphone."
        case .invalidResponse: return "The provider returned an incomplete or unreadable result."
        case .unsafeEdit: return "The edit may have changed the meaning. Review the original transcript."
        case .timeout: return "The request timed out. Check your connection."
        case .network: return "Unable to reach the provider. Check your internet connection."
        case .http(300...399): return "The provider redirected the request. Check the connection settings."
        case .http(401): return "The provider rejected the credential. Verify your key or token."
        case .http(402): return "Check the available credit on your provider account."
        case .http(403), .http(404): return "Check the model, endpoint and your account’s access."
        case .http(429): return "Provider limit reached. Check your quota or try again later."
        case .http(500...599): return "The service is unavailable. Check the provider or Worker setup."
        case .http(let status): return "The provider rejected the request (HTTP \(status))."
        }
    }
}
