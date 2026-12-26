import Foundation

public enum LibraryError: LocalizedError, Equatable, Sendable {
    case staleSnapshot, changedFile, phraseConflict, invalidData, limitExceeded, password, access

    public var errorDescription: String? {
        switch self {
        case .staleSnapshot:
            return "The file is older, has conflicting changes or is missing history. Keep both copies and check the latest file before syncing again."
        case .changedFile:
            return "The file changed during sync. Check that the other device has finished uploading."
        case .phraseConflict:
            return "Two entries use the same spelling or shortcut. Rename one before saving."
        case .invalidData:
            return "Check the library format, note text and dictionary entries."
        case .limitExceeded:
            return "The library exceeds a size limit. Keep a separate backup before removing any items."
        case .password:
            return "Check the passphrase and file. Use the original passphrase, including spaces, with at least 12 characters."
        case .access:
            return "Could not access the sync file. Check Files and select the document again."
        }
    }
}

public struct LibraryNote: Codable, Hashable, Identifiable, Sendable {
    public var id: String
    public var text: String
    public var time: Int64
    public var pinned: Bool

    public init(id: String = UUID().uuidString.lowercased(), text: String,
                time: Int64 = Int64(Date().timeIntervalSince1970 * 1000), pinned: Bool = false) {
        self.id = id
        self.text = text
        self.time = time
        self.pinned = pinned
    }

    // Android compares literal strings. Swift's canonical equality would lose normalization-only edits.
    public static func == (lhs: Self, rhs: Self) -> Bool {
        lhs.id == rhs.id && lhs.time == rhs.time && lhs.pinned == rhs.pinned &&
            lhs.text.utf8.elementsEqual(rhs.text.utf8)
    }
}

public struct LibraryPhrase: Codable, Hashable, Sendable {
    public var trigger: String
    public var value: String
    public var snippet: Bool

    public init(trigger: String, value: String, snippet: Bool) {
        self.trigger = trigger
        self.value = value
        self.snippet = snippet
    }

    public static func == (lhs: Self, rhs: Self) -> Bool {
        lhs.snippet == rhs.snippet && lhs.trigger.utf8.elementsEqual(rhs.trigger.utf8) &&
            lhs.value.utf8.elementsEqual(rhs.value.utf8)
    }
}

public struct LibrarySnapshot: Codable, Equatable, Sendable {
    public var notes: [LibraryNote]
    public var phrases: [LibraryPhrase]
    public internal(set) var revision: LibraryRevision?

    public init(notes: [LibraryNote] = [], phrases: [LibraryPhrase] = [], revision: LibraryRevision? = nil) {
        self.notes = notes
        self.phrases = phrases
        self.revision = revision
    }

    private enum CodingKeys: String, CodingKey { case version, notes, phrases, revision }

    public init(from decoder: Decoder) throws {
        let fields = try decoder.container(keyedBy: CodingKeys.self)
        switch try fields.decode(Int.self, forKey: .version) {
        case 1 where !fields.contains(.revision): revision = nil
        case 2: revision = try fields.decode(LibraryRevision.self, forKey: .revision)
        default: throw LibraryError.invalidData
        }
        notes = try fields.decode([LibraryNote].self, forKey: .notes)
        phrases = try fields.decode([LibraryPhrase].self, forKey: .phrases)
        try validate()
    }

    public func encode(to encoder: Encoder) throws {
        try validate()
        var fields = encoder.container(keyedBy: CodingKeys.self)
        try fields.encode(revision == nil ? 1 : 2, forKey: .version)
        try fields.encodeIfPresent(revision, forKey: .revision)
        try fields.encode(notes, forKey: .notes)
        try fields.encode(phrases, forKey: .phrases)
    }

    public func validate() throws {
        guard notes.count <= 100, phrases.count <= 400 else { throw LibraryError.limitExceeded }
        var ids = Set<String>()
        for note in notes {
            guard Self.isUUID(note.id), ids.insert(note.id).inserted, note.time >= 0,
                  !note.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
                throw LibraryError.invalidData
            }
            guard note.text.utf16.count <= 8192 else { throw LibraryError.limitExceeded }
        }
        try LibraryDictionary.validate(phrases)
        try revision?.validate()
    }

    static func isUUID(_ text: String) -> Bool {
        text.utf8.count == 36 && UUID(uuidString: text) != nil
    }

    public func sameData(as other: Self) -> Bool {
        Set(notes) == Set(other.notes) && Set(phrases) == Set(other.phrases)
    }

    public func expand(_ text: String, turkish: Bool = false) -> String {
        LibraryDictionary.expand(phrases, in: text, turkish: turkish)
    }
}
