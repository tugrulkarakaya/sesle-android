# Sesle 0.6.1 · Android features and limits

This comparison uses [Wispr Flow’s Google Play listing](https://play.google.com/store/apps/details?id=com.wispr.flowapp) and the linked support articles. It covers Android only. The listing’s speed, accuracy and app coverage claims have not been independently verified here.

**Sesle runs on Android 13 and later.** Bring your own provider key. Dictation requires internet access and uses your provider quota. No Sesle account is required. Connect directly to Groq, OpenAI or Gemini, or set up a [personal Cloudflare Worker](cloudflare.md) for selected models.

## Where to start

- **Dictate** handles setup, recording and review. Try the offline demo before connecting a provider. For real recordings, wait for the timer before speaking. Compare the original and edited versions when they differ.
- **Library** opens to History on first use. Copy a result directly from its row or open the full text to share, delete or save it as a note. Switch to Notes to write, edit, search or pin saved text.
- **Settings** controls the bubble, spoken language, editing, personal writing tools, provider connections, file sync and interface language.

## Comparison with Wispr Flow on Android

| Feature described by Wispr Flow | How Sesle handles it |
|---|---|
| [Dictation in other apps](https://docs.wisprflow.ai/articles/5906198129-starting-your-first-dictation-on-android) | Keep your keyboard. An optional Android Accessibility service checks the active editor, keyboard and cursor. Tap the bubble, speak and tap the square, or hold to record and release to finish. Sesle attempts to insert the text and leaves sending to you. |
| Persistent bubble | Adjust size, opacity, idle shrinking and screen position. For a physical keyboard, turn off **Require on-screen keyboard**. The editor must still offer an active input connection. Recording requires a user gesture. Manufacturer battery controls may interrupt the service. |
| Pause and hide | Drag the idle bubble to pause it for ten minutes or hide it in the current app. Resume early from Dictate. Manage excluded apps under **Settings → Dictation bubble → Bubble controls**. |
| [Sensitive fields and banking apps](https://docs.wisprflow.ai/articles/4909908692-banking-app-detection-support-in-wispr-flow) | Sesle hides the bubble in password, numeric and phone fields and in some banking and payment apps. The package list is limited. Banking websites and incorrectly labeled custom fields may go undetected. Avoid sensitive dictation. |
| [Fillers, corrections and formatting](https://docs.wisprflow.ai/articles/6568835559-why-wispr-flow-sometimes-removes-or-changes-words-on-android-smart-formatting) | Smart editing starts on. The editor is asked to remove redundant fillers, recognize clear self-corrections and format lists and paragraphs while preserving uncertainty. Review names, numbers and negations before sending. |
| [Multilingual speech](https://docs.wisprflow.ai/articles/3191899797-use-flow-with-multiple-languages) | Choose Auto or one of [36 language hints](cloudflare.md#language-hints). Six interface languages are available independently. Try Auto for mixed English and Turkish. Switching languages within a sentence depends on the model. Sesle has not verified support for 100 or more languages. |
| [Dictionary](https://docs.wisprflow.ai/articles/4052411709-teach-flow-your-words-with-the-dictionary) and [snippets](https://docs.wisprflow.ai/articles/5784437944-create-and-use-snippets) | Add, search, edit, test or delete up to 200 terms and 200 snippets. A term can include a common misspelling. Whole words and phrases are matched locally after transcription. Providers receive spoken phrases but no personal lists. |
| Writing style by app | Choose capitalization and punctuation for Personal, Work, Email and Other. Sesle matches the app on the device. A browser uses its own group even when you open webmail. |
| [History and stats](https://docs.wisprflow.ai/articles/5096240724-navigating-the-wispr-flow-app-desktop-ios-and-android) | New installations enable encrypted local history. Updates preserve the saved setting. History keeps up to 30 results of at most 8,192 characters each. Entries at least seven days old are removed on the next journal access. Use **Library → History → Manage history → Turn off and clear** to opt out. Word and duration totals start on and can be paused or reset separately. |

File models receive audio when recording stops. Scribe V3 Live streams while you speak. Cancelling cannot recall audio already sent. Sesle warns after four minutes and stops at five. Smart editing sends the transcript to the direct provider, or to Groq through your Worker. Review the [privacy policy](../PRIVACY.md) before recording.

## Sync between two Android devices

**Settings → File sync** is optional and manual. Test with sample entries first. Keep separate backups of important notes.

1. On the first device, choose **Create encrypted file**. Save a new `.sesle` file in a writable location both devices can access through the Android file picker. Google Drive is an option if its installed document provider supports persistent read and write access. Use a unique password of at least 12 characters.
2. Wait for the file to upload. On the second device choose **Open existing file**, select the same document and enter the same password. A separate file with the same name will not connect the two devices.
3. Tap **Sync now** on the device where you made changes. Wait for the storage provider to upload the file, then sync the other device. Sync one device at a time. There is no cross-device write lock.

The encrypted file contains **saved notes, dictionary entries and snippets**. It excludes credentials, history, counters, audio and settings. The password and last shared snapshot are stored locally with Android Keystore protection. The file provider can see metadata such as file name, size and modification time.

When both devices edit the same note differently, both versions survive. A deletion propagates to an unchanged copy. An edit survives a conflicting deletion. Incompatible dictionary or snippet entries stop the write until you resolve the conflict and retry. Sync does not guarantee recovery of previous versions.

**JSON export is separate.** It writes dictionary entries and snippets as plain text to a location you choose. Keep the exported file private. Saved notes are excluded.

## Current limits

- [Notification replies](https://docs.wisprflow.ai/articles/5090227041-dictating-in-notification-reply-boxes-and-browser-address-bars) and special system editors have no dedicated support. Browser address bars depend on the editor connection Android exposes. If focus changes, automatic insertion can be blocked. Check the destination before using Copy.
- Sesle keeps no audio archive. A failed recording may need to be repeated. Retrying from history would require an audio store with retention and deletion controls, which could be implemented on the device.
- Push notifications, shake-to-wake and vendor-specific service recovery are outside this release. They would require separate Android work and testing for permissions, battery impact and false triggers.
- Sesle makes no medical, accessibility or enterprise security certification claims. Wispr’s subscriptions and promotional offers apply to its products.

## What a hosted service would need

These are design considerations for possible future features. Sesle does not collect these records for the developer.

| Possible feature | Server responsibilities and minimum data |
|---|---|
| Accounts and device management | Authenticate users, revoke sessions and support recovery and deletion. Keep user IDs, session records and a verified contact address if required. |
| Automatic sync | A storage provider or managed service would track changes, compare versions and reconcile conflicts using encrypted records, IDs, versions, deletion markers and access grants. Android background limits can delay updates. |
| Team dictionary and approval | Maintain team and member IDs, roles, selected shared entries, approval status and revoked access. Personal notes and audio are unnecessary. |
| Prepaid credit or subscriptions | Verify purchases and prevent duplicate charges. Track transaction ID, provider, model, billable audio duration, applicable input and output tokens, rate, amount and refund status. Store service keys on the server. Local word counts cannot determine the bill. |
| Remote diagnostics | With user consent, send app and Android versions, device model, error code, processing stage, latency and a random incident ID. Exclude recordings, transcripts, API keys and screen contents by default. |

## Verification limits

Use the [Android test guide](testing.md) to check field changes, cancellation, mixed languages and long recordings on your phone. Automated tests cannot establish compatibility with every editor or measure live-provider accuracy, latency or load capacity. Real Google Drive writes and conflicts between two physical Android devices still need testing.
