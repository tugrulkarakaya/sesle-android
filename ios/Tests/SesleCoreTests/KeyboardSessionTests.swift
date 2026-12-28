import Foundation
import XCTest
@testable import SesleCore

final class KeyboardSessionTests: XCTestCase {
    private let start = Date(timeIntervalSince1970: 1_700_000_000)
    private let first = KeyboardResult(language: "en", text: "First response")
    private let second = KeyboardResult(language: "es", text: "Second response")

    func testCommandsRequireTheCurrentRecordingAndHostAcknowledgement() {
        var state = KeyboardSession(compose: false, now: start)
        let id = state.id
        XCTAssertFalse(state.request(.finish, id: UUID(), now: start))
        XCTAssertTrue(state.request(.compose, id: id, now: start))
        XCTAssertEqual(state.pending, .compose)
        XCTAssertFalse(state.composing)
        XCTAssertFalse(state.request(.finish, id: id, now: start))
        XCTAssertFalse(state.process(now: start))
        XCTAssertTrue(state.didCompose(now: start))
        XCTAssertNil(state.pending)
        XCTAssertTrue(state.composing)
        XCTAssertFalse(state.request(.compose, id: id, now: start))
        XCTAssertTrue(state.request(.finish, id: id, now: start))
        XCTAssertFalse(state.request(.cancel, id: id, now: start))
        XCTAssertTrue(state.process(now: start))
        XCTAssertNil(state.pending)
        XCTAssertFalse(state.request(.finish, id: id, now: start))
        XCTAssertFalse(state.didCompose(now: start))
    }

    func testCancelPreventsPublishingEvenDuringAComposeRequest() {
        var state = KeyboardSession(compose: false, now: start)
        let id = state.id
        XCTAssertTrue(state.request(.compose, id: id, now: start))
        XCTAssertTrue(state.request(.cancel, id: id, now: start))
        _ = state.didCompose(now: start)
        XCTAssertEqual(state.pending, .cancel)
        XCTAssertFalse(state.process(now: start))
        XCTAssertFalse(state.publish([first], now: start))
        XCTAssertNil(state.selection(id: id, index: 0, now: start))
    }

    func testRecordingHasABoundedCommandWindowAndAGracePeriodForAutomaticStop() {
        var state = KeyboardSession(compose: true, duration: 600, now: start)
        let id = state.id
        XCTAssertEqual(state.deadline, start.addingTimeInterval(300))
        XCTAssertFalse(state.valid(at: start.addingTimeInterval(-1)))
        XCTAssertFalse(state.request(.compose, id: id, now: start))
        XCTAssertFalse(state.request(.finish, id: id, now: state.deadline))
        XCTAssertFalse(state.valid(at: start.addingTimeInterval(315)))
        XCTAssertTrue(state.process(now: start.addingTimeInterval(302)))
        XCTAssertFalse(state.publish([first], now: start.addingTimeInterval(482)))
    }

    func testOnlyTheSelectedLanguageCanBeReadWithinTheResultLifetime() throws {
        var state = KeyboardSession(compose: true, now: start)
        let ready = start.addingTimeInterval(14)
        XCTAssertFalse(state.publish([first], now: start))
        XCTAssertTrue(state.process(now: start))
        XCTAssertTrue(state.publish([first, second], now: ready))
        let saved = try JSONEncoder().encode(state)
        let loaded = try JSONDecoder().decode(KeyboardSession.self, from: saved)
        XCTAssertEqual(state, loaded)
        let id = loaded.id
        XCTAssertNil(loaded.selection(id: UUID(), index: 0, now: ready))
        XCTAssertNil(loaded.selection(id: id, index: 2, now: ready))
        XCTAssertNil(loaded.selection(id: id, index: -1, now: ready))
        XCTAssertEqual(loaded.selection(id: id, index: 0, now: ready), first.text)
        XCTAssertEqual(loaded.selection(id: id, index: 1, now: ready.addingTimeInterval(119)), second.text)
        XCTAssertNil(loaded.selection(id: id, index: 1, now: ready.addingTimeInterval(120)))
        XCTAssertFalse(state.request(.finish, id: id, now: ready))
        XCTAssertFalse(state.publish([first], now: ready))
    }

    func testEmptyInvalidAndOversizedResultsAreNotPublished() {
        var state = KeyboardSession(compose: false, now: start)
        XCTAssertTrue(state.process(now: start))
        XCTAssertFalse(state.publish([], now: start))
        XCTAssertFalse(state.publish([first, second, first], now: start))
        XCTAssertFalse(state.publish([KeyboardResult(language: "en", text: "  \n")], now: start))
        XCTAssertFalse(state.publish([KeyboardResult(language: "a\nb", text: "Text")], now: start))
        XCTAssertFalse(state.publish([KeyboardResult(language: "", text: String(repeating: "a", count: 65_537))], now: start))
        XCTAssertTrue(state.publish([KeyboardResult(language: "", text: "Unknown language")], now: start))
    }

    func testChangingFieldOrLosingFullAccessBlocksInsertion() {
        let id = UUID()
        func permitted(_ expected: UUID?, _ current: UUID?, access: Bool = true, secure: Bool = false) -> Bool {
            KeyboardSession.permitsInsertion(previewDocument: expected, currentDocument: current,
                                             fullAccess: access, secure: secure)
        }
        XCTAssertTrue(permitted(id, id))
        XCTAssertFalse(permitted(id, UUID()))
        XCTAssertFalse(permitted(nil, nil))
        XCTAssertFalse(permitted(id, nil))
        XCTAssertFalse(permitted(id, id, access: false))
        XCTAssertFalse(permitted(id, id, secure: true))
    }
}
