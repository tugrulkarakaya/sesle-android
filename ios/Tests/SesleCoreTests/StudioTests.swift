import XCTest
@testable import SesleCore

final class StudioTests: XCTestCase {
    func testDefaultsAndScopes() {
        var data = StudioData()
        XCTAssertEqual(data.preferences.interface, "en")
        XCTAssertEqual(data.preferences.language, "")
        XCTAssertTrue(data.preferences.smart && data.preferences.history)
        XCTAssertFalse(data.preferences.keyboard)
        data.count("Unsaved note", seconds: 4, privateNote: true)
        XCTAssertTrue(data.history.isEmpty)
        XCTAssertEqual(data.words, 2)
        data.preferences.statistics = false
        data.count("Quick reply", seconds: 2, privateNote: false)
        XCTAssertEqual(data.words, 2)
        XCTAssertEqual(data.history.first?.text, "Quick reply")
        data.preferences.history = false
        data.prune()
        XCTAssertEqual(data.history.count, 0)
    }
    func testRetentionAndStorage() throws {
        var data = StudioData()
        let now = Date()
        for n in 0..<40 { data.count("Item \(n)", seconds: 2, privateNote: false, now: now) }
        let bytes = try JSONEncoder().encode(data)
        data = try JSONDecoder().decode(StudioData.self, from: bytes)
        XCTAssertEqual(data.history.count, 30)
        XCTAssertEqual(data.history.last?.text, "Item 10")
        data.prune(now: now.addingTimeInterval(7*86400+1))
        XCTAssertTrue(data.history.isEmpty)
        XCTAssertEqual(data.seconds, 80)
    }
    func testCaretAndStaleEdits() {
        let text = "🎤 old note"
        let range = NSRange(location: 3, length: 3)
        let pending = Insertion(source: text, selection: range)
        let result = pending.applying("new", to: text, selection: range)
        XCTAssertEqual(result?.0, "🎤 new note")
        XCTAssertEqual(result?.1.location, 6)
        XCTAssertNil(pending.applying("abc", to: text + "!", selection: range))
        XCTAssertNil(pending.applying("abc", to: text, selection: NSRange(location: 3, length: 0)))
        let half = NSRange(location: 1, length: 1)
        XCTAssertNil(Insertion(source: text, selection: half).applying("abc", to: text, selection: half))
    }
    func testInsertionsRequireWholeCharactersAtBothEnds() {
        let text = "e\u{301}🎤"
        for range in [NSRange(location: 0, length: 1), NSRange(location: 1, length: 0),
                      NSRange(location: 2, length: 1), NSRange(location: NSNotFound, length: 1)] {
            XCTAssertNil(Insertion(source: text, selection: range).applying("a", to: text, selection: range))
        }
        let end = NSRange(location: text.utf16.count, length: 0)
        XCTAssertEqual(Insertion(source: text, selection: end).applying("!", to: text, selection: end)?.0, text + "!")
    }

    func testUndoBothLanguagesTogether() {
        var draft = Draft(mode: .compose, results: ["Short", "Bref"], previous: ["Long form", "Texte long"])
        draft.undo()
        XCTAssertEqual(draft.results, ["Long form", "Texte long"])
        XCTAssertNil(draft.previous)
        XCTAssertEqual(Audience.personal.options.last, "very casual")
        XCTAssertEqual(Audience.email.options.last, "excited")
    }
    func testWav() throws {
        let pcm = Data([1, 2, 3, 4])
        let output = try VoiceWave.encode(pcm)
        XCTAssertEqual(output.count, 48)
        XCTAssertEqual(output.last, 4)
        XCTAssertEqual(output.prefix(4), Data("RIFF".utf8))
        XCTAssertEqual(Array(output[24..<28]), [128,62,0,0])
        XCTAssertEqual(output.suffix(4), pcm)
        XCTAssertThrowsError(try VoiceWave.encode(Data(count: 1)))
        XCTAssertThrowsError(try VoiceWave.encode(Data(count: VoiceWave.maxSamples*2+2)))
    }
    func testLongAudioCutsInsideQuietGap() {
        var pcm = Data(repeating: 50, count: VoiceWave.maxSamples*2)
        let gap = pcm.count-32000
        pcm.replaceSubrange(gap..<gap+1600, with: Data(count: 1600))
        XCTAssertEqual(VoiceWave.split(pcm, more: true), (gap+800)/2)
        XCTAssertEqual(VoiceWave.split(pcm, more: false), VoiceWave.maxSamples)
    }
    func testShortcutOnlyReturnsItsOwnCompletedDictation() {
        let request = ShortcutRecording(id: UUID())
        let draft = Draft(mode: .dictate, results: ["Approved"], original: "Raw")
        XCTAssertEqual(request.output(draft, completed: request.id, unlocked: true), "Approved")
        XCTAssertNil(request.output(draft, completed: nil, unlocked: true))
        XCTAssertNil(request.output(draft, completed: UUID(), unlocked: true))
        XCTAssertNil(request.output(draft, completed: request.id, unlocked: false))
    }

    func testShortcutNeverReturnsUnreviewedFailuresOrCompositions() {
        let request = ShortcutRecording(id: UUID())
        for draft in [
            Draft(mode: .dictate, results: ["Unedited"], warning: true),
            Draft(mode: .compose, results: ["Version one", "Version two"]),
            Draft(mode: .compose, results: ["Only version"]),
            Draft(mode: .meeting, results: ["Notes"]),
            Draft(mode: .dictate, results: []),
            Draft(mode: .dictate, results: ["   "])
        ] {
            XCTAssertNil(request.output(draft, completed: request.id, unlocked: true))
        }
    }
}
