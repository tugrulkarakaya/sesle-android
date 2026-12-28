import XCTest
@testable import SesleCore

final class UpdateTests: XCTestCase {
    private func fixture(_ file: String) throws -> Data {
        var url = URL(fileURLWithPath: #filePath)
        for _ in 0..<4 { url.deleteLastPathComponent() }
        return try Data(contentsOf: url.appendingPathComponent("catalog/v1/" + file))
    }

    func testStableVersionsArePlatformSpecificAndNumeric() throws {
        let releases = """
        [{"tag_name":"android-v9.0.0","draft":false,"prerelease":false},
         {"tag_name":"v7.0.0","draft":false,"prerelease":false},
         {"tag_name":"ios-v9.0.1","draft":true,"prerelease":false},
         {"tag_name":"ios-v8.1.0","draft":false,"prerelease":true},
         {"tag_name":"ios-v7.1.0/unsafe","draft":false,"prerelease":false},
         {"tag_name":"ios-v0.7.10","draft":false,"prerelease":false},
         {"tag_name":"ios-v0.7.9","draft":false,"prerelease":false}]
        """
        var state = UpdateState()
        try state.readReleases(Data(releases.utf8))
        XCTAssertEqual(state.available(over: "0.7.9"), "0.7.10")
        XCTAssertNil(state.available(over: "0.7.10"))
        XCTAssertNil(state.available(over: "0.8.0"))
        XCTAssertThrowsError(try state.readReleases(Data("{}".utf8)))
        XCTAssertEqual(state.release, "0.7.10")
    }

    func testUpdateRoutingIsStorefrontAwareAndExternalStoresHaveNoPublicFeed() throws {
        XCTAssertEqual(UpdateSource.countryCode("GBR"), "GB")
        XCTAssertEqual(UpdateSource.countryCode("TUR"), "TR")
        XCTAssertEqual(UpdateSource.countryCode("US"), "US")
        let url = try XCTUnwrap(UpdateSource.appStore.lookup(bundle: "org.example.sesle", country: "GBR"))
        XCTAssertEqual(url.host, "itunes.apple.com")
        XCTAssertTrue(url.absoluteString.contains("country=GB"))
        XCTAssertTrue(url.absoluteString.contains("bundleId=org.example.sesle"))
        XCTAssertEqual(UpdateSource.github.lookup(bundle: "", country: "")?.host, "api.github.com")
        for source in [UpdateSource.marketplace, .testFlight] {
            XCTAssertFalse(source.automaticallyChecked)
            XCTAssertNil(source.lookup(bundle: "org.example.sesle", country: "GBR"))
        }
    }

    func testSourceChangeClearsOnlyVersionAndIsolatesStoreResults() throws {
        var state = UpdateState()
        state.select(.github)
        try state.readReleases(Data(#"[{"tag_name":"ios-v2.1.0","draft":false,"prerelease":false}]"#.utf8))
        XCTAssertEqual(state.destination(over: "1.0.0")?.host, "github.com")
        state.app.success(Date(), tag: "release")
        state.models.success(Date(), tag: "signed")
        state.select(.appStore, country: "GB")
        XCTAssertNil(state.destination(over: "1.0.0"))
        XCTAssertNil(state.app.etag)
        XCTAssertEqual(state.models.etag, "signed")
        let bytes = Data(#"{"results":[{"bundleId":"org.example.sesle","version":"1.10","trackId":54321,"trackViewUrl":"https://example.org"}]}"#.utf8)
        XCTAssertThrowsError(try state.readStore(bytes, bundle: "another.bundle"))
        XCTAssertThrowsError(try state.readStore(Data(#"{"results":[]}"#.utf8), bundle: "org.example.sesle"))
        try state.readStore(bytes, bundle: "org.example.sesle")
        XCTAssertEqual(state.destination(over: "1.9.9")?.absoluteString, "https://apps.apple.com/app/id54321")
        XCTAssertNil(state.destination(over: "1.10.0"))
        state.select(.appStore, country: "TR")
        XCTAssertNil(state.release)
        state.select(.testFlight)
        XCTAssertNil(state.destination(over: "0.1.0"))
        XCTAssertEqual(state.models.etag, "signed")
    }

    func testDailyDueDatesAndIndependentRetrySurviveRestart() throws {
        let now = Date()
        var state = UpdateState()
        XCTAssertTrue(state.app.due(at: now))
        state.app.success(now, tag: "version")
        state.models.success(now, tag: "catalog")
        state.models.failed(now)
        let saved = try JSONDecoder().decode(UpdateState.self, from: JSONEncoder().encode(state))
        XCTAssertFalse(saved.app.due(at: now.addingTimeInterval(86399)))
        XCTAssertTrue(saved.app.due(at: now.addingTimeInterval(86400)))
        XCTAssertTrue(saved.app.due(at: now.addingTimeInterval(-1)))
        XCTAssertFalse(saved.models.due(at: now.addingTimeInterval(3599)))
        XCTAssertTrue(saved.models.due(at: now.addingTimeInterval(3600)))
        XCTAssertEqual(saved.models.etag, "catalog")
        XCTAssertEqual(saved.app.etag, "version")
    }

    func testBuildBoundariesUnknownCapabilityDuplicateAndRollback() throws {
        let raw = try fixture("models.json")
        var object = try XCTUnwrap(JSONSerialization.jsonObject(with: raw) as? [String: Any])
        object["builds"] = ["ios": ["min": 8, "max": 10]]
        var writers: [[String: Any]] = [
            ["id": "sample/compatible", "capability": "chat-v1", "usdPerMillion": [1, 2]],
            ["id": "sample/no-price", "capability": "chat-v1"],
            ["id": "sample/future", "capability": "chat-v2"],
            ["id": "sample/other", "capability": "chat-v1", "builds": ["android": ["min": 1]]]
        ]
        func parse(_ revision: Int, _ build: Int) throws -> ModelCatalog {
            object["openRouterWriters"] = writers
            object["revision"] = revision
            return try ModelCatalog(payload: JSONSerialization.data(withJSONObject: object), build: build)
        }
        let old = try parse(2, 8)
        let next = try parse(3, 10)
        XCTAssertThrowsError(try parse(1, 7))
        XCTAssertThrowsError(try parse(1, 11))
        XCTAssertEqual(next.writers, ["sample/compatible", "sample/no-price"])
        XCTAssertEqual(next.tokenRates["sample/compatible"], [1, 2])
        XCTAssertNil(next.tokenRates["sample/no-price"])
        var state = UpdateState()
        try state.accept(next, data: raw)
        XCTAssertThrowsError(try state.accept(old, data: raw))
        XCTAssertThrowsError(try state.accept(next, data: Data()))
        XCTAssertEqual(state.revision, 3)
        writers.append(writers[0])
        XCTAssertThrowsError(try parse(4, 8))
    }

    func testSharedSnapshotMatchesSource() throws {
        let raw = try fixture("models.json")
        let file = try fixture("manifest.json")
        let fields = try JSONDecoder().decode([String: Data].self, from: file)
        XCTAssertEqual(fields["payload"], raw)
        let catalog = try ModelCatalog(payload: raw, build: 8)
        XCTAssertFalse(catalog.writers.isEmpty)
        #if canImport(CryptoKit)
        let verified = try ModelCatalog.verified(file, build: 8)
        XCTAssertEqual(verified.writers, catalog.writers)
        var tampered = fields
        tampered["payload"] = raw + Data(" ".utf8)
        XCTAssertThrowsError(try ModelCatalog.verified(JSONEncoder().encode(tampered), build: 8))
        #endif
    }
}
