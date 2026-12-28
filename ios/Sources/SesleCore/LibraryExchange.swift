import Foundation

/// Keep reads and writes injectable so interrupted cloud-provider operations can be tested offline.
public enum LibraryExchange {
    public static let maxBytes = 7 * 1024 * 1024

    public static func perform(
        local: LibrarySnapshot, base: LibrarySnapshot, pending: String?,
        read: () throws -> Data, write: (Data) throws -> Void,
        decode: (Data) throws -> LibrarySnapshot, encode: (LibrarySnapshot) throws -> Data,
        prepare: (String) throws -> Void
    ) throws -> LibrarySnapshot {
        let before = try read()
        guard before.count <= maxBytes else { throw LibraryError.limitExceeded }
        let remote = try decode(before)
        let merged = try LibrarySnapshot.merge(base: base, local: local, remote: remote, pending: pending)
        let after = merged.revision == remote.revision ? nil : try encode(merged)
        if let after, after.count > maxBytes { throw LibraryError.limitExceeded }
        if after != nil || !merged.sameData(as: local) { try prepare(local.localFingerprint()) }

        guard try read() == before else { throw LibraryError.changedFile }
        if let after {
            try write(after)
            guard try read() == after else { throw LibraryError.changedFile }
        }
        return merged
    }
}
