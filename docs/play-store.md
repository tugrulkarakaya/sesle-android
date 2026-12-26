# Sesle 0.8.0 · Google Play submission checklist

## Before public release

- [ ] Test [file sync migration and recovery](testing.md#encrypted-file-sync) with a real storage provider. Check that a linked device rejects stale or conflicting files without changing its local notes, pins, dictionary entries or snippets.
- [ ] Verify [Turkish letter matching](testing.md#local-dictionary-and-snippets) in search, local tests and imports on Android. Check ambiguous uppercase input with both automatic detection and Turkish selected.
- [ ] Run the deployed Worker through speech, writing and Live tests with an authorized test account. A successful model listing only checks access to the Worker.

Use this checklist to prepare a release. It does not indicate that the app has been submitted, reviewed or published.

## Release and signing

- [ ] Before the first upload, check that `app.sesle` is available to the publisher. Play package names are permanent. Verify that `versionCode 13` in [app/build.gradle](../app/build.gradle) exceeds previous uploads. This build uses `minSdk 33` and `targetSdk 36`. Check the [target API requirement](https://developer.android.com/google/play/requirements/target-sdk) on submission day.
- [ ] Configure [Play App Signing](https://developer.android.com/studio/publish/app-signing) under the publisher’s account. Track the app signing certificate and upload key separately. Back up the upload key securely. Different signing certificates may prevent an in-place update from a test APK. Uninstalling removes local credentials, notes, history and preferences. JSON export covers only the dictionary and snippets.
- [ ] Run `./gradlew :speech:test :app:testDebugUnitTest :app:lintRelease :app:bundleRelease`. Verify the AAB signed with the publisher’s upload key. Check for personal API keys, Worker tokens and signing secrets before upload.

## Accessibility declaration

- [ ] Sesle is a general-purpose dictation app. Keep `isAccessibilityTool=false` and complete the [AccessibilityService declaration](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en). Explain the optional bubble in the listing, why it needs this access to insert text in another app while keeping the current keyboard, and that users send messages themselves.
- [ ] Check the separate in-app disclosure before the system settings open. It must explain the scope of access, local use of app, field, keyboard and cursor information, data sharing and how to accept or decline. Verify that users who decline can still record from Dictate and the built-in note editor.
- [ ] In a short video, open the app, show the entire disclosure slowly, decline, reopen the disclosure, accept, grant permission and use the bubble in another app’s blank draft. Return to Sesle and show that the bubble stays hidden in its own fields. Supply an accessible video link for reviewers. If `FLAG_SECURE` blocks screen capture, film the device with another camera. Keep genuine credentials and private messages out of view.
- [ ] Show that the on-screen keyboard requirement defaults to on. Explain how to hold to record, release to insert, slide away to cancel, pause for ten minutes and exclude an app. Describe the limits of banking and payment app detection.
- [ ] Demonstrate Compose in an empty message field. Tap the bubble, select **✦** while recording and stop. Show the preview, language choice and separate **Insert** action. Verify the app never sends a message.
- [ ] Confirm that the disclosure explains that history defaults to on for new installations and includes ordinary bubble dictations on the device. Verify that excluded package names remain local.

## Privacy and review

- [ ] For encrypted file sync, review the storage location selected by the user, persistent file access, local key protection and deletion. Use synthetic notes, files and credentials during testing.
- [ ] Add a working support email to the [store listing](https://support.google.com/googleplay/android-developer/answer/9859152?hl=en). Publish a public [privacy policy](https://support.google.com/googleplay/android-developer/answer/10144311?hl=en) covering the publisher’s identity, privacy contact, data recipients, security, retention and deletion. Link it from both the app and Play Console.
- [ ] In the [Data safety form](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en), assess audio, transcripts, drafts, credentials and purposes for each route. Direct connections send audio and text requests to the selected provider. OpenRouter forwards audio and writing requests to the respective model providers. The Worker sends editing and drafting requests to Workers AI. Scribe audio goes to ElevenLabs through Cloudflare. Live streams audio during recording. Verify any ephemeral processing or service provider exceptions against actual contracts and retention practices.
- [ ] Check [Compose and Revise](testing.md#compose-and-revise) in Dictate, notes and the bubble. Verify the online editor disclosure with Smart editing off. Confirm revisions send only the current draft versions with the new instructions. Check local Undo, History and stats exclusion, and rejection of stale editor or provider targets.
- [ ] Review each provider’s terms for mobile clients, regions, charges and data use with personal API keys. Explain that deleting a key locally leaves it valid at the provider. Never ask users to send credentials to the developer.
- [ ] Provide [review access instructions](https://support.google.com/googleplay/android-developer/answer/9859455?hl=en) in English. The keyless demo uses sample text. Prepare limited, provider-compliant access to real dictation and bubble features for the entire review period, without requiring a reviewer’s personal account or payment. Complete the content rating, audience and advertising declarations.
- [ ] Compare dictionary, snippet, note, history and local counter behavior with the privacy policy. On a fresh installation, history and aggregate word and time counts default to on. Test upgrades from 0.5.1 with history explicitly disabled, including cases with only notes or counters stored. Test pausing and resetting counts, clearing history and deleting notes independently.
- [ ] Test [note dictation](testing.md#dictate-in-a-sesle-note) with Accessibility off. In a controlled test, inspect the speech and editing requests for accidental inclusion of existing note text. Check explicit saving, History exclusion and the counting preference.
- [ ] Test user-initiated JSON transfers through the Android file picker. Check the plaintext warning in every language. Explain that the user chooses where the file goes and that it contains dictionary entries and snippets. Confirm that notes, history, API keys and tokens are excluded. Review cloud storage and external-copy deletion.

## Device and release testing

- [ ] Start with internal testing on Android 13–16, including a Galaxy S22 Ultra. Test the last action with the keyboard open, large fonts, three-button navigation, permission denial, screen lock, field changes and connection errors. On an upgrade from 0.5.2, verify local settings survive and check whether the renamed Android Accessibility service needs to be enabled again. Check real English and Turkish recordings, cancellation and credential removal with each supported provider.
- [ ] Follow the [manual testing guide](testing.md). Include focus changes during a hold, multitouch, excluded payment apps, manual and automatic resumption after a pause, and supported fields with a physical keyboard. Use synthetic data.
- [ ] Switch among all six interface languages independently of the spoken language. Check automatic detection and the available fixed language codes against each provider’s current capabilities. Verify corrections preserve negations, dates and numbers.
- [ ] Deploy the [current Worker](cloudflare.md) in a test environment. Start with recordings over a minute and extend to five minutes. Check the four-minute warning, automatic stop, file uploads, Live streaming, network loss and quota errors. Support speed and accuracy claims in the listing with measurements.
- [ ] For personal developer accounts created after November 13, 2023, check the [closed testing requirement](https://support.google.com/googleplay/android-developer/answer/14151465?hl=en). Before applying for production access, keep at least 12 testers enrolled continuously for at least 14 days and document their feedback.
