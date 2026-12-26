import Foundation

/// Each case is a complete route. Never reuse a stored route for a different provider.
public enum SpeechModel: String, CaseIterable, Codable, Sendable {
    case turbo, full, openAIFull, openAIMini, geminiLite, geminiFlash
    case edgeTurbo, edgeFull, workersAI, scribe, live

    public var provider: String {
        switch self {
        case .turbo, .full: return "Groq"
        case .openAIFull, .openAIMini: return "OpenAI"
        case .geminiLite, .geminiFlash: return "Gemini"
        case .edgeTurbo, .edgeFull, .workersAI, .scribe, .live: return "Cloudflare"
        }
    }

    public var title: String {
        switch self {
        case .turbo: return "Groq · Whisper Turbo"
        case .full: return "Groq · Whisper V3"
        case .openAIFull: return "OpenAI · GPT Transcribe"
        case .openAIMini: return "OpenAI · GPT-4o Mini Transcribe"
        case .geminiLite: return "Gemini 3.5 Flash-Lite"
        case .geminiFlash: return "Gemini 3.8 Flash"
        case .edgeTurbo: return "Cloudflare · Groq Whisper Turbo"
        case .edgeFull: return "Cloudflare · Groq Whisper V3"
        case .workersAI: return "Workers AI · Whisper Turbo"
        case .scribe: return "Cloudflare · ElevenLabs Scribe V3"
        case .live: return "Cloudflare · Scribe Live"
        }
    }

    public var transcriptionID: String {
        switch self {
        case .turbo, .edgeTurbo: return "whisper-large-v3-turbo"
        case .full, .edgeFull: return "whisper-large-v3"
        case .openAIFull: return "gpt-transcribe"
        case .openAIMini: return "gpt-4o-mini-transcribe"
        case .geminiLite: return "gemini-3.5-flash-lite"
        case .geminiFlash: return "gemini-3.8-flash"
        case .workersAI: return "@cf/openai/whisper-large-v3-turbo"
        case .scribe: return "elevenlabs/scribe-v3"
        case .live: return "scribe_v3_live"
        }
    }

    public var editorID: String {
        switch self {
        case .openAIFull, .openAIMini: return "gpt-6-luna"
        case .geminiLite, .geminiFlash: return transcriptionID
        default: return "openai/gpt-oss-20b"
        }
    }

    public var isWorker: Bool { provider == "Cloudflare" }

    func endpoint(key: String, workerURL: String) throws -> String {
        guard (12...1024).contains(key.utf8.count),
              key.utf8.allSatisfy({ (33...126).contains($0) }) else { throw SpeechError.invalidKey }
        switch self {
        case .turbo, .full:
            guard key.hasPrefix("gsk_") else { throw SpeechError.invalidKey }
            return "https://api.groq.com/openai/v1"
        case .openAIFull, .openAIMini:
            guard key.hasPrefix("sk-") else { throw SpeechError.invalidKey }
            return "https://api.openai.com/v1"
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

/// Responses, provider messages, transcripts and credentials never become error descriptions.
public enum SpeechError: Error, LocalizedError, Equatable, Sendable {
    case invalidKey, invalidWorker, invalidModel, invalidInput, tooLarge, noSpeech
    case invalidResponse, unsafeEdit, timeout, network, http(Int)

    public var errorDescription: String? {
        switch self {
        case .invalidKey: return "Check the credential for this provider."
        case .invalidWorker: return "Check the HTTPS address of your Sesle Worker."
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
