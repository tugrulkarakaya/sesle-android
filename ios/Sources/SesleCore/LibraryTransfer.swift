import Foundation

/// Android's explicit, unencrypted transfer format excludes notes and sync metadata.
private struct PhraseDocument: Codable {
    let sesle: Int
    let phrases: [LibraryPhrase]
}

public struct LibraryImport: Sendable {
    public let original: [LibraryPhrase]
    public let additions: [LibraryPhrase]
    public let skipped: Int
}

extension LibrarySnapshot {
    public func expand(_ text: String, original: String?, turkish: Bool = false) -> String {
        LibraryDictionary.expand(phrases, in: text, turkish: turkish, original: original)
    }

    public func search(snippets: Bool, query: String) -> [LibraryPhrase] {
        LibraryDictionary.search(phrases.filter { $0.snippet == snippets }, query: query)
    }

    public func phraseExport() throws -> Data {
        try validate()
        return try JSONEncoder().encode(PhraseDocument(sesle: 1, phrases: phrases))
    }

    public func previewImport(_ data: Data) throws -> LibraryImport {
        guard data.count <= 4_000_000 else { throw LibraryError.limitExceeded }
        let file = try JSONDecoder().decode(PhraseDocument.self, from: data)
        guard file.sesle == 1 else { throw LibraryError.invalidData }
        try Self(phrases: file.phrases).validate()
        let added = LibraryDictionary.additions(local: phrases, incoming: file.phrases)
        return LibraryImport(original: phrases, additions: added, skipped: file.phrases.count - added.count)
    }
}
