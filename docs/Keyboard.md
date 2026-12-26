# Sesle keyboard

The keyboard is optional. You can use dictation and notes entirely inside Sesle. On iPhone and iPad, the containing app records audio. The keyboard types, controls a recording the app has already started, and offers the finished text for review.

## Keep the Apple keyboard

On iOS 18 and later, try the system Shortcuts path first. This path skips the keyboard extension entirely. There is no Full Access requirement. This feature still needs testing on a physical device.

1. Make a first dictation in Sesle, grant microphone access and enable Live Activities. Keep the phone unlocked.
2. In Shortcuts create a shortcut with the **Dictate with Sesle** action. Add an **If** condition on its result. When the result **has any value**, use **Copy to Clipboard** with that result. Leave the empty case alone. Prefer local-only copying with a short expiration where available.
3. Assign the new shortcut to your Action button or a Shortcuts control. Run once to begin. An empty result leaves your clipboard alone. Run the same shortcut again to finish. If the recording completed successfully, paste at the cursor with Apple's keyboard.
4. A lock, cancellation, timeout, failed edit or different recording must yield no text. Check Sesle if the system times out. Finishing via the separate Live Activity ends the recording in the app. Launching the shortcut again then starts a new take.

Shortcuts receives the text and decides what to do with it. Use a shortcut you trust. The app's local clipboard expiration does not apply to a system shortcut. **Toggle Sesle** is a separate action for the keyboard extension.

## Set up the optional keyboard

1. Open Sesle, connect your provider and try one short recording. Grant microphone permission to the app.
2. In iOS, go to **Settings → General → Keyboard → Keyboards → Add New Keyboard** and choose **Sesle**.
3. For voice results, select **Sesle** in the list of keyboards and turn on **Allow Full Access**. In the app, open **Use in other apps** and enable keyboard sharing. Leave both off for typing alone.
4. Start a short dictation or composition in Sesle. On a supported device, a configured Action button can also start dictation.
5. Return to your destination, tap the field and hold the globe to choose **Sesle**. If you started dictating, tap the sparkle to turn this recording into a writing request. Wait for it to switch, then tap **Finish**. The cross cancels an active recording.
6. Read the preview. When two versions are available, select the one you want. **Insert** sends only that version to the active cursor or selection. It consumes the keyboard result. The cross in the preview discards the transfer. There is no automatic insertion or clipboard operation.

Tap the globe to cycle keyboards. Hold it to pick the Apple keyboard directly. Some apps reject third-party keyboards. iOS automatically switches to a system keyboard in secure and certain phone fields. In those cases, finish in Sesle and use the app's own result controls.

## Typing

- **EN / TR** switches between English QWERTY and Turkish Q, including dotted and dotless I. This is independent of the recording language. Controls follow the device's preferred language and support English, Turkish, Spanish, German, French and Portuguese.
- Tap Shift once for a capital or twice for Caps Lock. **123** opens numbers and punctuation. **#+=** reveals symbols. Hold Delete to repeat.
- Hold Space and slide horizontally to move the cursor. VoiceOver exposes left and right cursor actions on Space.
- Capitalization uses the field's input traits and local key actions. Sesle does not inspect the surrounding text for suggestions or autocorrection.

## Transfer boundary

The keyboard has no microphone or network code of its own. Full Access grants broader permissions at the operating system level. Sesle uses this access for a shared file and its dedicated Keychain key. The containing app handles the configured speech provider. The keyboard never receives credentials, audio, history, notes or dictionary entries. It does not request the text around the cursor, selected text or the clipboard. Keyboard delivery is limited to shared dictation and composition sessions. Meeting and in-note recordings stay outside this channel.

The app and extension must have matching App Group and shared Keychain entitlements. Both targets resolve `SesleAppGroup` and `SesleKeychainGroup` from their Info.plist. Keep the app's private Keychain group first in its entitlements. The shared group is exclusively for the transport key.

A protected, backup-excluded App Group directory contains a single AES-GCM sealed session file. The app generates a separate 256-bit transfer key in the shared Keychain with access restricted to this unlocked device. Writers coordinate atomic replacements. The session ID binds each request to one recording. The extension cannot start another recording. A Compose request must be acknowledged before Finish becomes available.

| Stage | Lifetime |
| --- | --- |
| Recording controls | Up to five minutes, followed by a 15-second allowance for the app to transition |
| Processing | Up to three minutes |
| Ready | Two minutes from publication, up to two results of 65,536 UTF-8 bytes each |

Expired content is rejected at read time. The next accessible read or cleanup removes the expired file. iOS can suspend either process, so physical removal at the exact expiry time is not guaranteed. Insertion rechecks the session, result index and active document, then consumes the transfer before calling the system text proxy. iOS offers no delivery receipt. If a host refuses the text or a transfer expires, check the original result in Sesle. Closing the keyboard clears the view. An unconsumed result may appear again in another eligible field during its lifetime.

## Verification on Apple hardware

The portable keyboard tests cover command transitions, expiry, selection, field resets, layouts and gestures. The following checks require a signed app and extension.

- Test an iPhone in portrait and landscape, an iPad at full width and floating, light and dark appearances, larger text, VoiceOver and the keyboard switcher. Verify that key labels fit, that holding Delete stops on release and that dragging Space does not insert a space.
- With Full Access off, type in a regular field. Confirm there is no result, microphone prompt or automatic app launch. Check the system keyboard takeover in a password field.
- With sharing enabled, switch apps during dictation. Exercise Finish, Cancel, Compose and the configured Action button. Check one- and two-result previews, scrolling, explicit insertion into a selection and dismissal. A second tap must never duplicate a result.
- Start a new recording while an old preview is visible. The earlier controls must not affect the new session. Test keyboard dismissal, host switching, device lock, app termination and expiry past two minutes. Confirm there is no stale insertion.
- Verify the extension can access only its transfer key, that the shared file contains no plaintext, and that denied permissions, missing entitlements and interrupted processing leave normal typing available.
