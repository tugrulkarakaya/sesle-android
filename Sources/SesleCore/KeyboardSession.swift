import Foundation

public struct KeyboardResult: Codable, Equatable, Sendable {
    public let language: String
    public let text: String

    public init(language: String, text: String) {
        self.language = language
        self.text = text
    }

    fileprivate var valid: Bool {
        language.utf8.count <= 35 &&
        language.utf8.allSatisfy { (65...90).contains($0) || (97...122).contains($0) ||
            (48...57).contains($0) || $0 == 45 } &&
        text.utf8.count <= 65_536 && !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
}

/// The keyboard can only request actions against an existing host-created session.
public struct KeyboardSession: Codable, Equatable, Sendable {
    public enum Command: String, Codable, Sendable { case finish, cancel, compose }
    public enum Phase: String, Codable, Sendable { case recording, processing, ready }

    public let id: UUID
    public let started: Date
    public let deadline: Date
    public private(set) var expires: Date
    public private(set) var phase: Phase = .recording
    public private(set) var composing: Bool
    public private(set) var pending: Command?
    public private(set) var results: [KeyboardResult] = []

    public init(compose: Bool, duration: TimeInterval = 300, now: Date = Date()) {
        id = UUID()
        started = now
        deadline = now.addingTimeInterval(min(300, max(1, duration)))
        expires = deadline.addingTimeInterval(15)
        composing = compose
    }

    public func valid(at now: Date = Date()) -> Bool {
        guard started <= now, now < expires, deadline > started,
              deadline.timeIntervalSince(started) <= 301 else { return false }
        switch phase {
        case .recording:
            return results.isEmpty && expires <= deadline.addingTimeInterval(15) &&
                !(composing && pending == .compose)
        case .processing:
            return results.isEmpty && pending == nil && expires.timeIntervalSince(now) <= 180
        case .ready:
            return pending == nil && expires.timeIntervalSince(now) <= 120 &&
                (1...2).contains(results.count) && results.allSatisfy { $0.valid }
        }
    }

    @discardableResult
    public mutating func request(_ action: Command, id: UUID, now: Date = Date()) -> Bool {
        guard id == self.id, valid(at: now), phase == .recording, now < deadline,
              pending == nil || (pending == .compose && action == .cancel),
              action != .compose || !composing else { return false }
        pending = action
        return true
    }

    @discardableResult
    public mutating func didCompose(now: Date = Date()) -> Bool {
        guard valid(at: now), phase == .recording else { return false }
        composing = true
        if pending == .compose { pending = nil }
        return true
    }

    @discardableResult
    public mutating func process(now: Date = Date()) -> Bool {
        guard valid(at: now), phase == .recording, pending != .cancel, pending != .compose else { return false }
        phase = .processing
        pending = nil
        expires = now.addingTimeInterval(180)
        return true
    }

    @discardableResult
    public mutating func publish(_ drafts: [KeyboardResult], now: Date = Date()) -> Bool {
        guard valid(at: now), phase == .processing, (1...2).contains(drafts.count),
              drafts.allSatisfy({ $0.valid }) else { return false }
        phase = .ready
        expires = now.addingTimeInterval(120)
        results = drafts
        return true
    }

    public func selection(id: UUID, index: Int, now: Date = Date()) -> String? {
        guard id == self.id, valid(at: now), phase == .ready, results.indices.contains(index) else { return nil }
        return results[index].text
    }
}

public extension KeyboardSession {
    /// Check again on the tap. A preview can outlive a focus change in the host app.
    static func permitsInsertion(previewDocument: UUID?, currentDocument: UUID?,
                                 fullAccess: Bool, secure: Bool) -> Bool {
        guard fullAccess, !secure, let previewDocument else { return false }
        return previewDocument == currentDocument
    }
}
