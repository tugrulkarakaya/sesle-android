#if canImport(CryptoKit) && canImport(CommonCrypto) && canImport(Security)
import Foundation
import CommonCrypto
import CryptoKit
import Security

/// The encrypted envelope stays at version 1 for both JSON payload versions.
public enum LibraryCipher {
    private static let prefix = Data("SESLESYN\u{1}".utf8)
    private static let headerSize = 37
    private static let overhead = headerSize + 16

    public static func encode(_ snapshot: LibrarySnapshot, password: String) throws -> Data {
        var data = try JSONEncoder().encode(snapshot)
        defer { data.resetBytes(in: data.startIndex..<data.endIndex) }
        return try encrypt(data, password: password)
    }

    public static func decode(_ bytes: Data, password: String) throws -> LibrarySnapshot {
        var data = try decrypt(bytes, password: password)
        defer { data.resetBytes(in: data.startIndex..<data.endIndex) }
        do { return try JSONDecoder().decode(LibrarySnapshot.self, from: data) }
        catch let error as LibraryError { throw error }
        catch { throw LibraryError.invalidData }
    }

    static func encrypt(_ data: Data, password: String) throws -> Data {
        guard !data.isEmpty, data.count <= LibraryExchange.maxBytes - overhead else {
            throw LibraryError.limitExceeded
        }
        var random = [UInt8](repeating: 0, count: 28)
        guard SecRandomCopyBytes(kSecRandomDefault, random.count, &random) == errSecSuccess else {
            throw LibraryError.access
        }
        let header = prefix + Data(random)
        let key = try derive(password, header: header)
        let nonce = try AES.GCM.Nonce(data: header.suffix(12))
        let box = try AES.GCM.seal(data, using: key, nonce: nonce, authenticating: header)
        return header + box.ciphertext + box.tag
    }

    static func decrypt(_ bytes: Data, password: String) throws -> Data {
        guard bytes.count <= LibraryExchange.maxBytes else { throw LibraryError.limitExceeded }
        guard bytes.count > overhead, bytes.starts(with: prefix) else { throw LibraryError.invalidData }
        let header = bytes.prefix(headerSize)
        let key = try derive(password, header: header)
        let nonce = try AES.GCM.Nonce(data: header.suffix(12))
        let box = try AES.GCM.SealedBox(nonce: nonce, ciphertext: bytes.dropFirst(headerSize).dropLast(16),
                                        tag: bytes.suffix(16))
        do { return try AES.GCM.open(box, using: key, authenticating: header) }
        catch { throw LibraryError.password }
    }

    private static func derive(_ password: String, header: Data) throws -> SymmetricKey {
        guard password.trimmingCharacters(in: .whitespacesAndNewlines).utf16.count >= 12 else {
            throw LibraryError.password
        }
        var chars = password.utf8CString
        var raw = [UInt8](repeating: 0, count: 32)
        defer {
            _ = chars.withUnsafeMutableBytes { $0.initializeMemory(as: UInt8.self, repeating: 0) }
            _ = raw.withUnsafeMutableBytes { $0.initializeMemory(as: UInt8.self, repeating: 0) }
        }
        let salt = [UInt8](header.dropFirst(prefix.count).prefix(16))
        let result = chars.withUnsafeBufferPointer { buffer in
            CCKeyDerivationPBKDF(CCPBKDFAlgorithm(kCCPBKDF2), buffer.baseAddress, buffer.count - 1,
                                  salt, salt.count, CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256),
                                  600_000, &raw, 32)
        }
        guard result == kCCSuccess else { throw LibraryError.access }
        return SymmetricKey(data: raw)
    }
}
#endif
