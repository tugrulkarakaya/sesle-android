import XCTest
@testable import SesleCore

final class KeyboardTypingTests: XCTestCase {
    func testTurkishQLayoutKeepsDottedAndDotlessISeparate() {
        var state = KeyboardTyping(language: .turkish)
        XCTAssertEqual(state.rows.map { $0.count }, [12, 11, 9])
        XCTAssertEqual(state.rows[0][7], "\u{0131}")
        XCTAssertEqual(state.rows[1].last, "i")
        state.tapShift(at: 4)
        XCTAssertEqual(state.rows[0][7], "I")
        XCTAssertEqual(state.rows[1].last, "\u{0130}")
        state.typed("\u{0130}")
        XCTAssertEqual(state.shift, .off)
        state.switchLanguage()
        XCTAssertEqual(state.rows.map { $0.joined() }, ["qwertyuiop", "asdfghjkl", "zxcvbnm"])
    }

    func testCapsLockAndResetOnFieldChange() {
        var state = KeyboardTyping(language: .english)
        state.begin(capitalize: true, numeric: false)
        XCTAssertEqual(state.shift, .once)
        state.tapShift(at: 10)
        state.tapShift(at: 10.2)
        state.typed("A")
        XCTAssertEqual(state.shift, .locked)
        state.tapShift(at: 11)
        XCTAssertEqual(state.shift, .off)
        state.typed("!")
        state.typed(" ")
        XCTAssertEqual(state.shift, .once)
        state.begin(capitalize: false, numeric: false)
        state.typed(".")
        state.typed(" ")
        XCTAssertEqual(state.shift, .off)
    }

    func testPunctuationReturnsToLettersExceptInNumericFields() {
        var state = KeyboardTyping(language: .english)
        state.begin(capitalize: true, numeric: false)
        state.typed("A")
        state.togglePage()
        XCTAssertEqual(state.rows[0].joined(), "1234567890")
        let numberWidths = state.rows.map { $0.count }
        state.tapShift(at: 3)
        XCTAssertEqual(state.page, .symbols)
        XCTAssertEqual(state.rows.map { $0.count }, numberWidths)
        state.typed("?")
        state.invalidateCursor()
        state.typed(" ")
        XCTAssertEqual(state.shift, .off)
        XCTAssertEqual(state.page, .letters)
        state.begin(capitalize: false, numeric: true)
        state.typed(" ")
        XCTAssertEqual(state.page, .numbers)
    }

    func testSpaceGlideIgnoresNoiseAndLimitsLargeJumps() {
        XCTAssertEqual(KeyboardTyping.cursorOffset(distance: 8.9), 0)
        XCTAssertEqual(KeyboardTyping.cursorOffset(distance: -18), -2)
        XCTAssertEqual(KeyboardTyping.cursorOffset(distance: 90), 10)
        XCTAssertEqual(KeyboardTyping.cursorOffset(distance: 1_000), 16)
        XCTAssertEqual(KeyboardTyping.cursorOffset(distance: .nan), 0)
    }
}
