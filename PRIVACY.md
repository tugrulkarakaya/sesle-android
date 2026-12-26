# Sesle privacy policy

Android 0.6.0 · `app.sesle`

Sesle turns speech into text through the provider you choose. The built-in demo uses a sample sentence and makes no recording or network request. Real dictation requires internet access. Sesle has no account system, advertising, remote analytics or developer-operated relay.

**Two defaults matter before you record.** Smart editing sends the transcript for a second processing step. History saves recent text on this device. You can change these independently in **Settings → Smart editing** and **Library → History**.

## Recording and online processing

With microphone permission, recording starts when you tap the microphone or press and hold the bubble. Sesle buffers audio in memory and saves no audio files. Standard models receive audio when you stop or reach the five-minute limit. Live streams during recording. Cancelling cannot recall data already sent.

| Connection | Who processes audio | Who receives text for smart editing |
|---|---|---|
| Direct | Your choice of Groq, OpenAI or Google Gemini | The same provider |
| Your Cloudflare Worker | Cloudflare and your selected service, which can be Groq, Workers AI or ElevenLabs | Groq through your Worker |

Requests identify the model and may include a language hint. Smart editing sends the transcript and writing instructions in a second request. Providers may see network and usage information such as IP addresses, request times and billable usage. Sesle does not automatically switch providers after an error.

Dictionary and snippet rules run locally after online processing. Sesle does not send your saved lists to speech providers. A phrase you say aloud can still appear in the audio and transcript. The final text saved to history can include expanded snippets.

## API keys and settings

**Settings → API keys** lets you review and remove connections. Sesle encrypts saved API keys and Worker tokens with AES-GCM using a key held in Android Keystore. It decrypts them to authenticate requests. Verification sends the credential without audio. Direct connections authenticate with the selected provider. A Worker connection sends the access token to the HTTPS origin you enter. The supplied Worker uses its own provider credentials. Use only a Worker you control. Traffic uses HTTPS or secure WebSockets.

The device retains preferences such as the Worker address, model, language, bubble and style choices. Sesle excludes shared preferences from Android backup and device transfer. Removing a connection locally does not revoke the credential with the provider. Revoke a key in the provider account or rotate your Worker token separately.

## Dictation bubble and Accessibility

The **Dictate** tab works without Accessibility access. The optional bubble needs this permission to appear and insert text in other apps. Android Accessibility can allow access to screen content.

Sesle uses the active app identifier, input type, keyboard bounds, window and cursor information to position the bubble, choose a style and check where to insert text. App icon and email-handler checks run locally. Sesle stores the package names you exclude and the end time of a temporary pause on your device. It does not send screen contents, app identifiers or existing field text to AI services.

The bubble hides in password and numeric fields and in certain banking apps. It cannot identify every sensitive field, app or banking website. Review the destination before copying or inserting text. Sesle never presses Send. Other apps and the Android clipboard may retain text you insert, copy or share.

Disable the bubble in **Settings → Dictation bubble** or revoke the service in Android Accessibility settings. When upgrading from 0.5.x, Android may require you to enable the renamed service again.

## Local texts and usage totals

Sesle keeps saved notes, history, dictionary entries, snippets and aggregate counters encrypted in private storage excluded from automatic backup.

| Data | Retention and controls |
|---|---|
| Current result | Dictate can retain the original and edited text and processing time in session memory until replaced, deleted or the session ends. The bubble briefly holds a result for copying. Deleting the current result leaves saved notes and history intact. |
| History | Up to 30 final texts of at most 8,192 characters each, including results from the bubble even if insertion fails. Entries seven days old or older are removed on the next journal access, such as opening Library or completing a dictation. |
| Notes | Notes you explicitly save remain until you edit or delete them, clear app storage, uninstall, or apply a deletion through file sync. Clearing history leaves notes intact. |
| Dictionary and snippets | Manage these under **Settings → Dictionary** and **Settings → Snippets**. You can add, edit, delete, import, export or sync them. |
| Word and recording time totals | Counting starts on. **Library → History → Dictation stats** lets you pause counting or reset totals independently of history. |

**History starts on** for new installations and devices without saved journal data. Updates respect any stored setting. Version 0.5.1 could store the former default of off when only notes or counters were saved. Sesle cannot distinguish that value from an explicit opt-out. To start saving future results, choose **Library → History → Enable history**.

To stop saving transcripts and remove existing history, choose **Library → History → Manage history → Turn off and clear**. **Clear history** deletes existing entries while leaving future recording of results enabled.

## Files and sync

**JSON export** writes dictionary entries and snippets as plain text to the location you select. The exported file can be read by anyone with access. Delete external copies separately.

**Settings → File sync** is optional. After you choose a writable document, Sesle exchanges saved notes, dictionary entries and snippets, including deletions, when you connect or manually sync. The app encrypts the document with your password before writing it. Credentials, audio, history, counters and preferences are excluded. The file provider can see metadata such as the file name, size and modification time and may retain earlier versions.

Sesle keeps the document reference, password and most recent shared snapshot encrypted on your device. **Disconnect file** removes the local connection and saved password. It leaves the local entries, external file and copies on other devices in place. Delete those separately. The developer cannot recover your password.

## Provider policies and contact

Provider availability, charges, processing locations, retention and use for service improvement can vary by country, plan and account settings. Review the policies for [Groq](https://console.groq.com/docs/your-data), [OpenAI](https://developers.openai.com/api/docs/guides/your-data), [Google Gemini](https://ai.google.dev/gemini-api/terms), [Cloudflare Workers AI](https://developers.cloudflare.com/workers-ai/platform/data-usage/) and [ElevenLabs](https://elevenlabs.io/privacy-policy) as applicable. Request access to or deletion of provider records through the relevant account or service.

You can revoke permissions in Android, clear app storage or uninstall Sesle. These actions do not remove external copies. For questions, contact the publisher listed for your build or its distributor. For a security concern, follow the [private reporting instructions](SECURITY.md). Never send credentials, recordings or private transcripts in support requests.
