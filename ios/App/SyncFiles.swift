import Foundation
import SesleCore

/// Synchronous operations. The caller serializes local mutations and keeps this work off the main actor.
enum SyncFiles {
    static func create(local: LibrarySnapshot, password: String) throws -> (data: Data, base: LibrarySnapshot) {
        let base = try LibrarySnapshot.merge(base: .init(), local: local, remote: .init())
        return (try LibraryCipher.encode(base, password: password), base)
    }

    static func verifyExport(url: URL, data: Data) throws {
        try coordinate(url: url, writing: false) { target in
            guard try read(target) == data else { throw LibraryError.changedFile }
        }
    }

    static func sync(url: URL, password: String, local: LibrarySnapshot, base: LibrarySnapshot = .init(),
                     pending: String? = nil, prepare: (String) throws -> Void = { _ in }) throws -> LibrarySnapshot {
        try coordinate(url: url, writing: true) { target in
            try LibraryExchange.perform(
                local: local, base: base, pending: pending,
                read: { try read(target) },
                write: { try $0.write(to: target, options: .atomic) },
                decode: { try LibraryCipher.decode($0, password: password) },
                encode: { try LibraryCipher.encode($0, password: password) },
                prepare: prepare
            )
        }
    }

    static func readCopy(_ url: URL) throws -> Data {
        try coordinate(url: url, writing: false) { try read($0) }
    }

    static func readPhrases(_ url: URL) throws -> Data {
        try coordinate(url: url, writing: false) { try read($0, limit: 4_000_000) }
    }

    private static func read(_ url: URL, limit: Int = LibraryExchange.maxBytes) throws -> Data {
        let handle = try FileHandle(forReadingFrom: url)
        defer { try? handle.close() }
        var data = Data()
        while let chunk = try handle.read(upToCount: 65_536), !chunk.isEmpty {
            guard data.count + chunk.count <= limit else { throw LibraryError.limitExceeded }
            data.append(chunk)
        }
        return data
    }

    private static func coordinate<T>(url: URL, writing: Bool, body: (URL) throws -> T) throws -> T {
        guard url.isFileURL else { throw LibraryError.access }
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        // The sandbox may already grant access for a file in the app's own container.
        let coordinator = NSFileCoordinator(filePresenter: nil)
        var coordinationError: NSError?
        var result: Result<T, Error>?
        if writing {
            coordinator.coordinate(writingItemAt: url, options: [], error: &coordinationError) { target in
                result = Result { try body(target) }
            }
        } else {
            coordinator.coordinate(readingItemAt: url, options: [], error: &coordinationError) { target in
                result = Result { try body(target) }
            }
        }
        guard coordinationError == nil, let result else { throw LibraryError.access }
        return try result.get()
    }
}

extension SyncFiles {
    static func bookmark(_ url: URL) throws -> Data {
        guard url.isFileURL else { throw LibraryError.access }
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        return try url.bookmarkData(options: .minimalBookmark, includingResourceValuesForKeys: nil, relativeTo: nil)
    }

    static func resolve(_ data: Data) throws -> URL {
        var stale = false
        // iOS reestablishes the picker grant when the bookmark resolves. Always refresh it after sync.
        return try URL(resolvingBookmarkData: data, options: [], relativeTo: nil, bookmarkDataIsStale: &stale)
    }
}
