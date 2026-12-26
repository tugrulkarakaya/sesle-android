<p align="center"><img src="docs/sesle.svg" width="80" height="80" alt="Sesle speech bubble"/></p>
<h1 align="center">Sesle</h1>
<p align="center"><strong>Dictate with your own keyboard and your own provider.</strong><br>Android 13 and later · Version 0.6.1 · MIT</p>
<p align="center"><a href="docs/features.md">Features</a> · <a href="docs/testing.md">Phone test guide</a> · <a href="PRIVACY.md">Privacy</a> · <a href="docs/architecture.md">Architecture</a> · <a href="CONTRIBUTING.md">Contributing</a></p>

Speak into the floating microphone in a chat, email or note. Sesle tries to insert the finished text at your cursor. You decide when to send. You can also record in **Dictate**, compare the edited and original text, and save the version you want.

**Try a demo** works offline without a key or microphone. Real dictation uses your internet connection and a provider account. Sesle requires no separate account or subscription. Provider usage may cost money.

## Your first dictation

| 1 · Connect | 2 · Speak | 3 · Review |
|---|---|---|
| <img src="docs/setup.png" width="238" alt="Two setup steps for the provider and microphone"/> | <img src="docs/ready.png" width="238" alt="Dictate with automatic language detection and smart editing"/> | <img src="docs/result.png" width="238" alt="Compare versions and copy, save or share the result"/> |

1. Open **Dictate → Choose provider**. For a simple first run, choose **Groq**, follow the link to create a key, paste it and tap **Verify and save**. Setup selects Whisper Turbo. You can change models later.
2. Tap **Microphone** and allow recording. Tap the coral microphone, wait for **Listening**, then speak. Tap the square to finish. Sesle warns after four minutes and stops at five.
3. If the text changed, switch between **Edited** and **Original**. Review names, numbers and negations. **Copy**, the note button and Share use the version on screen.

**Before recording private material**, check [what each provider receives](PRIVACY.md). New installations save recent transcripts on the device by default. To opt out, open **Library → History → Manage history → Turn off and clear**.

## Write in other apps

Open **Settings → Dictation bubble → Enable bubble**. Read the disclosure. If you agree, choose **Agree and open settings**, then enable **Sesle dictation bubble** in Android Accessibility. This permission is optional for recording in Dictate.

Open a regular text field in another app with your keyboard visible. Try a draft first.

| Gesture | Result |
|---|---|
| Tap, speak, then tap the square | Finish and insert at the original cursor. |
| Hold still until the timer starts, speak, then release | Finish without a second tap. Slide away while holding to cancel. |
| Drag before recording | Move to either edge, pause for ten minutes or hide in this app. |

Keep the cursor still. If you select text or change fields, check the destination before using the temporary **Copy** button. Some editors ignore insertion attempts. Sesle never retries automatically.

Under **Dictation bubble**, use **Bubble appearance** for size, opacity and idle shrinking. **Bubble controls** manages excluded apps and the on-screen keyboard requirement. Turn that requirement off for a physical keyboard. The bubble hides in password and numeric fields and in some banking apps. Banking websites and unlisted apps may go undetected.

If Android blocks the service, see [restricted settings](https://support.google.com/android/answer/12623953). Grant access only to a build you trust.

## Your library and writing preferences

| Find a dictation | Keep a note | Tune the app |
|---|---|---|
| <img src="docs/history.png" width="238" alt="Search History and copy a full result from its row"/> | <img src="docs/notes.png" width="238" alt="Pinned and searchable notes in Library"/> | <img src="docs/settings.png" width="238" alt="Settings for dictation, writing and connections"/> |

- **Library → History** stores up to 30 final texts of at most 8,192 characters each. Seven-day-old entries are removed on the next journal access. Tap a row for details or copy directly. **Dictation stats** lets you pause or reset local word and duration totals independently.
- **Library → Notes** lets you write, search, edit and pin notes. They stay when you clear history.
- **Settings → App language** offers English, Turkish, Spanish, German, French and Portuguese. The initial interface is English. **Spoken language** is independent. Keep **Auto** for mixed speech or choose one of [36 language hints](docs/cloudflare.md#language-hints). Recognition depends on the model.
- **Settings → Smart editing** starts on. The editor is asked to preserve meaning while cleaning up punctuation, hesitation and clear self-corrections. **Writing styles** adjusts capitalization and punctuation for personal, work, email and other apps.
- **Settings → Dictionary** can replace a recurring misspelling such as “Grok” with “Groq”. **Snippets** can expand “my signature” into several lines. Try **Test locally** before dictating. These rules run on your phone, even with smart editing off.

### Optional file sync

Use **Settings → File sync** to share saved notes, dictionary entries and snippets between your devices. Create one encrypted file, then open the same file on the other device with the same password. Use **Sync now** on one device at a time and wait for uploads to finish. Deletions propagate too. Keep a separate backup. [Read the setup and conflict guide](docs/features.md#sync-between-two-android-devices).

The separate JSON export contains only dictionary entries and snippets in **plain text**. Keep that file private.

## Providers and costs

Change models in **Settings → Provider and model**. Manage credentials in **Settings → API keys**. Direct connections need only the selected provider’s key.

| Connection | Speech models | Smart editor | Setup |
|---|---|---|---|
| Groq | Whisper Large V3 Turbo or Large V3 | GPT-OSS 20B | [Groq key](https://console.groq.com/keys) |
| OpenAI | GPT Transcribe or GPT-4o Mini Transcribe (legacy) | GPT-6 Luna | [OpenAI key](https://platform.openai.com/api-keys) |
| Google Gemini | Gemini 3.5 Flash-Lite or 3.8 Flash | Selected Gemini model | [Google AI Studio key](https://aistudio.google.com/apikey) |
| Personal Cloudflare Worker | Groq Whisper, Workers AI Whisper Turbo, ElevenLabs Scribe V3 or V3 Live | Groq GPT-OSS 20B | [Worker guide](docs/cloudflare.md) |

Verification checks credentials without audio. Model access, quotas and billing depend on your account. API billing is separate from ChatGPT subscriptions. [OpenAI lists a retirement date for the legacy Mini model](https://developers.openai.com/api/docs/deprecations/). Use GPT Transcribe for new OpenAI connections.

Standard models receive audio when you stop. Live streams while you speak. Cancelling cannot recall data already sent. Smart editing sends the transcript in a second request and may incur an additional charge. Sesle saves no audio files.

## Upgrading from 0.5.x

Install over the existing app using the same package and signing certificate. Uninstalling erases private app data, including keys and notes.

- **Missing bubble?** The Accessibility service was renamed in 0.6.0. Android may require you to enable **Sesle dictation bubble** again through **Settings → Dictation bubble**.
- **Missing history?** Updates preserve the saved setting. Version 0.5.1 could store the previous default of off even when only notes or counters were saved. Choose **Library → History → Enable history** to keep future results.
- **Using an older Worker?** [Update it separately](docs/cloudflare.md#update-an-existing-worker) for longer recordings and the current language hints.

## Build and test

Use JDK 17, Android SDK Platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME` or open the directory containing `settings.gradle` in Android Studio. The first build downloads dependencies. No provider secrets are required for tests.

```sh
./gradlew :speech:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows, use `gradlew.bat`. To test the optional Worker, run `node --test worker/test.mjs` with Node.js 22 or later. For an unsigned release bundle, run `./gradlew :app:bundleRelease`. Keep your upload key outside the repository and review the [Play checklist](docs/play-store.md).

The screenshots use sample content. Simulated tests do not establish real microphone quality, provider latency, billing or keyboard compatibility. Follow the [phone test guide](docs/testing.md) before relying on a particular device or provider.

[MIT license](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md) · [Security reporting](SECURITY.md)
