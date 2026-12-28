# Sesle 0.10.0 · Android features and limits

This comparison uses [Wispr Flow’s Google Play listing](https://play.google.com/store/apps/details?id=com.wispr.flowapp) and the linked support articles. It covers Android only. The listing’s speed, accuracy and app coverage claims have not been independently verified here.

**Sesle runs on Android 13 and later.** Bring your own provider key. Dictation requires internet access and uses your provider quota. No Sesle account is required. Choose **Connect Groq** for Whisper Turbo, GPT-OSS 20B for editing and drafting, and GPT-OSS 120B for revisions with one key. **Advanced** offers additional speech providers including [Cloudflare Direct and an optional personal Worker](../../docs/cloudflare.md).

## Where to start

- **Dictate** handles setup, recording and review. Try the offline demo before connecting a provider. For real recordings, wait for the timer before speaking. Compare the original and edited versions when they differ.
- **Library** opens to History on first use. Copy a result directly from its row or open the full text to share, delete or save it as a note. Switch to Notes to write, edit, search or pin saved text.
- **Settings** controls the bubble, spoken language, editing, personal writing tools, provider connections, file sync and interface language.

## Choose who processes each step

In **Settings → Models & cost**, tap **Speech recognition** to change where audio goes. Tap **Smart editing**, **Compose** or **Revise** to choose where that step sends text. For example, keep Groq for speech and editing, then choose Claude Haiku 5.5 for drafts and Claude Sonnet 5.6 for revisions. Claude is available with an Anthropic key or through OpenRouter.

- Each writing step follows the speech provider’s default until you make an explicit selection. Changing speech providers preserves explicit choices. **Use automatic selection** relinks one step. **Reset writing models** relinks all three after confirmation.
- **Settings → API keys** shows which steps share a credential. A disconnected service stays unavailable until you reconnect it or select another model.
- Tap the **Estimated monthly cost** card for a local 30-day example. Review its assumptions and any unpriced models. Actual usage, credits and routing may change the bill. [Prices and calculation](../../docs/models.md).

## Compose from spoken directions

Tell Sesle who the message is for, what to say, the tone and the language. For example, say “Ask Alex if next Friday works. Make it a short, friendly email. Also in French.” The editor should return the message in the language you spoke and a French version. Ask for a single language to get just that version. You can request up to two languages. **Spoken language** guides recognition independently of your requested output.

| Where | Start Compose | Use the draft |
|---|---|---|
| Dictate | Select **Compose** above the mic and tap the mic. | **Copy** the selected version or open it with **Save as note**. The main mic starts a **New draft**. |
| Note editor | Place the cursor or select words, then tap **✦ → Start composing**. | Tap **Insert** to update that range. **Save** keeps the note. |
| Another app | Tap the bubble to record, tap **✦** once while recording, then tap the square to stop. | Review first. **Insert** requires the original field and unchanged cursor. Sesle never sends a message. |

Select either language to review it. **Copy both** separates the versions with a blank line. Tap **Revise** and speak a change, such as “Make the subject shorter.” Revisions apply to both versions by default. **Undo last revision** restores the prior version or pair locally. Check dates, names, meaning and tone before using a draft.

Compose and Revise always use their selected online writing services, even with Smart editing off. The revision service receives the current draft versions and new instructions. Changing destinations prevents revising an earlier draft through the new connection. Compose skips History, stats, dictionary replacements, snippets and app-group styles. The idle bubble looks the same. Tap and stop without **✦**, or hold and release, for ordinary dictation.

## Dictate in a note

Open **Library → Notes → New note**, edit a saved note or use **Save as note** from Dictate or History. The editor has its own **Dictate note** microphone. It uses your online provider and microphone permission without Android Accessibility. The floating bubble stays hidden in all Sesle fields.

Place the cursor or select text, tap **Dictate note**, speak and tap **Stop and insert**. Sesle inserts the result at the cursor or replaces just the selection. Move to the end and repeat to append more text. **Cancel** leaves the draft unchanged. Tap **Save** when you want to keep the changes.

Only the new recording goes to speech recognition. Smart editing, when enabled, applies to that recording’s transcript. Existing note text stays out of both requests. Completed note dictations count toward local stats if enabled and add no separate History entries.

## Comparison with Wispr Flow on Android

| Feature described by Wispr Flow | How Sesle handles it |
|---|---|
| [Dictation in other apps](https://docs.wisprflow.ai/articles/5906198129-starting-your-first-dictation-on-android) | Keep your keyboard. An optional Android Accessibility service checks the active editor, keyboard and cursor. Tap the bubble, speak and tap the square, or hold to record and release to finish. Sesle attempts to insert the text and leaves sending to you. |
| Persistent bubble | Adjust size, opacity, idle shrinking and screen position. For a physical keyboard, turn off **Require on-screen keyboard**. The editor must still offer an active input connection. Recording requires a user gesture. Manufacturer battery controls may interrupt the service. |
| Pause and hide | Drag the idle bubble to pause it for ten minutes or hide it in the current app. Resume early from Dictate. Manage excluded apps under **Settings → Dictation bubble → Bubble controls**. |
| [Sensitive fields and banking apps](https://docs.wisprflow.ai/articles/4909908692-banking-app-detection-support-in-wispr-flow) | Sesle hides the bubble in password, numeric and phone fields and in some banking and payment apps. The package list is limited. Banking websites and incorrectly labeled custom fields may go undetected. Avoid sensitive dictation. |
| [Fillers, corrections and formatting](https://docs.wisprflow.ai/articles/6568835559-why-wispr-flow-sometimes-removes-or-changes-words-on-android-smart-formatting) | Smart editing starts on. The editor is asked to remove redundant fillers, recognize clear self-corrections and format lists and paragraphs while preserving uncertainty. Review names, numbers and negations before sending. |
| [Multilingual speech](https://docs.wisprflow.ai/articles/3191899797-use-flow-with-multiple-languages) | Choose Auto or one of [36 language hints](../../docs/cloudflare.md#language-hints). Six interface languages are available independently. Try Auto for mixed English and Turkish. Switching languages within a sentence depends on the model. Sesle has not verified support for 100 or more languages. |
| [Dictionary](https://docs.wisprflow.ai/articles/4052411709-teach-flow-your-words-with-the-dictionary) and [snippets](https://docs.wisprflow.ai/articles/5784437944-create-and-use-snippets) | Add, search, edit, test or delete up to 200 terms and 200 snippets. A term can include a common misspelling. Local matching distinguishes dotted and dotless lowercase letters in Turkish. With automatic language detection, Sesle leaves ambiguous uppercase `I` matches unchanged. With Turkish selected as the spoken language, dictation and **Test locally** treat `I` as dotless. Providers receive spoken phrases but no personal lists. |
| Writing style by app | Choose capitalization and punctuation for Personal, Work, Email and Other. Sesle matches the app on the device. A browser uses its own group even when you open webmail. |
| [History and stats](https://docs.wisprflow.ai/articles/5096240724-navigating-the-wispr-flow-app-desktop-ios-and-android) | New installations enable encrypted local history. Updates preserve the saved setting. History keeps up to 30 results of at most 8,192 characters each. Entries at least seven days old are removed on the next journal access. Use **Library → History → Manage history → Turn off and clear** to opt out. Word and duration totals start on and can be paused or reset separately. |

File models receive audio when recording stops. Scribe V3 Live streams while you speak. Cancelling cannot recall audio already sent. Sesle warns after four minutes and stops at five. OpenRouter can use different providers for speech and writing. Workers AI handles the text sent to your Worker. Review the [privacy policy](../PRIVACY.md) before recording.

## Sync between two Android devices

**Update every device to 0.7.1 or later before syncing.** Older apps cannot open version 2 files. The next successful sync upgrades a version 1 file. On a device already linked to version 1, Sesle first checks that the file still contains all previously shared entries unchanged. A newly connected device merges its local entries with the chosen file. It has no prior copy to check for a rollback.

**Settings → File sync** is optional and manual. Keep separate backups of important notes.

1. On the first device, choose **Create encrypted file**. Save a new `.sesle` file in a writable location both devices can access through the Android file picker. Google Drive is an option if its installed document provider supports persistent read and write access. Use a unique password of at least 12 characters.
2. Wait for the file to upload. On the second device choose **Open existing file**, select the same document and enter the same password. A separate file with the same name will not connect the two devices.
3. Tap **Sync now** on the device where you made changes. Wait for the storage provider to upload the file, then sync the other device. Sync one device at a time. There is no cross-device write lock.

The encrypted file contains **saved notes, dictionary entries and snippets**. It excludes credentials, history, counters, audio and settings. The password and last shared snapshot are stored locally with Android Keystore protection. The file provider can see metadata such as file name, size and modification time.

**Conflicts and deletions.** When both devices edit the same note differently, both texts survive. A deletion propagates to an unchanged copy. An edit survives a conflicting deletion. Incompatible dictionary or snippet entries stop the write until you resolve the conflict and retry.

**If Sesle cannot verify the file**, stop syncing and keep both copies. A linked device rejects an older revision, a separate branch, or a missing entry with no matching deletion record. The file tracks up to 512 recent revisions and 4,096 deletion markers, so a device left offline for a long time can also lose the information it needs to sync.

1. Check that the last upload finished. If necessary, use the file provider’s version history to restore the latest verified version, then retry **Sync now**.
2. If you cannot verify the latest copy, choose **Disconnect file**. Your local entries and the existing file remain. Use **Create encrypted file** with a new name and keep the original for comparison. Review the differences before connecting another device. Never overwrite the disputed file or reopen it as a new link to bypass the warning.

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
| Automatic sync | Background updates would need scheduling and support for coordinating writes across devices. Android background limits can delay updates. |
| Team dictionary and approval | Maintain team and member IDs, roles, selected shared entries, approval status and revoked access. Personal notes and audio are unnecessary. |
| Prepaid credit or subscriptions | Verify purchases and prevent duplicate charges. Track transaction ID, provider, model, billable audio duration, applicable input and output tokens, rate, amount and refund status. Store service keys on the server. Local word counts cannot determine the bill. |
| Remote diagnostics | With user consent, send app and Android versions, device model, error code, processing stage, latency and a random incident ID. Exclude recordings, transcripts, API keys and screen contents by default. |

## Verification limits

Use the [Android test guide](testing.md) to check field changes, cancellation, mixed languages and long recordings on your phone. Automated tests cannot establish compatibility with every editor or measure live-provider accuracy, latency or load capacity. Real Google Drive writes and conflicts between two physical Android devices still need testing.
