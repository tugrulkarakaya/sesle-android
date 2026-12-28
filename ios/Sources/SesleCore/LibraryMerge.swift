import Foundation

public struct LibraryChange: Codable, Equatable, Sendable {
    public let id: String
    public let removed: [String]

    init(id: String = UUID().uuidString.lowercased(), removed: Set<String>) {
        self.id = id
        self.removed = removed.sorted()
    }

    public static func == (lhs: Self, rhs: Self) -> Bool {
        lhs.id == rhs.id && Set(lhs.removed) == Set(rhs.removed)
    }
}

public struct LibraryRevision: Codable, Equatable, Sendable {
    public let generation: Int64
    public let changes: [LibraryChange]

    func validate() throws {
        guard (1...512).contains(changes.count), generation >= Int64(changes.count) else {
            throw LibraryError.invalidData
        }
        var ids = Set<String>()
        var remaining = 4096
        for change in changes {
            remaining -= change.removed.count
            guard remaining >= 0, LibrarySnapshot.isUUID(change.id), ids.insert(change.id).inserted,
                  Set(change.removed).count == change.removed.count else { throw LibraryError.invalidData }
            for marker in change.removed where !LibrarySnapshot.isUUID(marker) {
                guard marker.utf8.count == 64, marker.utf8.allSatisfy({
                    (48...57).contains($0) || (97...102).contains($0)
                }) else { throw LibraryError.invalidData }
            }
        }
    }

    static func next(previous: LibrarySnapshot, result: LibrarySnapshot) throws -> Self {
        let generation = previous.revision?.generation ?? 0
        guard generation < Int64.max else { throw LibraryError.invalidData }
        let change = LibraryChange(removed: result.removals(since: previous))
        var changes = Array((previous.revision?.changes ?? []).suffix(511))
        changes.append(change)
        var count = changes.reduce(0) { $0 + $1.removed.count }
        while count > 4096 { count -= changes.removeFirst().removed.count }
        return Self(generation: generation + 1, changes: changes)
    }
}

extension LibrarySnapshot {
    fileprivate func removals(since prior: Self) -> Set<String> {
        var result = Set(prior.notes.map(\.id)).subtracting(notes.map(\.id))
        for phrase in Set(prior.phrases).subtracting(phrases) {
            let key = "\(phrase.snippet)\0\(phrase.trigger)\0\(phrase.value)"
            result.insert(libraryDigest(Data(key.utf8)))
        }
        return result
    }

    // Device-local only. A pending write must not erase a later local reversion on retry.
    public func localFingerprint() throws -> String {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys, .withoutEscapingSlashes]
        return try libraryDigest(encoder.encode(Self(notes: notes, phrases: phrases)))
    }

    private func verifySuccessor(_ remote: Self) throws {
        guard let prior = revision else {
            guard Set(notes).isSubset(of: Set(remote.notes)),
                  Set(phrases).isSubset(of: Set(remote.phrases)) else { throw LibraryError.staleSnapshot }
            return
        }
        guard let current = remote.revision else { throw LibraryError.staleSnapshot }
        let distance = current.generation - prior.generation
        guard distance >= 0, distance < Int64(current.changes.count) else { throw LibraryError.staleSnapshot }
        let index = current.changes.count - 1 - Int(distance)
        guard current.changes[index] == prior.changes.last else { throw LibraryError.staleSnapshot }
        if distance == 0 {
            guard sameData(as: remote) else { throw LibraryError.staleSnapshot }
            return
        }
        let markers = Set(current.changes.dropFirst(index + 1).flatMap(\.removed))
        guard remote.removals(since: self).isSubset(of: markers) else { throw LibraryError.staleSnapshot }
    }

    public static func merge(base: Self, local: Self, remote: Self, pending: String? = nil) throws -> Self {
        try base.validate()
        try local.validate()
        try remote.validate()
        if let pending, pending != (try local.localFingerprint()),
           !local.sameData(as: remote), !base.sameData(as: remote) {
            throw LibraryError.staleSnapshot
        }
        try base.verifySuccessor(remote)
        let common = Set(base.phrases), left = Set(local.phrases), right = Set(remote.phrases)
        let terms = local.phrases.filter { !common.contains($0) || right.contains($0) } +
            remote.phrases.filter { !left.contains($0) && !common.contains($0) }
        var merged = Self(notes: mergeNotes(base.notes, local.notes, remote.notes), phrases: terms)
        try merged.validate()
        if remote.revision != nil && merged.sameData(as: remote) { return remote }
        merged.revision = try LibraryRevision.next(previous: remote, result: merged)
        return merged
    }

    private static func mergeNotes(_ base: [LibraryNote], _ local: [LibraryNote],
                                   _ remote: [LibraryNote]) -> [LibraryNote] {
        func indexed(_ notes: [LibraryNote]) -> [String: LibraryNote] {
            Dictionary(uniqueKeysWithValues: notes.map { ($0.id, $0) })
        }
        let prior = indexed(base), left = indexed(local), right = indexed(remote)
        var result = [String: LibraryNote]()
        var conflicts = [LibraryNote]()
        for id in Set(left.keys).union(right.keys).sorted() {
            let old = prior[id]
            guard let l = left[id], let r = right[id] else {
                if let survivor = left[id] ?? right[id], !survivor.matches(old) { result[id] = survivor }
                continue
            }
            let text: String
            if l.hasText(r) || r.hasText(old) { text = l.text }
            else if l.hasText(old) { text = r.text }
            else {
                // Compare UTF-16 code units, the same tie-break used by Kotlin String.compareTo.
                let first = l.time > r.time || (l.time == r.time && r.text.utf16.lexicographicallyPrecedes(l.text.utf16))
                result[id] = first ? l : r
                conflicts.append(first ? r : l)
                continue
            }
            let pin = l.pinned == r.pinned ? l.pinned : old?.pinned != true
            result[id] = LibraryNote(id: id, text: text, time: max(l.time, r.time), pinned: pin)
        }
        for var copy in conflicts {
            // All IDs have been validated. Preserve the UUID version and variant when finding a spare slot.
            let suffix = UInt32(copy.id.suffix(8), radix: 16)!
            var slot: UInt32 = 1
            while true {
                let id = String(copy.id.dropLast(8)) + String(format: "%08x", suffix ^ slot)
                guard let existing = result[id] else {
                    copy.id = id
                    result[id] = copy
                    break
                }
                if copy.matches(existing) { break }
                slot += 1
            }
        }
        return result.keys.sorted().compactMap { result[$0] }
    }
}

private extension LibraryNote {
    func hasText(_ other: Self?) -> Bool {
        guard let other else { return false }
        return text.utf8.elementsEqual(other.text.utf8)
    }

    func matches(_ other: Self?) -> Bool { hasText(other) && pinned == other?.pinned }
}
