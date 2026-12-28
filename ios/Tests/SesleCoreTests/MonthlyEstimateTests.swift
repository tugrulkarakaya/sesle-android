import XCTest
@testable import SesleCore

final class MonthlyEstimateTests: XCTestCase {
    func testDefaultProfileChangesOnlyRelevantRow() throws {
        var p = Preferences()
        let estimate = MonthlyEstimate(p)
        XCTAssertEqual(try XCTUnwrap(estimate.speech).low, 0.60, accuracy: 0.000001)
        XCTAssertEqual(try XCTUnwrap(estimate.total).high, 0.60 + 1.20 * 0.17 + 0.27 * 0.36, accuracy: 0.000001)
        p.smart = false
        let reduced = MonthlyEstimate(p)
        XCTAssertEqual(reduced.writing[.smart]?.high, 0)
        XCTAssertEqual(reduced.writing[.revise], estimate.writing[.revise])
        p.writingOverrides = [WritingTask.revise.rawValue: WritingRoute(.anthropic, WritingProvider.sonnet)]
        XCTAssertEqual(try XCTUnwrap(MonthlyEstimate(p).writing[.revise]).high, 1.05, accuracy: 0.000001)
    }

    func testPreviewChangesOnlyOneRowWithoutChangingActualRouting() throws {
        let p = Preferences()
        let before = MonthlyEstimate(p)
        let preview = MonthlyEstimate(p, preview: .revise, route: WritingRoute(.anthropic, WritingProvider.sonnet))
        XCTAssertEqual(before.speech, preview.speech)
        XCTAssertEqual(before.writing[.smart], preview.writing[.smart])
        XCTAssertEqual(before.writing[.compose], preview.writing[.compose])
        XCTAssertEqual(try XCTUnwrap(preview.writing[.revise]).high, 1.05, accuracy: 0.000001)
        XCTAssertEqual(p.route(.revise).provider, .groq)
    }

    func testUnknownPriceNeverLooksLikeZero() {
        var p = Preferences()
        p.models[p.model.rawValue] = "unknown-stt"
        XCTAssertNil(MonthlyEstimate(p).speech)
        XCTAssertNil(MonthlyEstimate(p).total)
        p.models.removeAll()
        p.editors[p.model.rawValue] = "unknown-editor"
        XCTAssertNil(MonthlyEstimate(p).total)
        XCTAssertEqual(MonthlyEstimate(p).known.high, 0.60, accuracy: 0.000001)
    }

    func testWorkerSharesOneAllowanceAcrossSpeechAndAllWriting() throws {
        var p = Preferences()
        p.model = .workersAI
        p.writingOverrides = [WritingTask.compose.rawValue: WritingRoute(.worker, WritingProvider.largeWorker)]
        let estimate = MonthlyEstimate(p)
        let speech = 46.63 * 900
        let small = 0.975 * 18182 + 0.21 * 27273
        let large = 0.225 * 31818 + 0.06 * 68182
        XCTAssertEqual(estimate.workerNeuronsPerDay, (speech + small + large) / 30, accuracy: 0.0001)
        XCTAssertEqual(try XCTUnwrap(estimate.total).low, 0)
        XCTAssertEqual(estimate.known.high, (speech + small + large) * 0.011 / 1000, accuracy: 0.000001)
        p.model = .scribe
        XCTAssertEqual(try XCTUnwrap(MonthlyEstimate(p).total).low, 900 * 0.003333, accuracy: 0.000001)
    }

    func testEveryPresetPricedAndRangesIncludeFallbacks() throws {
        var p = Preferences()
        for model in SpeechModel.allCases {
            p.model = model
            XCTAssertNotNil(MonthlyEstimate(p).total)
        }
        for provider in WritingProvider.allCases {
            for id in provider.presets {
                p.writingOverrides = [WritingTask.compose.rawValue: WritingRoute(provider, id)]
                XCTAssertNotNil(MonthlyEstimate(p).total)
            }
        }
        p.model = .routerTurbo
        p.routingPriority = .price
        let speech = try XCTUnwrap(MonthlyEstimate(p).speech)
        XCTAssertEqual(speech.low, 0.17982, accuracy: 0.000001)
        XCTAssertEqual(speech.high, 0.60, accuracy: 0.000001)
        p.model = .geminiFlash
        let rate = try XCTUnwrap(MonthlyEstimate(p).speech)
        XCTAssertEqual(rate.low, 1.908 * 0.75 + 0.18 * 3.75, accuracy: 0.000001)
        XCTAssertEqual(rate.high, rate.low * 2, accuracy: 0.000001)
    }
}
