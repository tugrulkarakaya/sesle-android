<p align="center"><img src="docs/play-screenshots/icon-512.png" width="80" height="80" alt="Sesle app icon"/></p>
<h1 align="center">Sesle for Android</h1>
<p align="center"><strong>Speak instead of typing, with the keyboard you already use.</strong><br>Android 13 and later · 0.14.3 (25) · MIT</p>
<p align="center"><a href="#install-sesle">Install</a> · <a href="#your-first-dictation">Get started</a> · <a href="#screenshots">Screenshots</a> · <a href="#technical-details">Technical details</a></p>

Use Sesle to reply to a message, take a note, or turn a few spoken instructions into an email draft. You can start in Sesle and turn on the floating microphone when you want to dictate in other apps.

Sesle is free and open source and will stay that way. The demo works offline with sample text. For live dictation, connect your own speech provider. Your provider’s quotas and charges apply.

[All platforms](../README.md) · [Build from source](#build-and-test)

## Install Sesle

1. Download and open the APK on a phone running Android 13 or later. [Download Sesle 0.14.3 (25)](https://github.com/tugrulkarakaya/sesle-android/releases/download/android-v0.14.3/Sesle-0.14.3-25.apk) · [SHA-256](https://github.com/tugrulkarakaya/sesle-android/releases/download/android-v0.14.3/Sesle-0.14.3-25.apk.sha256)
2. If Android prompts for installation permission, tap **Settings** and turn on **Allow from this source** for the browser or file manager that opened the APK. Go back to finish the installation. [Android installation help](https://support.google.com/pixelphone/answer/7391672?hl=en-GB)
3. Open Sesle and tap **Try a demo**. You’ll see what a dictation result looks like before connecting a provider.

> [!IMPORTANT]
> If you install the APK from GitHub, Android may block the Accessibility switch for the floating microphone. If you see **Restricted setting**, follow the [steps to allow Accessibility for the GitHub APK](#allow-accessibility-for-the-github-apk). Dictation and notes inside Sesle use microphone permission alone.

<details>
<summary>Updating an earlier installation</summary>

Open **Settings → Updates → Check now**. Sesle also checks daily when Android allows it to run. A newer release appears in Settings. When a successful check finds no newer version, the panel shows **Sesle is up to date.** Starting with 0.14.1, tap **Download APK** or the update notification to save the compatible GitHub APK in Downloads. From 0.14.3, tap the download completion notification to open Downloads. Open the file and confirm **Update** in Android. Google Play installations open Play instead. Google Play manages automatic updates.

Android requires the same package and signing certificate. The GitHub APKs from 0.14.0 through 0.14.3 share a certificate with the sideloaded 0.13.0 test APK. The older GitHub 0.10.0 APK was signed by Google Play, so it cannot be updated in place with this download. Keep a Play-signed installation on its original channel. Uninstalling clears local data, including keys and notes.

Version 0.14.0 compares the installed signature against the older Play certificate. It can therefore show a compatibility warning and a **Release notes** link even for a matching GitHub build. Compare the certificate in the [release notes](https://github.com/tugrulkarakaya/sesle-android/releases/tag/android-v0.14.0) before installing. **Sesle Preview** has a separate package ID.

</details>

## Your first dictation

1. Open **Dictate → Connect Groq**. If you need a key, tap **Get Groq key**, sign in, choose **Create API Key** and copy it. Return to Sesle, paste the key and tap **Verify and save**. Groq offers a limited free plan. You can also select **Use another provider** on the setup screen. [Create a Groq API key](https://console.groq.com/keys)
2. Tap **Microphone** and allow recording. Tap the mic, wait for **Listening**, and say a sentence such as “I’ll be there in ten minutes.” Tap the square to stop.
3. Read the result. If Smart editing changed the text, switch between **Edited** and **Original** to check what changed. Tap **Copy** to paste it elsewhere or **Save as note** to keep it in Sesle.

## Use Sesle day to day

### Write in other apps

To reply directly in a chat or email, open **Settings → Dictation bubble → Enable bubble**. Read the disclosure, tap **Agree and open settings**, and enable **Sesle dictation bubble** in Android Accessibility settings.

Open a text field in another app with your usual keyboard visible. Tap the floating mic, say your reply, and tap the square. Keep the cursor in the original field so Sesle can insert the result there. You can also hold the bubble to record and release to finish. If the field changes or the app ignores insertion, use **Copy** when it appears and paste into the field yourself. Review the reply before sending it.

If the bubble is missing, start by checking that the keyboard is visible and the service is enabled. Under **Dictation bubble**, you can change the bubble’s appearance, hide it in selected apps, or turn off the on-screen keyboard requirement for a physical keyboard. [Bubble troubleshooting](docs/testing.md#dictate-in-another-app)

#### Allow Accessibility for the GitHub APK

If Android shows **Restricted setting** when you try to enable the bubble, use these steps for the APK from this repository.

1. Open **Android Settings → Apps → See all apps → Sesle** to reach the app info page.
2. Tap **⋮** at the top right, choose **Allow restricted settings**, and follow the confirmation prompt.
3. Return to **Sesle → Settings → Dictation bubble → Enable bubble**, then turn on **Sesle dictation bubble** in Android Accessibility.

With a Google Play installation, you can usually go straight to the Accessibility switch. [Android Help on restricted settings](https://support.google.com/android/answer/12623953?hl=en)

### Compose a message by voice

Use **Dictate** when you know what you want to say. Use **Compose** when you want Sesle to write from your instructions. In Compose mode, try saying “Ask Alex if Friday works. Make it friendly. Also write it in Spanish.” You can review both versions, copy one or both, or tap **Revise** and say “Make it shorter.” **Undo last revision** brings back the previous draft.

To do this inside a chat, tap the bubble to start recording, tap **✦** while recording, then stop. Review the draft and choose **Insert** when you’re ready. [Compose from the app, a note, or the bubble](docs/features.md#compose-from-spoken-directions)

### Dictate a note

Open **Library → Notes → New note** or edit an existing note. Put the cursor where you want the words, then tap **Dictate note**. Tap **Stop and insert** to add the text. You can repeat this for each thought and tap **Save** when the note is ready. Select existing words first if you want the next recording to replace them.

### Make it work the way you write

- **Find something you said.** Recent ordinary dictations are saved on your device by default. Open **Library → History** to copy a result or turn it into a note. You can change this in **Manage history**. Use **Notes** for text you want to keep longer.
- **Reuse a phrase.** Under **Settings → Snippets**, save a phrase such as “my signature” and the sign-off you want it to expand into. Use **Dictionary** to fix an often-misheard name. Try your phrases with **Test locally**.
- **Choose a language and style.** **App language** controls the interface. **Spoken language** helps recognition. Use **Auto** if you switch between languages, and choose a writing style under **Smart editing** for personal messages, work, or email.
- **Move your notes to another phone.** Use **Settings → File sync** to share saved notes, dictionary entries and snippets in an encrypted file you choose. [Set up sync between devices](docs/features.md#sync-between-two-android-devices)
- **Report an output.** Open **More options → Report content** in a History entry or a Compose or Revise draft. Choose a reason and decide whether to attach the displayed text. [What a report sends](https://sesle-content-reports.tugrul-karakaya.workers.dev/privacy)

## Move to another device

1. In **Settings → Device transfer → Share a copy**, select notes, dictionary entries, snippets or model and writing settings. **All saved API keys** is a separate opt-in. History stays on the source device.
2. Choose **Get transfer code**, then **Share a copy**. Send the file privately. Use only your own devices for API keys. A four-digit code offers limited protection. Copies with keys use 20 characters.
3. On the receiving device, open the file with Sesle or choose **Settings → Device transfer → Import a shared copy**. Scan the QR on the first screen or enter its code. From 0.14.3 you can use **Copy code** and **Paste code**. Paste reads the clipboard only when tapped. Keep the code separate from the file. Review the additions before importing. Settings and credential changes require a separate choice. Absent keys stay untouched.
4. **Show last transfer code** works for 15 minutes or until a new copy replaces it. Keep the QR and code separate from the file. The file remains usable with its code. Verify any imported Worker connection before use.

**File sync** is a separate two-way merge with a linked, encrypted file. It includes deletions. Keep an independent backup.

## Optional notifications

On first launch, Sesle requests notification permission once. If granted, app update alerts and weekly summaries are enabled and a single setup reminder is scheduled for about 24 hours later if you have no API key. Connecting cancels the reminder. Use **Settings → Notifications** to change these choices or enable the separate Compose tip. Update alerts are enabled by default with Android notification permission. Sesle alerts once per supported release, with no download until you tap. Previous choices survive upgrades. You can decline and still dictate.

Weekly summaries cover the seven days ending Sunday at 19:00 local time. Empty weeks are skipped. A comparison appears only when the preceding week has a positive word count. After ten counted dictations, the Compose tip is scheduled for the following day if you have not used Compose since this version was installed. Completing a Compose request cancels the tip. Pausing statistics stops summaries and tips. Resetting counts clears the weekly totals and progress toward ten. Delivery timing depends on system settings and power management.

## Screenshots

<p align="center"><img src="docs/play-screenshots/feature-1024x500.png" width="720" alt="Sesle. Type by voice. Two speech bubbles with a sound wave and lines of text."/></p>

<table>
  <tr>
    <td><img src="docs/play-screenshots/01-floating-dot.png" width="170" alt="The Sesle bubble beside a reply field"/></td>
    <td><img src="docs/play-screenshots/02-keyboard.png" width="170" alt="The Sesle recording controls above an Android keyboard"/></td>
    <td><img src="docs/play-screenshots/03-dictation.png" width="170" alt="A dictated message with Edited and Original tabs"/></td>
    <td><img src="docs/play-screenshots/04-languages.png" width="170" alt="A draft with English and Spanish versions"/></td>
  </tr>
  <tr>
    <td><img src="docs/play-screenshots/05-revise.png" width="170" alt="A revised draft with Insert, Copy and Undo controls"/></td>
    <td><img src="docs/play-screenshots/06-style.png" width="170" alt="Writing styles for personal messages, work and email"/></td>
    <td><img src="docs/play-screenshots/07-snippets.png" width="170" alt="A spoken phrase expands into a saved signature"/></td>
    <td><img src="docs/play-screenshots/08-models-0.10.0.png" width="170" alt="Models and cost settings with separate Cloudflare Direct and Cloudflare Worker choices"/></td>
  </tr>
</table>

The Google Play visuals use AI-generated artwork and sample content.

## Technical details

### From audio to text

1. **Capture.** The Android app records mono 16 kHz PCM and buffers it in memory. Standard mode sends a WAV to the selected speech provider after you stop. Live mode streams audio during recording. Recordings are limited to five minutes.
2. **Process.** The Kotlin/JVM speech module handles provider authentication, transcription, and writing requests. Smart editing sends the transcript to the chosen editor. For ordinary dictation, Sesle applies dictionary and snippet rules on-device after the online steps. Compose uses a separate writing request. Revise includes the current draft versions with the new instructions.
3. **Insert.** The optional Android Accessibility service shows the overlay and checks the original editor and cursor before attempting insertion through the active input connection. Compose waits for you to choose **Insert**. The app’s own recorder and note editor use microphone permission alone.

The [Android app](app/src/main/java/app/sesle) owns the recorder, overlay, interface, and local storage. The [speech module](speech/src/main/kotlin/app/sesle/speech) owns provider adapters, network requests, cancellation, and response validation. [Architecture](docs/architecture.md) · [Compose design](docs/compose-design.md)

### Providers and costs

One connection can handle the whole workflow. **Connect Groq** defaults to Whisper Turbo for speech, GPT-OSS 20B for Smart editing and Compose, and GPT-OSS 120B for Revise. Tap the **Models & cost** card on Dictate or open the same screen in Settings. There, you can choose separate models for speech recognition, Smart editing, Compose, and Revise. For example, keep Groq for audio and use Claude for drafts. A separate writing service receives text and instructions.

| Connection | Tasks |
|---|---|
| Groq, OpenAI, Gemini, OpenRouter | Speech recognition and writing |
| Anthropic | Writing alongside a speech provider |
| Cloudflare Direct | Workers AI speech and writing via your account ID and Workers AI token |
| Personal Cloudflare Worker | Workers AI speech and writing via your Worker URL and access token, with optional ElevenLabs Scribe |

Tap **Estimated monthly cost** to see a local example based on model rates and a sample workload. Your account’s usage, plan, and provider routing determine the bill. [Model options and cost estimates](../docs/models.md) · [Cloudflare setup](../docs/cloudflare.md)

### Data and reporting

Source builds send no telemetry unless you [configure PostHog or Sentry](#optional-posthog-and-sentry-setup).

- **Local data.** Android Keystore protects keys used to encrypt provider credentials and private app data. History keeps up to 30 ordinary dictations and removes entries at least seven days old on journal access. Optional file sync uses an encrypted document for notes, dictionary entries, and snippets.
- **Provider data.** The speech provider receives audio and any language hint. Writing providers receive the transcript or draft instructions, including the draft when you revise it. Accessibility field context stays on your phone. [Privacy policy](PRIVACY.md)
- **Content reports.** The distributed build submits reports to a separate Cloudflare endpoint over HTTPS. It stores them in a private KV namespace for 30 days. Attaching a text excerpt is optional. To enable reporting in a self-built copy, set `sesleContentReportUrl` to the HTTPS report endpoint you operate. [Reporting service at `v0.10.0`](https://github.com/tugrulkarakaya/sesle-android/tree/v0.10.0/worker/content-reports)

### Build and test

The GitHub 0.14.3 APK includes PostHog and Sentry public ingestion identifiers. Both services default to on and can be disabled independently under **Settings → Usage and diagnostics**. Building from source without configuration leaves both services disabled. To install a separate test copy alongside a differently signed installation, add `-PsesleSideBySide=true` when building. **Sesle Preview** uses its own app ID, permissions, keys and local storage. Use only one dictation bubble at a time.

Use JDK 17, Android SDK Platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME` or open the `android/` folder in Android Studio. Run the commands below from the repository root.

```sh
cd android
./gradlew :speech:test :telemetry:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows, use `gradlew.bat`. From the repository root with Node.js 22 or later, run `node --test worker/test.mjs worker/content-reports/test.mjs` to test both Workers. The unit tests use fixtures. Check microphone quality, keyboard behavior, and live provider access on a phone. [Device test guide](docs/testing.md) · [Build 25 release notes](https://github.com/tugrulkarakaya/sesle-android/releases/tag/android-v0.14.3)

### Optional PostHog and Sentry setup

**Skip this section to build without telemetry.** You can enable either service independently. Each service sends data to your own project. Speech provider keys are configured separately in the app.

1. Copy [telemetry.properties.example](telemetry.properties.example) to **`telemetry.properties`** next to `settings.gradle` inside `android/`. If the local file exists, edit it in place.
2. In **PostHog Cloud → Project settings**, copy the public project token starting with `phc_`. Set the region to `eu` for EU Cloud or `us` for US Cloud.
3. In **Sentry → Settings → Projects → your Android project → Client Keys (DSN)**, copy the public client DSN. Paste the entire HTTPS DSN.

Replace the placeholders below, including the angle brackets. For a service you do not use, set its enabled flag to `false` and leave its credential blank.

```properties
POSTHOG_ENABLED=true
POSTHOG_PROJECT_TOKEN=<your public project token>
POSTHOG_REGION=eu
SENTRY_ENABLED=true
SENTRY_DSN=https://<public-key>@<ingestion-host>/<project-id>
```

Run `./gradlew :app:assembleDebug` and install the new APK. On first launch, configured services are on by default. Use **Settings → Usage and diagnostics** to switch each service off or back on. Changing the build file requires a rebuild. Changing a switch takes effect without a rebuild.

To verify, dictate a short test sentence. Look for `voice_result` in PostHog and `voice.result` in Sentry. If the settings section is missing, check the flags, region and credential formats. The app hides services with missing or unsupported settings.

**Keep the local file out of Git.** It is already ignored. Never enter personal API keys, Sentry auth tokens or passwords here. Public ingestion values can be extracted from a distributed app. [Data fields, supported hosts and testing](docs/telemetry.md)

[Contributing](../CONTRIBUTING.md) · [MIT license](../LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md) · [Security reporting](../SECURITY.md)
