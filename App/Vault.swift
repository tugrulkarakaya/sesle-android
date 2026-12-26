import Foundation
import CryptoKit
import Security
import SesleCore

/// App-private items use the default access group. The keyboard has a different default group.
enum Vault {
    enum Failure: Error { case locked, missingKey }
    static let folder = URL.applicationSupportDirectory.appending(path: "Sesle", directoryHint: .isDirectory)
    static var file: URL { folder.appending(path: "library.sealed") }
    private static func query(_ account: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: Bundle.main.bundleIdentifier! + ".private",
         kSecAttrAccount as String: account,
         kSecAttrSynchronizable as String: false]
    }
    private static func read(_ name: String) throws -> Data? {
        var request = query(name)
        request[kSecReturnData as String] = true
        var value: CFTypeRef?
        let code = SecItemCopyMatching(request as CFDictionary, &value)
        if code == errSecItemNotFound { return nil }
        guard code == errSecSuccess, let bytes = value as? Data else { throw Failure.locked }
        return bytes
    }
    private static func put(_ data: Data, name: String) throws {
        let attributes: [String: Any] = [
            kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
            kSecValueData as String: data
        ]
        let base = query(name)
        var code = SecItemUpdate(base as CFDictionary, attributes as CFDictionary)
        if code == errSecItemNotFound {
            code = SecItemAdd(base.merging(attributes) { $1 } as CFDictionary, nil)
        }
        guard code == errSecSuccess else { throw Failure.locked }
    }
    static func remove(_ name: String) throws {
        let code = SecItemDelete(query(name) as CFDictionary)
        guard code == errSecSuccess || code == errSecItemNotFound else { throw Failure.locked }
    }
    static func secret(_ name: String) throws -> String {
        guard let data = try read(name), let value = String(data: data, encoding: .utf8) else { throw Failure.missingKey }
        return value
    }
    static func saveSecret(_ value: String, name: String) throws {
        try put(Data(value.utf8), name: name)
    }
    private static func key() throws -> SymmetricKey {
        if let data = try read("local.library") { return SymmetricKey(data: data) }
        guard !FileManager.default.fileExists(atPath: file.path) else { throw Failure.locked }
        let key = SymmetricKey(size: .bits256)
        try put(key.withUnsafeBytes { Data($0) }, name: "local.library")
        return key
    }
    static func load() throws -> StudioData {
        guard FileManager.default.fileExists(atPath: file.path) else { return StudioData() }
        let box = try AES.GCM.SealedBox(combined: Data(contentsOf: file))
        return try JSONDecoder().decode(StudioData.self, from: AES.GCM.open(box, using: key()))
    }
    static func save(_ state: StudioData) throws {
        var dir = folder
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try dir.setResourceValues(values)
        let box = try AES.GCM.seal(JSONEncoder().encode(state), using: key())
        guard let encoded = box.combined else { throw Failure.locked }
        try encoded.write(to: file, options: [.atomic, .completeFileProtection])
    }
}

extension Preferences {
    var account: String { model.isWorker ? "worker." + workerURL.lowercased() : "provider." + model.provider }
    func client(key: String? = nil) throws -> SpeechClient {
        try SpeechClient(model: model, key: key ?? Vault.secret(account), workerURL: workerURL,
                         transcriptionModel: transcriptionID, editorModel: editorID)
    }
}
