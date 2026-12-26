# Sesle 0.6.1 architecture

Sesle has two Gradle modules and an optional Cloudflare Worker. The Android client owns recording, the active editor and personal data. The speech module runs on a plain JVM. It receives the chosen style without receiving the package name, cursor position, accessibility nodes or existing editor text.

| Component | Responsibilities |
|---|---|
| [Android app](../app/src/main/java/app/sesle) | Navigation, recording, permissions, accessibility overlay, Android Keystore, local data and file sync |
| [Speech module](../speech/src/main/kotlin/app/sesle/speech) | Provider catalog, request formatting, authentication, transcription, live segments, editing checks and cancellation |
| [Personal Worker](../worker) | Optional single-owner gateway with fixed upstream routes and separate provider credentials |

## Navigation and state

[MainActivity](../app/src/main/java/app/sesle/MainActivity.kt) owns the **Dictate**, **Library** and **Settings** destinations defined in [Navigation.kt](../app/src/main/java/app/sesle/Navigation.kt). Pages share a scroll container and keep separate offsets. Selecting the current tab scrolls it to the top. Android Back returns from a secondary page to Dictate. During an active session it cancels dictation.

- **Dictate** offers the offline demo and two setup steps. A direct provider choice opens its key form with a default model. Cloudflare requires a model and Worker connection. Once the selected account and microphone are ready, the recorder appears. On compact displays or at large font sizes it scrolls with the page when space is limited.
- **Library** loads encrypted journal data asynchronously. [JournalScreens](../app/src/main/java/app/sesle/JournalScreens.kt) discards responses for superseded requests and inactive pages. History and Notes keep separate in-memory search filters and page sizes. The page and selected section can be restored from the activity state bundle. The bundle contains no note, query or transcript content.
- **Settings** groups dictation, writing tools, connections and general preferences. [Panels](../app/src/main/java/app/sesle/Panels.kt) owns one child dialog at a time. Its caller supplies the return action. [Sheet.kt](../app/src/main/java/app/sesle/Sheet.kt) handles system bars, cutouts and keyboard insets so the header remains accessible and the body can scroll.

The activity retains the recording session and latest result in memory across configuration changes. Leaving the activity during an active session cancels it, except during a configuration change. The optional bubble runs in a separate Android service and owns its own session.

## From microphone to text

1. A tap or deliberate hold starts recording. [DictationService](../app/src/main/java/app/sesle/DictationService.kt) captures an editor identity and selection for the bubble. App-group resolution runs locally. The Dictate tab uses the Other style.
2. [Dictation](../app/src/main/java/app/sesle/Dictation.kt) snapshots the model, language, editing preference and style. A [SpeechSession](../speech/src/main/kotlin/app/sesle/speech/SpeechSession.kt) binds the request to one provider. The Worker token is bound to the configured HTTPS origin.
3. A background thread captures mono PCM16 at 16 kHz. Standard mode submits a WAV after recording ends. Live streams PCM frames during capture and waits for the final transcription. The app warns after four minutes and stops at five. Cancellation closes outstanding calls and invalidates stale callbacks.
4. With editing enabled, a second request asks for a conservative revision. `SpokenCleanup`, `EditGuard` and `StyleRules` handle explicit corrections, protected text, figures, selected negations and formatting. A rejected revision keeps the original. An editing failure can flag the raw transcript for manual review.
5. [Lexicon](../app/src/main/java/app/sesle/Lexicon.kt) applies local replacements to eligible results after online processing. It matches whole phrases, longest first, without recursively expanding replacements. The app queues a journal update independently of insertion.
6. Dictate offers review, copy, save and share. The bubble checks the input session, app, window, field and selection again. Automatic insertion requires the original collapsed cursor and a result suitable for insertion. Android’s asynchronous `commitText` cannot confirm that the editor displayed the text. Sesle offers temporary copy and never retries insertion automatically.

## Local persistence and upgrades

Provider credentials are encrypted with AES-GCM using Android Keystore. [Preferences](../app/src/main/java/app/sesle/Preferences.kt) preserves the original Groq and Worker credential slots. [SecretStore](../app/src/main/java/app/sesle/SecretStore.kt) uses a separate Keystore alias per collection and writes encrypted files in the app’s no-backup directory.

[Journal](../app/src/main/java/app/sesle/Journal.kt) serializes changes from the activity and service. A new journal starts with history and aggregate counting enabled. Existing flags survive upgrades, including the off value saved by 0.5.1 when only notes or counters changed. The old format cannot distinguish that default from an explicit opt-out. History accepts up to 30 results of 8,192 characters each and prunes entries at seven days on journal access. Notes have independent IDs and retention.

Android grants Accessibility access to a component. After an upgrade from 0.5.x, the renamed `DictationService` may need fresh authorization. On an in-place upgrade with the same signing certificate, check **Settings → Dictation bubble** and **Library → History**. Keep the same application ID and signing identity to preserve access to existing private data.

## Optional document sync

The Android Storage Access Framework grants persistent read and write access to one selected document. [DocumentSync](../app/src/main/java/app/sesle/DocumentSync.kt) needs no broad storage permission or Drive API token. Only saved notes, dictionary entries and snippets enter the encrypted document. The separate plaintext JSON transfer excludes notes.

[SyncCipher](../app/src/main/java/app/sesle/SyncCipher.kt) uses AES-256-GCM and authenticates the versioned header. Each write generates a fresh 16-byte salt and 12-byte nonce. PBKDF2-HMAC-SHA256 derives the key using 600,000 iterations. The device stores the document reference, password and last shared snapshot inside the Keystore-protected local store.

A manual sync merges the current device and document against the last shared snapshot. Divergent note edits preserve both texts. A deletion propagates when the other version is unchanged. Conflicting phrase names block the write. The client checks the remote file again before replacement and verifies the written bytes before advancing the local snapshot. A provider may delay cloud visibility and cannot guarantee an atomic cross-device transaction. [Sync sequentially and keep separate backups](features.md#sync-between-two-android-devices).

## Extending the project

Add a model under its provider in [Model.kt](../speech/src/main/kotlin/app/sesle/speech/Model.kt). A new provider also needs an origin and authentication strategy in `HttpTransport`, a `SpeechProvider` adapter, dispatch in `SpeechSession`, an independent credential slot with authenticated context, UI disclosures and translations. Keep errors scoped to the chosen provider. Test verification, automatic and explicit language payloads, credential isolation, cancellation, incomplete results and editing failures. Update the [privacy policy](../PRIVACY.md) and [provider list](../README.md#providers-and-costs).

`SpokenLanguage` is independent of the Android locale. Check every provider and the [Worker allowlist](cloudflare.md#language-hints) when adding hints. Android 13’s LocaleManager controls the interface. Update all six resource sets and run `python3 .github/check-translations.py`.

## Verification boundaries

JVM tests use fixture responses, in-memory WAV data and simulated WebSockets. Robolectric tests exercise navigation, insets, list state and a simulated editor. Node tests stub the Worker’s upstream calls. Use the [phone test guide](testing.md) to check microphone behavior, app-specific editors and vendor permissions. These automated tests cannot establish provider accuracy, latency, billing, retention or concurrent capacity.
