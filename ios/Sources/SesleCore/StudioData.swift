import Foundation

public enum Mode: String, CaseIterable, Codable {
    case dictate, compose, meeting
    public var seconds: Int { self == .meeting ? 3600 : 300 }
}

public enum Audience: String, CaseIterable, Codable, Sendable {
    case personal, work, email, other
    public var options: [String] {
        ["formal","casual", self == .personal ? "very casual" : "excited"]
    }
}

public struct Preferences: Codable, Equatable, Sendable {
    public var model: SpeechModel = .turbo
    public var workerURL = ""
    // Optional so vaults written before these settings existed still decode in full.
    public var routingPriority: RoutingPriority?
    public var routerEditor: RouterEditor?
    public var customRouterEditor: String?
    private var verifiedWorker: String?
    var writingOverrides: [String: WritingRoute]?
    var workerModels: [String: [String]]?
    public var models: [String: String] = [:]
    public var editors: [String: String] = [:]
    public var language = ""
    public var smart = true
    public var history = true
    public var statistics = true
    public var interface = "en"
    public var keyboard = false
    public var quiet = false
    public var audience: Audience = .other
    public var tones = ["personal":"casual","work":"formal","email":"formal","other":"formal"]
    public var style: String { tones[audience.rawValue] ?? "formal" }
    public var transcriptionID: String {
        if model.isRouter || model.isWorker || model == .cloudflare { return "" }
        let override = models[model.rawValue] ?? ""
        if model == .openAIFull && override.trimmingCharacters(in: .whitespacesAndNewlines) == "gpt-4o-mini-transcribe" {
            return ""
        }
        return override
    }
    public var editorID: String {
        if model.isWorker || model == .cloudflare { return model.editorID }
        guard model.isRouter else { return editors[model.rawValue] ?? "" }
        let choice = routerEditor ?? .standard
        return choice == .custom ? (customRouterEditor ?? "") : choice.rawValue
    }

    public var account: String {
        model.isWorker ? "worker." + workerURL.lowercased() : "provider." + model.provider
    }

    // Keep the original Keychain account, but never infer compatibility from a saved token.
    private var workerStamp: String { "2/" + account + "/" + model.rawValue }
    public var requiresWorkerVerification: Bool { model.isWorker && verifiedWorker != workerStamp }

    public mutating func resetWorkerVerification() {
        verifiedWorker = nil
        workerModels = nil
    }

    private func candidate(key: String, send: SpeechTransport? = nil) throws -> SpeechClient {
        if model.isRouter && routerEditor == .custom &&
            editorID.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { throw SpeechError.invalidModel }
        return try SpeechClient(model: model, key: key, workerURL: workerURL, transcriptionModel: transcriptionID,
                                editorModel: editorID, routing: routingPriority ?? .automatic,
                                send: send ?? { try await SpeechHTTP.send($0) })
    }

    public func connection(key: String) throws -> SpeechClient {
        guard !requiresWorkerVerification else { throw SpeechError.workerUpgrade }
        return try candidate(key: key)
    }

    public mutating func verifyConnection(key: String) async throws {
        try await verifyConnection(key: key, send: { try await SpeechHTTP.send($0) })
    }

    mutating func verifyConnection(key: String, send: @escaping SpeechTransport) async throws {
        let available = try await candidate(key: key, send: send).capabilities(writing: false)
        if model.provider == "Groq", !available.contains(defaultWriter.modelID) { throw SpeechError.invalidModel }
        try Task.checkCancellation()
        if model.isWorker { rememberWorker(account, models: available) }
        verifiedWorker = model.isWorker ? workerStamp : nil
    }

    public init() {}
}

public struct SavedText: Identifiable, Codable, Equatable {
    public var id = UUID()
    public var text: String
    public var date: Date
    public init(_ text: String, date: Date = Date()) { self.text = text; self.date = date }
}

public struct Meeting: Identifiable, Codable, Equatable {
    public var id = UUID()
    public var date = Date()
    public var title: String
    public var transcript: String
    public var summary: String
    public init(title: String, transcript: String, summary: String) {
        self.title = title
        self.transcript = transcript
        self.summary = summary
    }
}

public struct LinkedFile: Codable {
    public var bookmark: Data
    public var base: LibrarySnapshot
    public var pending: String?
    public var date: Date
    public init(bookmark: Data, base: LibrarySnapshot, date: Date = Date()) {
        self.bookmark = bookmark
        self.base = base
        self.date = date
    }
}

public struct StudioData: Codable {
    public var preferences = Preferences()
    public var history: [SavedText] = []
    public var library = LibrarySnapshot()
    public var meetings: [Meeting] = []
    public var link: LinkedFile?
    public var weekly: WeeklyStats?
    public var words = 0
    public var seconds = 0
    public init() {}
    public mutating func prune(now: Date = Date()) {
        if !preferences.history { history = []; return }
        history = Array(history.filter { $0.date > now.addingTimeInterval(-7 * 86400) }.prefix(30))
    }
    public mutating func count(_ text: String, seconds: Int, privateNote: Bool, now: Date = Date()) {
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        if preferences.statistics {
            let added = text.split(whereSeparator: { $0.isWhitespace }).count
            var totals = weekly ?? WeeklyStats()
            totals.record(words: added, seconds: max(1, seconds), at: now)
            weekly = totals
            words += added
            self.seconds += max(1, seconds)
        }
        if !privateNote && preferences.history && text.utf16.count <= 8192 {
            history.insert(SavedText(text, date: now), at: 0)
        }
        prune(now: now)
    }
}

/// A preview is separate from the saved library. Keep only one local revision to undo.
public struct Draft: Equatable {
    public let mode: Mode
    public var results: [String]
    public var original: String?
    public var previous: [String]?
    public var warning: Bool
    public init(mode: Mode, results: [String], original: String? = nil, previous: [String]? = nil, warning: Bool = false) {
        self.mode = mode
        self.results = results
        self.original = original
        self.previous = previous
        self.warning = warning
    }
    public mutating func undo() {
        guard let previous else { return }
        results = previous
        self.previous = nil
    }
}

/// UITextView selections use UTF-16. A stale selection must never overwrite a newer edit.
public struct Insertion {
    public let source: String
    public let range: NSRange
    public init(source: String, selection: NSRange) {
        self.source = source
        self.range = selection
    }
    public func applying(_ value: String, to current: String, selection: NSRange) -> (String, NSRange)? {
        guard source.utf16.elementsEqual(current.utf16), range == selection, !value.isEmpty,
              range.location >= 0, range.location <= source.utf16.count,
              range.length >= 0, range.length <= source.utf16.count - range.location else { return nil }
        // Some Foundation versions round an offset inside a surrogate pair to a nearby index.
        // A note edit must preserve complete user-perceived characters at both boundaries.
        func boundary(_ offset: Int) -> String.Index? {
            if offset == source.utf16.count { return source.endIndex }
            let index = String.Index(utf16Offset: offset, in: source)
            guard index.utf16Offset(in: source) == offset, source.indices.contains(index) else { return nil }
            return index
        }
        guard let start = boundary(range.location), let end = boundary(range.location + range.length) else { return nil }
        let edited = source.replacingCharacters(in: start..<end, with: value)
        guard edited.utf16.count <= 8192 else { return nil }
        return (edited, NSRange(location: range.location + value.utf16.count, length: 0))
    }
}

/// A second Shortcuts invocation may return only the successful dictation it started.
public struct ShortcutRecording: Equatable {
    public let id: UUID
    public init(id: UUID) { self.id = id }

    public func output(_ draft: Draft?, completed: UUID?, unlocked: Bool) -> String? {
        guard unlocked, completed == id, let draft, draft.mode == .dictate, !draft.warning,
              draft.results.count == 1, let text = draft.results.first,
              !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
        return text
    }
}
