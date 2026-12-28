import XCTest
@testable import SesleCore

final class LibraryDictionaryTests: XCTestCase {
    private func snippet(_ trigger: String, _ value: String) -> LibraryPhrase {
        .init(trigger: trigger, value: value, snippet: true)
    }

    func testLiteralExpansionPreservesOriginalSpansAndDoesNotCascade() throws {
        let library = LibrarySnapshot(phrases: [
            .init(trigger: "grok", value: "Groq", snippet: false),
            snippet("my name", "Alex"), snippet("my name and role", "Alex\nAndroid developer"),
            snippet("sign here", "my name · $1 \\grok!"), snippet("don", "Dawn"),
            snippet("a+b", "Positive"), snippet("send grok", "Action")
        ])
        try library.validate()
        XCTAssertEqual(library.expand("My name and role."), "Alex\nAndroid developer")
        XCTAssertEqual(library.expand("Hi my name   and role, MY NAME!"), "Hi Alex\nAndroid developer, Alex!")
        XCTAssertEqual(library.expand("Try sign here."), "Try my name · $1 \\grok!")
        XCTAssertEqual(library.expand("Don’t call don. Add a+b."), "Don’t call Dawn. Add Positive.")
        let protected = "HTTPS://grok.test/grok www.grok.io send grok@example.org grokland hello_grok"
        XCTAssertEqual(library.expand(protected + " grok"), protected + " Groq")
    }

    func testDottedAndDotlessMixedSpeechAndExplicitTurkish() throws {
        let dotted = snippet("pin", "Tag"), dotless = snippet("p\u{131}n", "Code")
        for items in [[dotted, dotless], [dotless, dotted]] {
            let book = LibrarySnapshot(phrases: items)
            try book.validate()
            XCTAssertEqual(book.expand("pin P\u{130}N p\u{131}n PIN"), "Tag Tag Code PIN")
            XCTAssertEqual(book.expand("PIN."), "PIN.")
            XCTAssertEqual(book.expand("PIN.", turkish: true), "Code")
            XCTAssertEqual(book.expand("PI\u{307}N.", turkish: true), "Tag")
            XCTAssertEqual(book.expand("Try PIN and P\u{130}N", turkish: true), "Try Code and Tag")
        }
        let single = LibrarySnapshot(phrases: [dotless])
        XCTAssertEqual(single.expand("Try pin, PIN"), "Try pin, Code")
        let explicitCase = LibrarySnapshot(phrases: [.init(trigger: "pin", value: "PIN", snippet: false), dotless])
        try explicitCase.validate()
        XCTAssertEqual(explicitCase.expand("pin p\u{131}n"), "PIN Code")
    }

    func testCombiningMarksAndOffsets() throws {
        let items = [snippet("sign here", "Alex"), snippet("pin", "Tag")]
        let book = LibrarySnapshot(phrases: items)
        let lead = "😀 I\u{307}tem:\n  "
        let protected = "HTTPS://P\u{130}N.example/pin  www.pin.test \tpin@example.org"
        let output = book.expand(lead + "sI\u{307}gn  \there\t " + protected + "\npi\u{307}n!")
        XCTAssertEqual(Array(output.utf8), Array((lead + "Alex\t " + protected + "\nTag!").utf8))
        XCTAssertEqual(book.expand("pin\u{301} pin_code"), "pin\u{301} pin_code")
        XCTAssertEqual(book.expand("si\u{307}gn\u{2003}here."), "Alex")
        for key in ["SIGN HERE", "sI\u{307}gn here", "S\u{130}GN\u{2003}HERE"] {
            let duplicate = LibrarySnapshot(phrases: items + [snippet(key, "Other")])
            XCTAssertThrowsError(try duplicate.validate()) { XCTAssertEqual($0 as? LibraryError, .phraseConflict) }
            XCTAssertEqual(duplicate.expand("sign here"), "sign here")
        }
    }

    func testLimitsAndInvalidInputNeverTruncateTheTranscript() throws {
        let item = snippet("fill", String(repeating: "a", count: 4000))
        let input = String(repeating: "fill ", count: 10)
        XCTAssertEqual(LibrarySnapshot(phrases: [item]).expand(input), input)
        let words = (0..<200).map { LibraryPhrase(trigger: "word \($0)", value: "Term \($0)", snippet: false) }
        let shortcuts = (0..<200).map { snippet("snippet \($0)", "word \($0)") }
        let full = LibrarySnapshot(phrases: words + shortcuts)
        try full.validate()
        XCTAssertEqual(full.expand("WORD 177 snippet 199"), "Term 177 word 199")
        XCTAssertThrowsError(try LibrarySnapshot(phrases: shortcuts + [item]).validate())
        for bad in [snippet("   ", "a"), snippet("bad\nkey", "a"), snippet("x", "  "),
                    snippet("x", String(repeating: "😀", count: 2001))] {
            XCTAssertThrowsError(try LibrarySnapshot(phrases: [bad]).validate())
        }
    }
    func testAndroidTransferReviewSearchAndRawShortcut() throws {
        let book = LibrarySnapshot(notes: [.init(text: "Private text")], phrases: [
            snippet("pin", "Badge"), snippet("sign here", "Alex")
        ])
        let payload = try book.phraseExport()
        XCTAssertFalse(String(decoding: payload, as: UTF8.self).contains("Private text"))
        let imported = try LibrarySnapshot().previewImport(payload)
        XCTAssertEqual(imported.additions, book.phrases)
        XCTAssertEqual(imported.skipped, 0)
        let alternate = Data(#"{"sesle":1,"phrases":[{"snippet":true,"trigger":"PIN","value":"Other"},{"snippet":false,"trigger":"grok","value":"Groq"}]}"#.utf8)
        let review = try book.previewImport(alternate)
        XCTAssertEqual(review.skipped, 1)
        XCTAssertEqual(review.additions.map(\.value), ["Groq"])
        XCTAssertEqual(book.expand("Edited.", original: "Sign here!"), "Alex")
        XCTAssertEqual(book.search(snippets: true, query: "p\u{130}n").map(\.value), ["Badge"])
        XCTAssertTrue(book.search(snippets: true, query: "p\u{131}n").isEmpty)
        XCTAssertThrowsError(try book.previewImport(Data(#"{"sesle":2,"phrases":[]}"#.utf8)))
    }
}
