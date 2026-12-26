<p align="center"><img src="docs/sesle.svg" width="80" height="80" alt="Sesle speech bubble"/></p>
<h1 align="center">Sesle</h1>
<p align="center"><strong>Dictate with your own keyboard and your own provider.</strong><br>Android 13 and later · Version 0.10.0 (15) · MIT</p>
<p align="center"><a href="docs/features.md">Features</a> · <a href="docs/testing.md">Phone test guide</a> · <a href="PRIVACY.md">Privacy</a> · <a href="docs/architecture.md">Architecture</a> · <a href="CONTRIBUTING.md">Contributing</a></p>

Dictate into a chat or email with the floating microphone, or use the built-in microphone to write a note in Sesle. **Dictate** keeps your wording and lets you compare the edited and original text. **Compose** turns spoken directions into a draft in one or two languages.

**Try a demo** works offline without a key or microphone. For real dictation, connect one provider or [choose a different model for each step](#providers-and-costs). Sesle requires internet access and your provider credentials. Providers may charge for usage. Sesle has no separate account or subscription.

## Your first dictation

| 1 · Connect | 2 · Speak | 3 · Review |
|---|---|---|
| <img src="docs/setup.png" width="238" alt="Two setup steps for the provider and microphone"/> | <img src="docs/ready.png" width="238" alt="Dictate with automatic language detection and smart editing"/> | <img src="docs/result.png" width="238" alt="Compare versions and copy, save or share the result"/> |

1. Open **Dictate → Connect Groq**. Create a [Groq API key](https://console.groq.com/keys), paste it and tap **Verify and save**. This sets up Whisper Turbo for speech and GPT-OSS 20B for writing. Choose **Advanced** on the same screen to use another speech provider or your own Worker.
2. Tap **Microphone** and allow recording. Tap the coral microphone, wait for **Listening**, then speak. Tap the square to finish. Sesle warns after four minutes and stops at five.
3. If the text changed, switch between **Edited** and **Original**. Review names, numbers and negations. **Copy**, the note button and Share use the version on screen.

**Before recording private material**, check [what each provider receives](PRIVACY.md). New installations keep recent ordinary dictations from the home screen and bubble on the device by default. To opt out, open **Library → History → Manage history → Turn off and clear**.

## Compose a message by voice

| Give directions | Review a draft | Compose from the bubble |
|---|---|---|
| <img src="docs/compose-ready.png" width="238" alt="Compose selected above the microphone"/> | <img src="docs/compose-result.png" width="238" alt="Language tabs, Copy, Save as note and Revise"/> | <img src="docs/overlay-draft.png" width="238" alt="Explicit insertion in another app"/> |

On the **Dictate** tab, choose **Compose** above the microphone. Tap the mic, wait for the timer, describe the message and tap the square to review it. Try saying “Tell my team I might be ten minutes late. Keep it friendly. Write it in English and Spanish.”

- Choose a language to **Copy** or **Save as note**. **Copy both** puts the two versions on the clipboard with a blank line between them.
- Tap **Revise** and say “Make it shorter.” This updates both versions by default. **Undo last revision** restores the previous pair locally. **New draft** starts a separate request.
- In a note, tap **✦ → Start composing**. In another app, tap the bubble to start recording, then tap **✦** once before stopping. Review the draft and tap **Insert** to use the selected version. Sesle never presses Send.

Compose and Revise use their [selected writing models](#providers-and-costs) even when Smart editing is off. The revision service receives the current draft versions with your new instructions. Compose skips History, stats, dictionary replacements and snippets. [Check how drafts are handled](PRIVACY.md#compose-and-revise) or read the [design notes](docs/compose-design.md).

## Dictate a note

| Place the cursor | Speak and stop | Review and save |
|---|---|---|
| <img src="docs/note-ready.png" width="238" alt="New note with the built-in microphone"/> | <img src="docs/note-recording.png" width="238" alt="Stop button beside the volume indicator and timer"/> | <img src="docs/note-result.png" width="238" alt="The words inserted into a draft before saving"/> |

1. Open **Library → Notes → New note**, tap an existing note, or choose **Save as note** on a Dictate or History result.
2. Place the cursor where you want to add text, or select words to replace. Tap **Dictate note**, speak, then tap **Stop and insert**. To leave the draft unchanged, tap **Cancel** during recording.
3. Move to the end and repeat to append another thought. Review the draft and tap **Save** to keep it.

This uses your existing speech and editing choices and microphone permission. Sesle sends the new speech for processing and keeps the existing draft out of the request. Dictating inside a note adds no separate History entry. Completed recordings count toward local stats when counting is on.

## Write in other apps

Open **Settings → Dictation bubble → Enable bubble**. Read the disclosure. If you agree, choose **Agree and open settings**, then enable **Sesle dictation bubble** in Android Accessibility. Dictate and the note editor work without Accessibility access. The bubble stays hidden in every Sesle field.

Open a regular text field in another app with your keyboard visible. Try a draft first.

| Gesture | Result |
|---|---|
| Tap, speak, then tap the square | Finish and insert at the original cursor. |
| Tap to start, tap **✦** during recording, then tap the square | Review a Compose draft. Insertion requires a separate tap. |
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

**Update all devices to 0.7.1 or later before syncing.** The next successful sync upgrades older files to version 2. Earlier apps cannot open the upgraded file.

Use **Settings → File sync** to share saved notes, dictionary entries and snippets between your devices. Create one encrypted file, then open it on the other device with the same password. Use **Sync now** on one device at a time and wait for uploads to finish. Deletions propagate too. Keep a separate backup.

If Sesle cannot verify the file against the last sync, preserve both copies. [Check the recovery steps](docs/features.md#sync-between-two-android-devices) before trying again.

The separate JSON export contains only dictionary entries and snippets in **plain text**. Keep that file private.

## Providers and costs

| One key to start | One provider for every step | Mix providers by task |
|:---:|:---:|:---:|
| <img src="docs/key.png" width="238" alt="Connect Groq with one API key"/> | <img src="docs/models-cloudflare.png" width="238" alt="Speech and writing models on one Cloudflare Worker"/> | <img src="docs/models-mixed.png" width="238" alt="Monthly estimate and a separate model for each writing task"/> |

Open **Settings → Models & cost**. Tap **Speech recognition**, **Smart editing**, **Compose** or **Revise** to change one step. Writing follows the speech provider’s default until you select a model for that step. Explicit choices stay in place when you change speech providers. **Use speech default** relinks one role. **Reset writing models** relinks all three and keeps your keys.

| Connection | Speech recognition | Writing choices | Setup |
|---|---|---|---|
| Groq | Whisper Large V3 Turbo or Large V3 | GPT-OSS 20B or 120B | [Groq key](https://console.groq.com/keys) |
| OpenRouter | Whisper Large V3 Turbo or Large V3 | GPT-OSS 20B or 120B, GPT-6 Luna, Claude Haiku 5.5, Claude Sonnet 5.6 or custom chat ID | [OpenRouter key](https://openrouter.ai/settings/keys) |
| OpenAI | GPT Transcribe | GPT-6 Luna | [OpenAI key](https://platform.openai.com/api-keys) |
| Anthropic | Writing only | Claude Haiku 5.5 or Sonnet 5.6 | [Claude API key](https://console.anthropic.com/settings/keys) |
| Google Gemini | Gemini 3.5 Flash-Lite or 3.8 Flash | Either Gemini model | [Google AI Studio key](https://aistudio.google.com/apikey) |
| Cloudflare Direct | Whisper Turbo | GPT-OSS 20B or 120B | [Account ID and Workers AI API token](docs/cloudflare.md#cloudflare-direct) |
| Personal Cloudflare Worker | Workers AI Whisper Turbo, ElevenLabs Scribe V3 or V3 Live | Workers AI GPT-OSS 20B or 120B | [Worker guide](docs/cloudflare.md) |

**Cloudflare Direct** only needs an Account ID and Workers AI API token. Existing **Cloudflare Worker** connections keep their own URL, access token and model selections. For example, keep Groq for speech and assign **Compose → Claude** to use your Anthropic key for drafts. To use Whisper and Claude with one key, choose OpenRouter for both. Review the services receiving audio and text before recording. **Settings → API keys** shows which steps share a credential. Verification sends no audio.

**Tap the monthly estimate** to see the assumptions. The example uses 30 minutes of speech a day for 30 days. With Smart editing on, the default Groq setup works out to about $0.90 at the [published rates and example token counts](docs/models.md#how-the-monthly-estimate-works). The calculation runs locally. Actual charges depend on length, model, routing and quota. Custom models with unknown rates are excluded from the subtotal.

Standard models receive audio when you stop. Live streams while you speak. Cancelling cannot recall data already sent. Each recording can include a separate writing request. Sesle saves no audio files.

## Upgrading Sesle

Install over the existing app using the same package and signing certificate. Uninstalling erases private app data, including keys and notes.

- **Missing bubble?** The Accessibility service was renamed in 0.6.0. Android may require you to enable **Sesle dictation bubble** again through **Settings → Dictation bubble**.
- **Missing history?** Updates preserve the saved setting. Version 0.5.1 could store the previous default of off even when only notes or counters were saved. Choose **Library → History → Enable history** to keep future results.
- **Using a Worker?** Existing v2 deployments keep working with GPT-OSS 20B. To enable 120B, [update the same Worker](docs/cloudflare.md#update-an-existing-worker) and verify again with the existing URL and token. A v1 deployment needs an upgrade and a new speech model selection.
- **Using OpenAI Mini Transcribe?** Existing selections move to GPT Transcribe with the same OpenAI key. Check [current prices](docs/models.md) before recording.

## Build and test

Use JDK 17, Android SDK Platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME` or open the directory containing `settings.gradle` in Android Studio. The first build downloads dependencies. No provider secrets are required for tests.

```sh
./gradlew :speech:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows, use `gradlew.bat`. To test the optional Worker, run `node --test worker/test.mjs` with Node.js 22 or later. For an unsigned release bundle, run `./gradlew :app:bundleRelease`. Keep your upload key outside the repository and review the [Play checklist](docs/play-store.md).

The screenshots use sample content. Simulated tests do not establish real microphone quality, provider latency, billing or keyboard compatibility. Follow the [phone test guide](docs/testing.md) before relying on a particular device or provider.

[MIT license](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md) · [Security reporting](SECURITY.md)
