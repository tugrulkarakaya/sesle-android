# Mac handoff and device tests

## First build

Run `cd ios` from the repository root before using the commands in this guide.

Use a current Xcode with an iOS 18 or newer SDK. The deployment target is 17.4. Install one iPhone simulator and one iPad simulator. The encrypted sync tests that import CryptoKit and CommonCrypto run on Apple platforms.

```sh
xcodebuild -version
xcrun simctl list devices available
./Tools/check.sh
open Sesle.xcodeproj
```

Open the Xcode project for the app. Opening Package.swift alone gives the library and package tests. The check script runs the Swift package tests, checks localization and property lists, parses each target, then builds all three products against the simulator SDK on a Mac. Simulator build output goes under DerivedData. There are no package downloads or CocoaPods steps.

## Automated interface checks

Run `./Tools/ui-test.sh` on a Mac after the first build. The script creates a temporary iPhone 16 simulator for this run. It targets that simulator alone, stores XCTest results and screenshots under DerivedData/Logs/Test and removes the temporary simulator on exit. No app account, provider key, speech request or microphone access is needed. The script does not touch existing simulators.

Use `xcrun simctl list devicetypes` and `xcrun simctl list runtimes` to find available alternatives. For iPad or another iOS version pass the device type identifier as the first argument and optionally the runtime identifier as the second. Use a runtime at least as new as the deployment target. In Xcode open the resulting .xcresult to inspect screenshots on each device.

The five cases cover first connection and cancellation, reviewing cost and writing choices, selecting OpenRouter options without credentials, typing and reloading a note without a provider, and returning from keyboard setup to Settings with sharing off. Run these on a clean simulator. The tests save invented text and attach screenshots. Never run them against a personal library. They do not exercise the extension inside a third-party app.

## Signing and entitlements

For hardware builds, copy Config/Local.xcconfig.example to Config/Local.xcconfig and enter the team and a reverse-domain identifier you control. Xcode uses this same configuration for Debug and Release. The example identifier is a placeholder for a local simulator.

| Target | ID derived from your base |
|---|---|
| Sesle | `BASE` |
| SesleKeyboard | `BASE.keyboard` |
| SesleLive | `BASE.live` |

1. Select the same development team for all three products. Confirm automatic signing in **Signing & Capabilities**. A team that can provision App Groups is needed to test voice transfer on hardware.
2. Register and enable `group.BASE.voice` for the app and keyboard. On both targets enable Keychain Sharing for `BASE.transfer` with the shared **App ID prefix**. Leave the per-bundle access group first. The private vault and shared transport must use separate groups.
3. Verify the app has the Audio background mode and Live Activities enabled. The microphone belongs to the containing app only. The keyboard and Live Activity must not request microphone permission.
4. Select **Sesle** as the active scheme and the connected iPhone as destination. Enable Developer Mode on the phone if required, then Run. If provisioning fails, compare the signed entitlements of the app and keyboard against their respective provisioning profiles.
5. Test **direct dictation** before enabling the custom keyboard. The app should remain useful when keyboard sharing is off.

## Acceptance checks

Use invented data. Do not publish screenshots containing real keys, meetings or messages.

- [ ] Launch with a Turkish system locale. The main app starts in English. Select Turkish inside the app, restart, then change speech language separately. Check VoiceOver, Reduce Motion, dark appearance and Accessibility text sizes.
- [ ] Connect Cloudflare Direct with a scoped token. Test Auto and a language hint, switch a writing task to 120B, and remove the Direct key. Check the original Worker connection still works.
- [ ] Verify a provider, remove its key and verify again. A key from another provider must never appear. Switch Cloudflare origins. A saved token must stay associated with the original origin.
- [ ] Start with the short Groq form. Review **Monthly example** before connecting. Expect about $0.90 per month with the defaults. Turn Smart editing off and confirm that only its row drops out. Try an unpriced custom model and verify the known subtotal label.
- [ ] With Groq speech active, verify a separate Anthropic writer for Compose. Set OpenRouter as the revision service. Check both destinations on Voice and the previous-draft reminder. Close and reopen. Change the speech model and verify the two overrides persist. Reset one, then reset all. Also try saving a writing key before any speech key and confirm recording stays disconnected.
- [ ] Connect a v2 Worker with only the original editor. Confirm 120B is absent. Deploy an instance advertising both editors, refresh the available models and select 120B. Check a 0.2.0 library retains the original speech, routing priority and custom writing model on upgrade.
- [ ] For OpenRouter, verify both Whisper variants, all three speech routing choices and an editor switch. Check a bilingual revision, a meeting summary, a refused key and missing credit. Review the actual providers and billed cost. Use only invented samples.
- [ ] Upgrade a disposable 0.1.0 vault with a Mini Transcribe selection. Confirm GPT Transcribe and test a manual language hint. Upgrade a second vault linked to a Worker. Verify nothing uploads before reconnecting to Worker v2. Confirm an old Worker fails verification. Test speech and writing on v2 without a Groq key.
- [ ] Deny microphone permission. Return via Settings. Record a short mixed-language message, compare the original, copy and save a note. Confirm the microphone indicator stops. Test both speaker and Bluetooth routes.
- [ ] Disconnect networking after recording. A file recording should offer retry while the process lives. Test cancellation separately. A Live failure must never upload a second file. Test interruptions and lock/unlock on a disposable take.
- [ ] In Compose ask for two versions in different languages. Copy one, copy both, revise, undo, and close. Check no draft was saved in History. Check the keyboard cannot still insert the rejected revision.
- [ ] In a note put the cursor after an emoji. Dictate there. Replace a selection with a reviewed composition. Cancel and check that the saved note did not change. Rotate while editing. Existing note content must stay outside the request.
- [ ] Confirm a meeting with consenting testers. Record past five minutes to exercise a chunk boundary. Verify action items against the transcript, ask about a missing fact, search the Library and save a summary as a note. Check deletion and offline access. Calls, other-app audio and speaker identification are outside scope.
- [ ] Verify Quick Note from the Home Screen and Lock Screen. It must open a blank draft with the microphone off. Try it while another editor is open.
- [ ] Follow [keyboard tests](Keyboard.md#verification-on-apple-hardware) with Full Access both off and on. Test on an iPhone and on a full-width and floating iPad keyboard. Confirm the globe works with VoiceOver.
- [ ] On iOS 18+ test [Dictate with Sesle](Keyboard.md#keep-the-apple-keyboard) with the Apple keyboard alone. Confirm that the first invocation returns empty, the second returns the current dictation once, and cancellation, a failed edit, a separate recording and locking never return a prior draft. Test a slow provider and system timeout.
- [ ] On iOS 18+ add **Toggle Sesle** to Control Center or assign it to the Action button. Enable Live Activities. Test starting from another app, Finish via keyboard and via the Live Activity, Dynamic Island where supported, cancellation, app termination and denied Activity permission. Confirm the visible recording indicator throughout.
- [ ] Use the [sync protocol](Sync.md) with a new disposable file on Android and iOS. Verify both directions, simultaneous offline edits, a document restored to an earlier revision and an interrupted write. Some Files providers cannot retain write access.
- [ ] Run the real provider matrix with a limited personal key. Verify latency, transcription accuracy, token charges, error messages, long recordings and energy use. Do not log request bodies.

## Before distribution

Replace placeholder identifiers, review privacy manifests, App Store disclosures and regulated encryption questions with the actual provider configuration. Confirm the background audio session runs only during active recording. Review Apple keyboard and recording rules and test on physical devices. This source package has no TestFlight or App Store submission.
