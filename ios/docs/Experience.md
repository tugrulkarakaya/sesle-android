# Sesle on iPhone and iPad

This is an interaction design review and a plan for validation. The native screens and extension still need their first run on Apple hardware. The separate offline walkthrough uses scripted examples. It cannot measure keyboard comfort, permission prompts, transcriber quality or recording latency.

## Product decisions

A frequent user needs to speak, check a message and put it at a cursor. A first-time user needs to understand who will receive the audio before recording. A meeting host needs an unambiguous stop control and a reliable way to find a decision later. Each task has its own entry point.

| Location | First action | Further choices |
|---|---|---|
| Voice | Dictate in the detected language | Compose, Meeting, language hint, provider, active writing style, keyboard setup |
| Library | Find or create a note | Filter Notes, Meetings or History. Search the chosen collection. Pin a note or inspect a meeting. |
| Settings | Manage a connection | Adjust language, style, dictionary, snippets, keyboard transfer, retention and file sync |
| Another app | Continue using the system keyboard, or switch with the globe | Finish an active Sesle recording, review one version, insert once and switch back |
| Home or Lock Screen | Open a blank note | Type immediately or explicitly start the microphone |

The Voice screen has one central action. The large microphone becomes a stop square with an elapsed timer and listening label. The provider row stays within reach because the user's key determines cost. Live mode carries an extra warning before audio streams. On first use there is a route straight to typing a note. Enabling a keyboard, sharing results, syncing files and granting microphone permission are separate decisions.

The [connection form](Providers.md) starts with a Groq signup link, a secure key field and a single verification action. Advanced opens the audio and writing controls. The price example updates with the selected model, even before verification. Each writing task shows the destination and can return to the default independently. Check the revision destination next to Revise by voice because the current draft also goes there.

Pine text and a light mint surface anchor the interface. Coral draws attention to the microphone. Error text uses a separate higher-contrast color and an icon or label. The palette follows light and dark appearance. The microphone's level halo is supplementary. Recording state must remain readable from the icon and text alone.

## How to judge the main flows

1. **Speak a reply.** Start with auto detection and smart editing. Stop, check a name or a number against Original when it differs, then Copy. If polishing fails the original is marked for review. File uploads can be retried while the app keeps the take. A Live disconnect cannot recreate missing audio.
2. **Write from instructions.** Say “Tell the team I can meet on Thursday, actually Friday. Make it two short sentences. Give me English and Spanish.” Check that Thursday disappeared. Preview one result at a time. Copy selects one, Copy both separates the versions with a blank line. Revise by voice uses only the previous output and the new instruction. Undo returns one step. This draft is transient, so save a note to keep it.
3. **Edit an existing note.** Place the caret between words or select a passage. Keep native editing, selection, spelling and hardware keyboard behavior. Dictate inserts an accepted result at the saved range. Compose opens a preview. A changed selection should leave the note untouched and offer a copy path. Cancel asks before discarding edits.
4. **Send to another app.** To keep native typing, use [Dictate with Sesle](Keyboard.md#keep-the-apple-keyboard) in Shortcuts on iOS 18+, or Copy in the app. With keyboard sharing configured, start from Sesle and switch back manually. On supported iOS 18+ devices also try Control Center or the Action button. The extension offers Compose during dictation, then Finish, a choice of versions and Insert. A ready result expires after two minutes. No host text, app identity or previous clipboard contents are needed. The globe remains accessible. Password fields and apps that block extensions use the system keyboard.
5. **Capture a meeting.** Get agreement from everyone present. Choose a file model. Review the transcript and summary, ask about one due date, check the transcript, then save a summary as a note if desired. The user can retry summarization separately. Search works on local meeting text. A question sends the chosen meeting to the configured provider.
6. **Keep a library.** Use the encrypted document in Files with a supported provider. A stale, changed or unreadable file should produce an error with the local library intact. Keep the original backup during migration. Only notes, dictionary entries and snippets travel in this document.

## Reference coverage and constraints

| Reference behavior | Sesle implementation and remaining work |
|---|---|
| Voice typing in text fields | The containing app records. The optional keyboard controls the current session and inserts text after confirmation. The app also offers Copy. No global floating overlay, private return links or automatic host detection. Verify the iOS 18 recording intent on hardware. |
| In-place keyboard start and automatic return | Wispr documents this behavior on some configurations. Its implementation is not public. Sesle uses a manual return path and system controls. Test whether recording from an existing field is fast enough before promoting the keyboard. |
| App-specific style | Work, Personal, Email and Other are selected by the user. This keeps the choice predictable without inspecting the host. |
| Native typing quality | The editor uses UITextView. The optional extension has English and Turkish layouts, caps, numbers, symbols, spacebar cursor control, repeat delete and globe switching. Apple's QuickType, swipe typing, full autocorrection and predictive system are unavailable inside this implementation. |
| Smart writing and revisions | Dictation preserves wording. Compose interprets spoken instructions and supports one or two results. There is no persistent conversation or silent reuse of a prior message. |
| Notes and meetings | Notes, search, summaries, actions, transcription and questions about one meeting are included. No call recording, automatic speaker labels or cross-meeting AI index. Broader queries would need explicit document selection or a local index and context budget. |
| Device sync | One encrypted, user-selected document. Meetings, recordings, keys and history stay out. Cross-device account sync, team accounts and metered credit balances would require additional services. |

## Device review before calling the keyboard ready

- Start with the Apple keyboard. Ask at least five English and Turkish speakers to type the same short message with each keyboard. Compare time, corrected and uncorrected errors, switching mistakes and accidental mode changes. Keep native typing the default. Avoid any parity claim without measurements.
- Check a small iPhone in portrait and landscape and an iPad full screen, in split view and with a floating keyboard. Long translations, large type, dark appearance, VoiceOver and a hardware keyboard must leave Stop, Cancel, Save, Insert and the globe reachable. Test the compact mode selector and settings with the software keyboard visible.
- Measure time from Stop to a useful preview for 10-second and 2-minute clips on Wi-Fi and cellular. Record provider, model, processing mode and network alongside the median and slowest case. Use invented text only. A default build has no destination for [optional diagnostics](telemetry.md).
- Require zero insertions into a different field after switching focus during review, zero duplicate insertions on a rapid double tap and no remaining microphone session after cancellation. Verify denial, lock, interruptions, a Bluetooth disconnect and extension termination. Recheck manually on each supported OS.
- Verify that new users can connect, speak a message and save it without assistance. If people look for a microphone inside the Apple keyboard, revise the setup explanation before adding more controls.

## Public references

- [Wispr Flow on the App Store](https://apps.apple.com/us/app/wispr-flow/id6497229487), [iPhone keyboard setup](https://docs.wisprflow.ai/articles/7453988911-set-up-the-flow-keyboard-on-iphone), [iOS return behavior](https://docs.wisprflow.ai/articles/6269634092-adapting-to-ios-26-4), [Action button](https://docs.wisprflow.ai/articles/4500510662-set-up-the-action-button-for-flow-on-iphone) and [Notes](https://docs.wisprflow.ai/articles/3529886556-using-notes-in-wispr-flow-for-ios).
- Apple's [custom keyboard guide](https://developer.apple.com/library/archive/documentation/General/Conceptual/ExtensibilityPG/CustomKeyboard.html), [extension review rules](https://developer.apple.com/app-store/review/guidelines/#extensions), [AudioRecordingIntent](https://developer.apple.com/documentation/appintents/audiorecordingintent) and [LiveActivityIntent](https://developer.apple.com/documentation/appintents/liveactivityintent).
- [Mac and device checks](Mac.md) and [keyboard acceptance cases](Keyboard.md#verification-on-apple-hardware).
