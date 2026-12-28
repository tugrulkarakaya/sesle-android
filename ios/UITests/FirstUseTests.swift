import XCTest

/// Run on a fresh simulator with Tools/ui-test.sh. No provider, audio, or keyboard permission is used.
final class FirstUseTests: XCTestCase {
    private let app = XCUIApplication()

    override func setUpWithError() throws {
        continueAfterFailure = false
        app.launchArguments = ["-AppleLanguages", "(en)", "-AppleLocale", "en_US"]
        app.launch()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let alert = springboard.alerts.firstMatch
        if alert.waitForExistence(timeout: 3), alert.staticTexts.containing(
            NSPredicate(format: "label CONTAINS[c] %@", "Notifications")).count > 0 {
            alert.buttons.element(boundBy: 0).tap()
        }
    }

    private func tap(_ name: String) {
        let item = app.buttons[name].firstMatch
        XCTAssertTrue(item.waitForExistence(timeout: 8), "Missing button \(name)")
        item.tap()
    }

    private func capture(_ name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    func testOpenConnectionAndReturnToVoice() {
        XCTAssertTrue(app.buttons["Connect a provider"].waitForExistence(timeout: 8))
        XCTAssertTrue(app.descendants(matching: .any)["setup.keyHint"].exists)
        XCTAssertFalse(app.buttons["Turn off all"].exists)
        capture("First use")
        tap("Connect a provider")
        XCTAssertTrue(app.secureTextFields.firstMatch.waitForExistence(timeout: 5))
        if !app.buttons["Remind me tomorrow"].exists { app.swipeUp() }
        XCTAssertTrue(app.buttons["Remind me tomorrow"].exists)
        XCTAssertFalse(app.buttons["Verify and save"].isEnabled)
        tap("Done")
        XCTAssertTrue(app.buttons["Connect a provider"].waitForExistence(timeout: 5))
    }

    func testOpenRouterSettingsCanBeReviewedWithoutCredentials() {
        tap("Connect a provider")
        tap("provider.advanced")
        func choose(_ picker: String, _ option: String) {
            let button = app.descendants(matching: .any)[picker].firstMatch
            XCTAssertTrue(button.waitForExistence(timeout: 5))
            button.tap()
            let item = app.descendants(matching: .any).matching(
                NSPredicate(format: "label == %@", option)
            ).firstMatch
            XCTAssertTrue(item.waitForExistence(timeout: 5))
            item.tap()
        }
        choose("provider.model", "OpenRouter · Whisper Turbo")
        choose("provider.routing", "Price priority")
        choose("provider.editor", "Custom model")
        XCTAssertTrue(app.textFields["provider.custom-editor"].waitForExistence(timeout: 5))
        let verify = app.buttons["Verify and save"]
        if !verify.exists { app.swipeUp() }
        XCTAssertTrue(verify.waitForExistence(timeout: 5))
        XCTAssertFalse(verify.isEnabled)
        capture("OpenRouter speech and writing options")
        tap("Done")
        XCTAssertTrue(app.buttons["Connect a provider"].waitForExistence(timeout: 5))
    }

    func testSeparateWriterAndEstimateBeforeConnecting() {
        tap("Connect a provider")
        XCTAssertTrue(app.buttons["provider.advanced"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.descendants(matching: .any)["provider.model"].exists)
        tap("provider.estimate")
        XCTAssertTrue(app.staticTexts["estimate.total"].waitForExistence(timeout: 5))
        capture("Cost breakdown")
        app.navigationBars.buttons.element(boundBy: 0).tap()
        tap("provider.advanced")
        app.swipeUp()
        tap("writer.compose")
        XCTAssertTrue(app.descendants(matching: .any)["writer.provider"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["Verify and save"].isEnabled)
        capture("Independent writing model")
    }

    func testNoteWithoutCredentialsSurvivesRelaunch() {
        tap("Write a note without a key")
        let editor = app.textViews["note.editor"]
        XCTAssertTrue(editor.waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["Save"].isEnabled)
        XCTAssertTrue(app.buttons["Dictate"].exists)
        XCTAssertTrue(app.buttons["Compose"].exists)
        editor.tap()
        let example = "Project Aurora 42"
        editor.typeText(example)
        capture("Note with system keyboard")
        tap("Save")
        XCTAssertTrue(app.buttons["Connect a provider"].waitForExistence(timeout: 5))
        app.terminate()
        app.launch()
        tap("Library")
        let match = NSPredicate(format: "label CONTAINS[c] %@", example)
        let row = app.buttons.matching(match).firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 5))
        row.tap()
        XCTAssertTrue(editor.waitForExistence(timeout: 5))
        XCTAssertEqual(editor.value as? String, example)
        tap("Cancel")
    }

    func testNotificationOptionsDoNotAskForPermissionByDefault() {
        tap("Settings")
        let entry = app.buttons["Notifications"].firstMatch
        if !entry.isHittable { app.swipeUp() }
        tap("Notifications")
        for label in ["Weekly summary", "One-time Compose tip"] {
            let toggle = app.switches[label].firstMatch
            XCTAssertTrue(toggle.waitForExistence(timeout: 5))
            XCTAssertEqual(toggle.value as? String, "0")
        }
        XCTAssertTrue(app.buttons["Remind me tomorrow"].exists)
        capture("Optional notifications")
        tap("Done")
        XCTAssertTrue(app.buttons["Notifications"].waitForExistence(timeout: 5))
    }

    func testClosingKeyboardHelpKeepsSettingsAndSharingOff() {
        tap("Settings")
        tap("settings.keyboard")
        let sharing = app.switches["Share results with the keyboard"].firstMatch
        XCTAssertTrue(sharing.waitForExistence(timeout: 5))
        XCTAssertEqual(sharing.value as? String, "0")
        capture("Optional keyboard setup")
        tap("Done")
        XCTAssertTrue(app.buttons["settings.keyboard"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["Connect a provider"].exists)
    }
}
