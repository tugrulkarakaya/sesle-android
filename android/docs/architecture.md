# Android architecture

The Android project has three Gradle modules and can use an optional Cloudflare Worker. The Android client owns recording, the active editor and personal data. The speech module runs on a plain JVM. It receives the chosen style without receiving the package name, cursor position, accessibility nodes or existing editor text.

| Component | Responsibilities |
|---|---|
| [Android app](../app/src/main/java/app/sesle) | Navigation, recording, permissions, accessibility overlay, Android Keystore, local data and file sync |
| [Speech module](../speech/src/main/kotlin/app/sesle/speech) | Provider catalog, authentication, file and Live transcription, editing checks, draft generation and validation, cancellation |
| [Telemetry module](../telemetry) | Optional PostHog and Sentry reporting with a fixed set of measurement fields |
| [Personal Worker](../../worker) | Optional single-owner gateway using Workers AI, with a separate key only for Scribe Live |

## Navigation and state

[MainActivity](../app/src/main/java/app/sesle/MainActivity.kt) owns the **Dictate**, **Library** and **Settings** destinations defined in [Navigation.kt](../app/src/main/java/app/sesle/Navigation.kt). Pages share a scroll container and keep separate offsets. Selecting the current tab scrolls it to the top. Android Back returns from a secondary page to Dictate. During an active session it cancels dictation.

- **Dictate** offers the offline demo, **Connect Groq** for a single-key setup and **Advanced** for alternative speech providers. Cloudflare Direct uses an account-scoped token. Cloudflare Worker uses an address and a separate secret. Once the selected account and microphone are ready, the recorder appears. On compact displays or at large font sizes it scrolls with the page when space is limited.
- **Library** loads encrypted journal data asynchronously. [JournalScreens](../app/src/main/java/app/sesle/JournalScreens.kt) discards responses for superseded requests and inactive pages. History and Notes keep separate in-memory search filters and page sizes. The page and selected section can be restored from the activity state bundle. The bundle contains no note, query or transcript content.
- **Settings** groups dictation, writing tools, connections and general preferences. [Panels](../app/src/main/java/app/sesle/Panels.kt) owns one child dialog at a time. Its caller supplies the return action. [Sheet.kt](../app/src/main/java/app/sesle/Sheet.kt) handles system bars, cutouts and keyboard insets so the header remains accessible and the body can scroll.

The activity retains the Dictate tab’s recording session and latest result in memory across configuration changes. Leaving the activity during an active Dictate session cancels it, except during a configuration change. The optional bubble runs in a separate Android service and stays hidden in every Sesle input field.

## Speech and writing choices

[ModelPlan](../app/src/main/java/app/sesle/ModelPlan.kt) contains a speech model, OpenRouter options and optional overrides for Smart editing, Compose and Revise. The same plan resolves the UI preview, monthly estimate and recording destination. Automatic roles follow the speech connection. With the standard GPT-OSS preset, Revise selects 120B while the other roles keep 20B. A Worker must have reported 120B support during verification. `separateWriter` selects a text client whenever the effective model or service differs from the speech adapter’s built-in editor, including an automatic 120B revision. An explicit selection persists until the user relinks that role or resets the writing models. [AdvancedModels](../app/src/main/java/app/sesle/AdvancedModels.kt) previews the destination and estimated cost before saving.

- [WritingRoute](../speech/src/main/kotlin/app/sesle/speech/WritingRoute.kt) identifies a provider and text model. A writing-only connection can verify a credential without changing the microphone destination. Direct [Claude](../speech/src/main/kotlin/app/sesle/speech/Claude.kt) uses Anthropic’s Messages API. Claude through OpenRouter uses OpenRouter’s chat interface and credential.
- [MonthlyCost](../app/src/main/java/app/sesle/MonthlyCost.kt) combines a fixed daily workload with local rates for exact provider and model pairs. It tracks the shared Workers AI allowance separately from Scribe, preserves known costs for unpriced custom IDs and makes no network requests. [Calculation and sources](../../docs/models.md#how-the-monthly-estimate-works).
- [Cloudflare Direct](../speech/src/main/kotlin/app/sesle/speech/Cloudflare.kt) stores the account ID and API token together under a distinct Keystore-backed slot. It accepts only an account-scoped catalog lookup, Whisper Turbo inference and GPT-OSS Responses on the fixed API host.
- [Worker v2](../../docs/cloudflare.md#worker-protocol-v2) retains the 20B default in `editor` and adds an `editors` array. A legacy v2 manifest without that array supports only 20B. The Android client checks 120B availability before sending text. The updated Worker rejects unsupported editor IDs before inference.

## Ordinary dictation

1. A tap or deliberate hold starts recording. [DictationService](../app/src/main/java/app/sesle/DictationService.kt) captures an editor identity and selection for the bubble. App-group resolution runs locally. The Dictate tab uses the Other style.
2. [Dictation](../app/src/main/java/app/sesle/Dictation.kt) snapshots the model plan, relevant credential versions, Worker address, language, editing preference and style. [SpeechSession](../speech/src/main/kotlin/app/sesle/speech/SpeechSession.kt) fixes the audio destination at construction. After capture, the app selects the writer for the final mode. A separate writer receives its own credential and text only. Submission seals the selection.
3. A background thread captures mono PCM16 at 16 kHz. Standard mode submits a WAV after recording ends. Live streams PCM frames during capture and waits for the final transcription. The app warns after four minutes and stops at five. Cancellation closes outstanding calls and invalidates stale callbacks.
4. With editing enabled, the selected editor receives the transcript and cleanup instructions in a second request. `SpokenCleanup`, `EditGuard` and `StyleRules` handle explicit corrections, protected text, figures, selected negations and formatting. A rejected revision keeps the original. An editing failure can flag the raw transcript for manual review.
5. [Lexicon](../app/src/main/java/app/sesle/Lexicon.kt) applies local replacements to eligible results after online processing. It matches whole phrases, longest first, without recursively expanding replacements. The app queues a journal update independently of insertion.
6. Dictate offers review, copy, save and share. The note editor applies the result to a local draft. For external apps, the bubble checks the input session, app, window, field and selection again. Bubble insertion requires the original collapsed cursor and a result suitable for insertion. Android’s asynchronous `commitText` cannot confirm that the editor displayed the text. Sesle offers temporary copy and never retries insertion automatically.

## Compose and spoken revisions

The recorder shares microphone capture and transcription with ordinary dictation. The home dock selects the mode before recording. The note editor starts Compose from **✦**. The bubble can switch a tap recording to Compose once, before Stop. The switch clears the automatic insertion target. A synchronized check in `Dictation` prevents a late switch from racing the recording limit.

- [SpeechSession.compose](../speech/src/main/kotlin/app/sesle/speech/SpeechSession.kt) consumes a file transcript or the final committed Live segments. [Compose.kt](../speech/src/main/kotlin/app/sesle/speech/Compose.kt) sends a separate writing prompt and a JSON user message containing the speech and, for revisions, the current versions. This runs independently of Smart editing and bypasses ordinary editing rules, local phrase expansion and journal updates.
- Groq and OpenAI use their chat adapters. OpenRouter accepts inline WAV through the dedicated transcription API and uses a separate chat model for writing. Its routing preference applies only to speech. Direct Claude accepts text blocks. Worker v2 converts Workers AI Responses into a final chat message. Gemini uses a separate response schema. The bounded parser accepts one or two distinct language versions of up to 8,192 UTF-16 units each. Incomplete, refused or malformed responses fail without exposing spoken instructions as a draft.
- [WritingDraft](../app/src/main/java/app/sesle/DraftReview.kt) holds the current pair, selected language and one prior pair for local Undo. Only the current pair accompanies a revision. The speech and writing choices, routing settings, applicable Worker origin and relevant credential versions must still match. Drafts stay out of saved activity state.
- The shared preview requires an explicit action to copy, save or insert. The bubble rechecks the original editor, input session and collapsed cursor before insertion. Moving the cursor can leave Copy available. A new input connection clears the preview. A note insertion checks the original editor and draft.

## Note editor

New notes, existing notes and **Save as note** use the same editor. [NoteVoice](../app/src/main/java/app/sesle/NoteVoice.kt) keeps its microphone controls above the scrollable note. Moving to the background or rotating the device cancels a pending recording. Rotation preserves the draft and selection in memory. The editor ignores callbacks from cancelled recordings and closed dialogs. **Dictate note** uses the configured online speech route and microphone permission without the Accessibility service. The draft and selection remain local. Only the new audio and its optional Smart editing request enter the speech pipeline.

[NoteInsertion](../app/src/main/java/app/sesle/NoteInsertion.kt) captures the field, draft and selection before recording. **Stop and insert** inserts at the original cursor or replaces the selected range. If the field or draft changed in the meantime, the insertion is rejected. Each recording can update the same draft. Cancellation preserves it. The editor writes the note only on **Save**. Completed ordinary note dictations respect the aggregate counting preference and skip History, independently of whether the user saves the note.

## Local persistence and upgrades

Provider credentials are encrypted with AES-GCM using Android Keystore. [Preferences](../app/src/main/java/app/sesle/Preferences.kt) preserves the original Groq and Worker credential slots. Each provider has a separate slot shared across its roles. Anthropic and OpenRouter keys use provider-specific authenticated data. A Worker token is bound to its exact HTTPS origin. Older Worker connections require a v2 model check before recording. Removing a credential leaves explicit writing choices disconnected, avoiding silent redirection of transcripts or drafts. [SecretStore](../app/src/main/java/app/sesle/SecretStore.kt) uses a separate Keystore alias per collection and writes encrypted files in the app’s no-backup directory.

[Journal](../app/src/main/java/app/sesle/Journal.kt) serializes changes from the activity and service. A new journal starts with history and aggregate counting enabled. Existing flags survive upgrades, including the off value saved by 0.5.1 when only notes or counters changed. The old format cannot distinguish that default from an explicit opt-out. History accepts up to 30 results of 8,192 characters each and prunes entries at seven days on journal access. Notes have independent IDs and retention.

Android grants Accessibility access to a component. After an upgrade from 0.5.x, the renamed `DictationService` may need fresh authorization. On an in-place upgrade with the same signing certificate, check **Settings → Dictation bubble** and **Library → History**. Keep the same application ID and signing identity to preserve access to existing private data.

## Optional document sync

The Android Storage Access Framework grants persistent read and write access to one selected document. [DocumentSync](../app/src/main/java/app/sesle/DocumentSync.kt) needs no broad storage permission or Drive API token. The encrypted document contains saved notes, dictionary entries, snippets and sync metadata. The separate plaintext JSON transfer excludes notes.

[SyncCipher](../app/src/main/java/app/sesle/SyncCipher.kt) uses AES-256-GCM and authenticates the versioned header. Each write generates a fresh 16-byte salt and 12-byte nonce. PBKDF2-HMAC-SHA256 derives the key using 600,000 iterations. The device stores the document reference, password and last shared snapshot inside the Keystore-protected local store.

Version 2 changes the payload inside the existing encrypted envelope. [SyncRevision](../app/src/main/java/app/sesle/SyncRevision.kt) tracks a generation number and random revision IDs. The file keeps up to 512 recent revisions and 4,096 deletion markers. A note marker uses its ID. A phrase marker uses a fingerprint. Neither stores deleted text.

- A linked device must recognize the last shared revision in the file’s history. An earlier snapshot, a divergent branch or insufficient history stops the merge. Every previously shared entry missing from the file needs a matching deletion marker newer than the shared revision.
- A device with a version 1 link requires all entries in its last snapshot to remain present and unchanged in the file. The next successful sync upgrades a legacy file. A new link merges without a prior snapshot. Older clients cannot read version 2.
- [SyncLibrary](../app/src/main/java/app/sesle/SyncLibrary.kt) merges the current device and document against the last shared snapshot. Divergent note edits preserve both texts. A deletion propagates when the other version is unchanged. Conflicting phrase names block the write.

Before applying changes to a linked library the client saves a fingerprint of its current local entries in encrypted device storage. If a write is interrupted and the user edits the local copy, the next retry stops when both copies have diverged. A successful sync clears this fingerprint.

The client checks the remote file again before replacement and verifies the written bytes before advancing the local snapshot. These checks cannot make a file provider’s writes atomic across devices. Cloud visibility can lag. [Sync sequentially, keep separate backups and preserve conflicting copies](features.md#sync-between-two-android-devices).

## Extending the project

Add a speech model in [Model.kt](../speech/src/main/kotlin/app/sesle/speech/Model.kt) and a `SpeechProvider` adapter in the `SpeechSession` dispatch. For text, update `validWritingRoute`, `writer`, `Provider.writers`, display labels and dated rates. A new provider also needs an origin and authentication strategy in `HttpTransport`, a separate credential slot with authenticated context, UI disclosures and translations. Test verification, speech hints, cross-provider credential isolation, cancellation, incomplete responses, price estimates and disconnected roles. Update the [privacy policy](../PRIVACY.md) and [provider list](../README.md#providers-and-costs).

`SpokenLanguage` is independent of the Android locale. Check every provider and the [Worker allowlist](../../docs/cloudflare.md#language-hints) when adding hints. Android 13’s LocaleManager controls the interface. Update all six resource sets and run `python3 .github/check-translations.py`.

## Verification boundaries

JVM tests use fixture responses, in-memory WAV data and simulated WebSockets. Robolectric tests exercise navigation, insets, list state and a simulated editor. Node tests stub the Worker’s upstream calls. An offline `workerd` test exercises the manifest, both writers, file models and a simulated Live connection. Use the [phone test guide](testing.md) to check microphone behavior, app-specific editors and vendor permissions. These automated tests cannot establish provider accuracy, latency, billing, retention or concurrent capacity.
