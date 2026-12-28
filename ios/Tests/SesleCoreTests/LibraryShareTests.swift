import XCTest
@testable import SesleCore

final class LibraryShareTests: XCTestCase {
    private func fixture(_ name: String) throws -> LibraryShare {
        let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
            .deletingLastPathComponent().deletingLastPathComponent()
        return try LibraryShare.parse(Data(contentsOf: root.appendingPathComponent("fixtures/" + name + ".json")))
    }

    func testAllCombinationsAndAdditiveMerge() throws {
        let sample = try fixture("library-share").library
        XCTAssertThrowsError(try LibraryShare(sample, parts: []))
        for mask in 1...7 {
            let parts = Set(SharePart.allCases.enumerated().compactMap { mask & (1 << $0.offset) == 0 ? nil : $0.element })
            let copy = try LibraryShare(sample, parts: parts)
            let bytes = try JSONEncoder().encode(copy)
            let text = String(decoding: bytes, as: UTF8.self)
            XCTAssertEqual(text.contains("Sample note"), parts.contains(.notes))
            XCTAssertEqual(text.contains("sample brand"), parts.contains(.dictionary))
            XCTAssertEqual(text.contains("my signoff"), parts.contains(.snippets))
            XCTAssertFalse(text.contains("keys"))
            XCTAssertFalse(text.contains("settings"))
            let decoded = try LibraryShare.parse(bytes)
            XCTAssertEqual(try decoded.adding(to: sample), sample)
        }
        var changed = sample
        changed.notes[0].text = "Changed"
        XCTAssertThrowsError(try fixture("library-share").adding(to: changed))
    }

    func testPortablePreferencesKeepLocalPrivacyChoices() throws {
        var local = Preferences()
        local.history = false
        local.keyboard = true
        let copy = try fixture("settings-share")
        let p = try XCTUnwrap(copy.settings).applying(to: local)
        XCTAssertEqual(p.model, .routerTurbo)
        XCTAssertEqual(p.route(.revise).provider, .groq)
        XCTAssertEqual(p.routingPriority, .speed)
        XCTAssertEqual(p.language, "de")
        XCTAssertEqual(p.tones["personal"], "very casual")
        XCTAssertFalse(p.history)
        XCTAssertTrue(p.keyboard)
        let portable = try TransferSettings(p)
        XCTAssertEqual(try portable.applying(to: local), p)
    }

    func testNeverAcceptKeysInShortCopiesOrRedirectThem() throws {
        let token = "gsk_" + String(repeating: "x", count: 20)
        let key = try TransferKey(service: .groq, key: token, host: nil, writingOnly: false)
        XCTAssertThrowsError(try TransferKey(service: .groq, key: token, host: "https://example.org", writingOnly: false))
        let copy = try LibraryShare(.init(), parts: [], credentials: [key])
        XCTAssertThrowsError(try LibraryShare.parse(JSONEncoder().encode(copy)))
        #if canImport(CryptoKit) && canImport(CommonCrypto) && canImport(Security)
        let (data, code) = try copy.seal()
        XCTAssertEqual(code.count, 20)
        XCTAssertTrue(LibraryShare.validCode(code))
        XCTAssertNil(data.range(of: Data(token.utf8)))
        XCTAssertThrowsError(try LibraryShare.open(data, code: "1234"))
        XCTAssertEqual(try LibraryShare.open(data, code: code).credentials.first?.key, token)
        #endif
    }
}
