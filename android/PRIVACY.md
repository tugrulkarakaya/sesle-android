# Sesle privacy policy

Android 0.14.3 (25) · `app.sesle`

Sesle turns speech into text through the provider you choose. The built-in demo uses a sample sentence and makes no recording or network request. Real dictation requires internet access. Sesle has no account system, advertising or developer-operated relay for dictation or writing.

**Two defaults matter for ordinary dictation.** Smart editing sends the transcript for a second processing step. History saves recent text from Dictate and the bubble on this device. You can change these independently in **Settings → Smart editing** and **Library → History**. [Compose](#compose-and-revise) always uses online drafting and skips History.

## Recording and online processing

With microphone permission, recording starts when you use the microphone, **Start composing**, **Revise**, or the bubble’s tap or hold controls. Sesle buffers audio in memory and saves no audio files. Standard models receive audio when you stop or reach the five-minute limit. Live streams during recording. Cancelling cannot recall data already sent.

**Check each destination in Settings → Models & cost.** The default Groq setup uses Whisper Turbo for speech and GPT-OSS 20B for writing. Each writing step follows the chosen speech service until you select a different model for that step. Changing speech providers leaves explicit writing choices in place.

| Step | Data sent | Who receives it |
|---|---|---|
| Speech recognition | New audio and any language hint | Groq, OpenAI, Gemini, OpenRouter, Cloudflare Direct or your Worker, according to your selection |
| Smart editing, when on | Transcript and cleanup instructions, including style | The service selected for Smart editing |
| Compose | Transcribed directions and drafting instructions | The service selected for Compose |
| Revise | New transcribed directions and current draft versions | The service selected for Revise, which may differ from Compose |

Each writing service receives text. Direct options are Groq, OpenAI, Gemini, Cloudflare Direct and Anthropic (Claude). A separate writing provider receives no audio. OpenRouter forwards each request to a provider serving that model. Its routing and fallback settings can change the underlying provider. When you use a personal Cloudflare Worker, Workers AI handles Whisper and GPT-OSS requests. Scribe sends audio to ElevenLabs through Cloudflare, including during a Live session.

**Cloudflare Direct.** Sesle stores the Cloudflare account ID and Workers AI token together encrypted with Android Keystore, separately from your personal Worker credentials. It sends them only to `api.cloudflare.com` for catalog checks and the tasks you select. The account ID is in the URL and the token is in the authorization header. No personal Worker is involved. [Cloudflare's data policies](https://developers.cloudflare.com/workers-ai/platform/data-usage/) apply.

Requests identify the model. Providers may see network and usage information such as IP addresses, request times and billable usage. Your account settings and provider policies apply. Sesle does not switch to a different writing service if the selected one is disconnected.

**Dictate note** uses the same speech and Smart editing settings. Sesle sends your new speech and, if Smart editing is on, its transcript for editing. The existing note, selected text and cursor position stay out of these requests. **Stop and insert** updates the draft locally. **Cancel** leaves the draft unchanged. Live audio already sent remains subject to the provider’s policies.

Dictionary and snippet rules run locally after online processing for ordinary dictation. Sesle does not send your saved lists to speech providers. A phrase you say aloud can still appear in the audio and transcript. The final text saved to history can include expanded snippets.

## Compose and Revise

When you choose **Compose**, the editor receives the full transcript of that recording, including speech before you tapped **✦** in the bubble. This second request runs even with Smart editing off and may cost extra. **Revise** sends the new spoken instructions and the current draft, including both language versions when present. A new draft starts without the previous versions. Existing note and destination field text stay out of these requests.

Sesle holds the current draft in memory. After a revision it also keeps the previous version or pair locally for one **Undo**. Undo makes no network request. On the home screen, switching tabs or modes can leave a draft available. Close it to discard it. Changing the model, replacing the key or switching Worker addresses prevents revising the draft through the new connection.

Compose skips History, word and time totals, dictionary replacements and snippet expansion. Review the text before **Insert** or **Copy**. Sesle never inserts a Compose result automatically. **Copy both** places both versions on the system clipboard. If you save a draft as a note, normal note retention and any file sync you initiate apply.

## API keys and settings

**Settings → API keys** lets you review and remove connections. Steps using the same provider share one saved credential. Replacing that credential affects each of those steps. Removing it leaves dependent steps disconnected until you reconnect or choose another model. Sesle encrypts saved API keys and Worker tokens with AES-GCM using a key held in Android Keystore. It decrypts them to authenticate requests. Verification sends the credential without audio. Direct connections authenticate with the selected provider. A Worker connection sends the access token to the HTTPS origin you enter. The supplied Worker uses its Workers AI binding and a separate ElevenLabs key for Live. Use only a Worker you control. Traffic uses HTTPS or secure WebSockets.

The device retains preferences such as the Worker address, model IDs for each role, OpenRouter routing choice, language, bubble and style choices. Sesle excludes shared preferences from Android backup and device transfer. Removing a connection locally does not revoke the credential with the provider. Revoke a key in the provider account or rotate your Worker token separately.

**The monthly estimate runs on your phone.** It uses saved model choices, published rates and a fixed example workload. It reads no transcripts, recording history or provider balance. OpenRouter verification may separately check key permissions and remaining budget. Opening a pricing or setup link visits the linked website in your browser.

## Dictation bubble and Accessibility

The **Dictate** tab and the note editor work without Accessibility access. The optional bubble needs this permission to appear and insert text in other apps. It stays hidden in every field inside Sesle. Android Accessibility can allow access to screen content.

Sesle uses the active app identifier, input type, keyboard bounds, window and cursor information to position the bubble, choose a style and check where to insert text. App icon and email-handler checks run locally. Sesle stores the package names you exclude and the end time of a temporary pause on your device. It does not send screen contents, app identifiers or existing field text to AI services.

The bubble hides in password and numeric fields and in certain banking apps. It cannot identify every sensitive field, app or banking website. Review the destination before copying or inserting text. Sesle never presses Send. Other apps and the Android clipboard may retain text you insert, copy or share.

Disable the bubble in **Settings → Dictation bubble** or revoke the service in Android Accessibility settings. When upgrading from 0.5.x, Android may require you to enable the renamed service again.

## Local texts and usage totals

Sesle keeps saved notes, history, dictionary entries, snippets and aggregate counters encrypted in private storage excluded from automatic backup.

| Data | Retention and controls |
|---|---|
| Current result | Dictate can retain the original and edited text and processing time in session memory until replaced, deleted or the session ends. The bubble briefly holds a result for copying. Deleting the current result leaves saved notes and history intact. |
| History | Up to 30 final texts of at most 8,192 characters each from Dictate and the bubble, including bubble results when insertion fails. Dictation in the note editor creates no History entry. Entries seven days old or older expire on the next journal access. |
| Notes | **Save as note** opens a draft. Tap **Save** to store a new note or update an existing one. Saved notes remain until you edit or delete them, clear app storage, uninstall, or apply a deletion through file sync. Clearing history leaves notes intact. |
| Dictionary and snippets | Manage these under **Settings → Dictionary** and **Settings → Snippets**. You can add, edit, delete, import, export or sync them. |
| Word and recording time totals | Counting starts on and includes completed note dictations even if you discard the draft. **Library → History → Dictation stats** lets you pause counting or reset totals independently of history. |

**History starts on** for new installations and devices without saved journal data. Updates respect any stored setting. Version 0.5.1 could store the former default of off when only notes or counters were saved. Sesle cannot distinguish that value from an explicit opt-out. To start saving future results, choose **Library → History → Enable history**.

To stop saving transcripts and remove existing history, choose **Library → History → Manage history → Turn off and clear**. **Clear history** deletes existing entries while leaving future recording of results enabled.

## Device transfer

Device transfer is optional and independent of file sync. You can share notes, dictionary entries, snippets, model and writing settings, and provider credentials. All categories start off. Recordings, meetings, history, permissions, analytics settings and sync credentials are excluded. An exported note or snippet can itself contain sensitive text.

The operating system shares an encrypted .seslecopy file with the destination you select. The recipient or share service may keep it. The camera is used only when you choose to scan a transfer QR. Scanning is local. The QR encodes the same code you can type. Treat it as a secret and keep it separate from the file. Copy code places the code on the system clipboard marked as sensitive. Paste code reads clipboard text only when tapped. Forgetting a code in Sesle does not erase clipboard copies.

A four-digit code offers limited protection. Copies containing API keys require a randomly generated 20-character code. Anyone with the file and code can reuse the keys and incur charges. Share keys only between your own trusted devices. Sesle protects the last code locally and allows you to reopen it for 15 minutes or until you replace or forget it. Expired codes are removed on the next lookup. Copies do not expire. Revoke exposed credentials with the provider.

## Files and sync

**JSON export** writes dictionary entries and snippets as plain text to the location you select. The exported file can be read by anyone with access. Delete external copies separately.

**Settings → File sync** is optional. After you choose a writable document, Sesle exchanges saved notes, dictionary entries and snippets, including deletions, when you connect or manually sync. The app encrypts the document with your password before writing it. Credentials, audio, history, counters and preferences are excluded. The file provider can see metadata such as the file name, size and modification time and may retain earlier versions.

The encrypted version 2 document also contains recent revision metadata and up to 4,096 deletion markers. Markers identify a deleted note by ID or a deleted dictionary entry or snippet by a fingerprint. They contain no deleted text. The metadata helps a linked device detect an older or conflicting copy. [Update all devices before syncing](docs/features.md#sync-between-two-android-devices).

Sesle keeps the document reference, password and most recent shared snapshot encrypted on your device. During a sync, Sesle also saves an encrypted fingerprint of the local entries on this device to protect edits after an interrupted write. It clears the fingerprint on success or disconnection. **Disconnect file** removes the local connection and saved password. It leaves the local entries, external file and copies on other devices in place. Delete those separately. The developer cannot recover your password.

## Optional content reports

From a History entry or a generated draft, you can report content to the Sesle team. Reporting sends the selected reason, source screen, app version, and a random report reference. The displayed text is attached only when you choose to include it. Sesle sends no recordings, provider credentials, prompts, or other drafts with a report. Reports help the Sesle team investigate harmful or inappropriate output and improve safeguards.

Reports are sent over HTTPS to the Sesle reporting service on Cloudflare. The service uses the request IP address for rate limiting and does not store it in the report. The report is stored in a private Cloudflare KV namespace with European Union data residency, and expires after 30 days. Contact [sesle@kestrelpulse.com](mailto:sesle@kestrelpulse.com) about a report or to request deletion.

## Daily updates

Google Play installations check eligibility through the Play In-App Updates API. Google Play may process app, device and account information under its terms. Other Android installations check public releases on GitHub. The app independently checks GitHub for signed model data roughly once a day and on request. GitHub sees normal connection metadata such as the IP address and a cache validator. These checks never send provider keys, recordings, transcripts or notes. The app caches release metadata, model data and check times locally. It remembers which release it has announced. With notifications allowed, app update alerts default to on. A tap opens Google Play or asks Android Download Manager to fetch the compatible APK from GitHub into Downloads. Sesle remembers the download ID and release URL locally to check completion and offer a shortcut to Downloads. You confirm installation separately. The file remains in Downloads until you remove it.

## Optional local notifications

On first launch, Sesle requests notification permission. Granting it enables app update alerts, weekly summaries for active weeks with statistics and a one-time setup reminder if a key is missing. Connecting cancels the reminder. The Compose tip is optional. Change these choices in Settings → Notifications. No notification server or push token is used. Notification previews may show dictation duration, word count and the change since last week on your lock screen. They never include transcripts, notes, audio or API keys. The operating system handles pending and delivered notifications. You can also disable notifications in system settings.

With statistics enabled, the encrypted local counters include recent weekly totals and progress up to ten dictations. Reset counts to erase these totals and progress. Local preferences remember notification choices, scheduled times, whether you dismissed the invitation and whether the Compose tip is still relevant. These settings and counts are excluded from file sync.

## Optional usage and diagnostics

Source builds without configured reporting services send no telemetry. Configured services start enabled and can be turned off separately in **Settings → Usage and diagnostics**. PostHog receives usage events and Sentry receives performance traces and handled error reports. These include platform, mode, provider, speech model, writing service, elapsed times and result or error categories. The services can see the network IP address and request metadata.

The reports contain no audio, transcripts, drafts, notes, provider credentials, screenshots or persistent user identifier. Disabling reporting stops future events. It cannot recall data already sent. See the [configuration and data fields](docs/telemetry.md), [PostHog privacy policy](https://posthog.com/privacy) and [Sentry privacy policy](https://sentry.io/privacy/).

## Provider policies and contact

Provider availability, charges, processing locations, retention and use for service improvement can vary by country, plan and account settings. Review the policies for [OpenRouter](https://openrouter.ai/privacy), [Groq](https://console.groq.com/docs/your-data), [OpenAI](https://developers.openai.com/api/docs/guides/your-data), [Google Gemini](https://ai.google.dev/gemini-api/terms), [Anthropic](https://www.anthropic.com/legal/privacy), [Cloudflare Workers AI](https://developers.cloudflare.com/workers-ai/platform/data-usage/) and [ElevenLabs](https://elevenlabs.io/privacy-policy) as applicable. Request access to or deletion of provider records through the relevant account or service.

You can revoke permissions in Android, clear app storage or uninstall Sesle. These actions do not remove external copies. Vocabini publishes Sesle on Google Play. For privacy questions, contact [sesle@kestrelpulse.com](mailto:sesle@kestrelpulse.com). For a security concern, follow the [private reporting instructions](../SECURITY.md). Never send credentials, recordings or private transcripts in support requests.
