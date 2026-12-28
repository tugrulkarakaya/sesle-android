#if os(iOS)
import Foundation
import CryptoKit
import Security
import SesleCore

/// The app owns recording and publishing. The keyboard can request a transition
/// or consume one explicitly selected result. No provider key or audio goes here.
enum VoiceBridge {
    typealias Command = KeyboardSession.Command
    private static let maximumBytes = 512 * 1024
    private static let context = Data("Sesle.Keyboard.Session.v1".utf8)
    private enum Failure: Error { case unavailable, invalid }

    private static func setting(_ name: String) throws -> String {
        guard let value = Bundle.main.object(forInfoDictionaryKey: name) as? String,
              !value.isEmpty, !value.contains("$(") else { throw Failure.unavailable }
        return value
    }

    private static func path(create: Bool = false) throws -> URL {
        let identifier = try setting("SesleAppGroup")
        let fm = FileManager.default
        guard let root = fm.containerURL(forSecurityApplicationGroupIdentifier: identifier) else {
            throw Failure.unavailable
        }
        var folder = root.appendingPathComponent("KeyboardTransfer", isDirectory: true)
        if create {
            try fm.createDirectory(at: folder, withIntermediateDirectories: true,
                                   attributes: [.protectionKey: FileProtectionType.complete])
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try folder.setResourceValues(values)
        }
        return folder.appendingPathComponent("current.sealed")
    }

    private static func query() throws -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "Sesle.Keyboard.Transport.v1",
            kSecAttrAccount as String: "transfer",
            kSecAttrAccessGroup as String: try setting("SesleKeychainGroup"),
            kSecAttrSynchronizable as String: false
        ]
    }

    private static func key(create: Bool = false) throws -> SymmetricKey {
        var search = try query()
        search[kSecReturnData as String] = true
        var object: CFTypeRef?
        let status = SecItemCopyMatching(search as CFDictionary, &object)
        if status == errSecSuccess, let data = object as? Data, data.count == 32 {
            return SymmetricKey(data: data)
        }
        guard status == errSecItemNotFound && create else { throw Failure.unavailable }
        let generated = SymmetricKey(size: .bits256)
        var item = try query()
        item[kSecValueData as String] = generated.withUnsafeBytes { Data($0) }
        item[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        guard SecItemAdd(item as CFDictionary, nil) == errSecSuccess else { throw Failure.unavailable }
        return generated
    }

    /// Only writers coordinate. Readers see the old or new complete ciphertext.
    private static func update<T>(_ fallback: T, create: Bool = false,
                                  _ body: (URL) throws -> T) -> T {
        guard let url = try? path(create: create) else { return fallback }
        var result = fallback
        var error: NSError?
        NSFileCoordinator(filePresenter: nil).coordinate(writingItemAt: url, options: .forReplacing,
                                                        error: &error) { location in
            do { result = try body(location) } catch { result = fallback }
        }
        return result
    }

    private static func write(_ session: KeyboardSession, to url: URL, create: Bool = false) throws {
        guard session.valid() else { throw Failure.invalid }
        let json = try JSONEncoder().encode(session)
        let box = try AES.GCM.seal(json, using: key(create: create), authenticating: context)
        guard let data = box.combined, data.count <= maximumBytes else { throw Failure.invalid }
        try data.write(to: url, options: [.atomic, .completeFileProtection])
    }

    private static func read(_ url: URL) throws -> KeyboardSession {
        let file = try FileHandle(forReadingFrom: url)
        defer { try? file.close() }
        guard let data = try file.read(upToCount: maximumBytes + 1), data.count <= maximumBytes else {
            throw Failure.invalid
        }
        let box = try AES.GCM.SealedBox(combined: data)
        let json = try AES.GCM.open(box, using: key(), authenticating: context)
        return try JSONDecoder().decode(KeyboardSession.self, from: json)
    }

    static func snapshot() -> KeyboardSession? {
        guard let url = try? path(), let session = try? read(url) else { return nil }
        guard session.valid() else {
            purgeExpired()
            return nil
        }
        return session
    }

    @discardableResult
    static func start(compose: Bool = false, duration: TimeInterval = 300) -> UUID? {
        update(nil, create: true) { url -> UUID? in
            let session = KeyboardSession(compose: compose, duration: duration)
            try write(session, to: url, create: true)
            return session.id
        }
    }

    static func command(for id: UUID?) -> Command? {
        guard let id, let state = snapshot(), state.id == id, state.phase == .recording else { return nil }
        return state.pending
    }

    private static func change(_ id: UUID?, _ body: (inout KeyboardSession) -> Bool) -> Bool {
        guard let id else { return false }
        return update(false) { url in
            var state = try read(url)
            guard state.id == id, body(&state) else { return false }
            try write(state, to: url)
            return true
        }
    }

    @discardableResult
    static func request(_ command: Command, id: UUID) -> Bool {
        change(id) { $0.request(command, id: id) }
    }

    @discardableResult
    static func didCompose(_ id: UUID?) -> Bool {
        change(id) { $0.didCompose() }
    }

    @discardableResult
    static func processing(_ id: UUID?) -> Bool {
        change(id) { $0.process() }
    }

    @discardableResult
    static func publish(_ id: UUID?, results: [KeyboardResult]) -> Bool {
        change(id) { $0.publish(results) }
    }

    /// Revalidate on the actual tap, including when another field or session has opened.
    static func consume(id: UUID, index: Int) -> String? {
        update(nil) { url -> String? in
            guard let text = try read(url).selection(id: id, index: index) else { return nil }
            try FileManager.default.removeItem(at: url)
            return text
        }
    }

    static func clear(_ id: UUID?) {
        guard let id else { return }
        update(()) { url in
            if try read(url).id == id { try FileManager.default.removeItem(at: url) }
        }
    }

    static func purgeExpired() {
        update(()) { url in
            if try !read(url).valid() { try FileManager.default.removeItem(at: url) }
        }
    }

    static func reset() {
        update(()) { url in try? FileManager.default.removeItem(at: url) }
        if let item = try? query() { SecItemDelete(item as CFDictionary) }
    }
}
#endif
