# Sesle for iPhone and iPad

The Swift app for voice dictation, writing and in-person meeting notes. Bring a provider key. No Sesle account or developer-operated backend is required.

**0.8.0 (9) development build** · iOS and iPadOS 17.4+ · MIT

The portable tests run on Linux and Mac. CI builds the Apple targets for the simulator. Signing and real-device validation are still required. The project contains no certificates, API keys, account identifiers or prebuilt IPA.

[All platforms](../README.md) · [Contributing](../CONTRIBUTING.md) · [License](../LICENSE)

## Start on a Mac

1. Install Xcode 16.2 or newer with an iOS simulator and Python 3. Open Xcode once to finish installing components.
2. In Terminal, run `cd ios` from the repository root, then `./Tools/check.sh`. This includes a simulator build on macOS. [Mac and device checklist](docs/Mac.md).
3. Open `Sesle.xcodeproj` and select the **Sesle** scheme. Choose a simulator, then Run. For hardware configure your team, unique bundle IDs, shared App Group and Keychain access group first.
4. Tap **Connect a provider**. [Create a Groq key](https://console.groq.com/keys), paste it and tap **Verify and save**. Whisper Turbo handles audio and GPT-OSS 20B handles text. Choose **Advanced** for another provider. Provider usage fees may apply.
5. Select **Dictate**, tap the microphone and allow recording. Stop and compare **Edited** and **Original**. Ordinary dictations use a seven-day local history by default. Disable it from Settings if you prefer.

You can write a note, try a dictionary rule, or type with the keyboard without a provider account.

## Providers and writing models

- **[Cloudflare Direct](docs/Providers.md#cloudflare-direct).** Choose Whisper Turbo and GPT-OSS with a Cloudflare Account ID and Workers AI API token. Personal Worker setups keep their saved credentials.
- **One key to start.** New users can connect Groq without picking a model. Existing connections, custom IDs and OpenRouter preferences carry forward.
- **Separate writing choices.** In **Settings → Provider & key → Writing**, choose a provider and model for Smart editing, Compose including translation, or Revise by voice. Each task follows the speech connection until you explicitly choose another route. Meeting summaries and questions keep the speech connection’s editor.
- **Claude for text.** Connect Anthropic directly or select Claude through OpenRouter. You can keep Groq for speech and choose a different writer for revisions. [Setup and data flow](docs/Providers.md#separate-writing-models).
- **Monthly example.** Compare costs for 30 minutes of speech per day. The Groq defaults come to about $0.90 for 30 days at the illustrated rates. [Assumptions and limits](docs/Providers.md#monthly-example).

## What you can do

| Area | Behavior |
|---|---|
| Dictate | Automatic language detection or 36 hints. Smart editing starts on. Optional low-volume recording mode, manual audience and style, original text review and retry on file requests. |
| Compose | Describe a message, audience, tone or length aloud. Request a translation or two language versions. Review, copy one or both, revise with a follow-up and undo the last revision. |
| Notes | Keep the system keyboard. Type or dictate at a caret or selection. Preview a composed message before insertion. Save, pin, copy, share selected results, search and delete. |
| Meetings | Ask everyone first. Record up to an hour using a file model. Review transcript and summary, look up a specific detail by asking about one meeting, and explicitly save a summary as a note. |
| Apple keyboard | On iOS 18+ use [Dictate with Sesle in Shortcuts](docs/Keyboard.md#keep-the-apple-keyboard). Run once to start and again to get the text. No extension or Full Access needed. |
| Other apps | An optional English / Turkish keyboard, expiring voice previews and manual insertion. Use Live Activity controls, an iOS 18+ Action button shortcut or Control Center control on supported devices. A small Home Screen or Lock Screen widget opens a new blank note. |
| Library | Search notes, meetings and history. Up to 200 dictionary entries and 200 snippets with local preview and Android-compatible JSON import and export. Optional word and time stats. |
| Sync | An encrypted document in Files with Android 0.7.1-compatible payloads. Use one device at a time. Test with a disposable file first. Only notes, dictionary and snippets sync. |
| Languages | The main app defaults to English. Select Turkish, Spanish, German, French or Portuguese independently of dictation. System widgets and the keyboard use the device’s preferred supported localization. |

## Move to another device

1. In **Settings → Device transfer → Share a copy**, select notes, dictionary entries, snippets or model and writing settings. **All saved API keys** is a separate opt-in. History stays on the source device.
2. Choose **Get transfer code**, then **Share a copy**. Send the file privately. Use only your own devices for API keys. A four-digit code offers limited protection. Copies with keys use 20 characters.
3. On the receiving device, open the file with Sesle or choose **Settings → Device transfer → Import a shared copy**. Scan the QR on the first screen or enter its code. Review the additions before importing. Settings and credential changes require a separate choice. Absent keys stay untouched.
4. **Show last transfer code** works for 15 minutes or until a new copy replaces it. Keep the QR and code separate from the file. The file remains usable with its code. Verify any imported Worker connection before use.

**File sync** is a separate two-way merge with a linked, encrypted file. It includes deletions. Keep an independent backup.

## Optional notifications

On first launch, Sesle requests notification permission once. If granted, weekly summaries are enabled and a single setup reminder is scheduled for about 24 hours later if you have no API key. Connecting cancels the reminder. Use **Settings → Notifications** to change these choices or enable the separate Compose tip. Previous choices survive upgrades. You can decline and still dictate.

Weekly summaries cover the seven days ending Sunday at 19:00 local time. Empty weeks are skipped. A comparison appears only when the preceding week has a positive word count. After ten counted dictations, the Compose tip is scheduled for the following day if you have not used Compose since this version was installed. Completing a Compose request cancels the tip. Pausing statistics stops summaries and tips. Resetting counts clears the weekly totals and progress toward ten. Delivery timing depends on system settings and power management.

## Read before testing

Source builds send no telemetry unless you [configure PostHog or Sentry](#optional-posthog-and-sentry-setup).

- [iPhone and iPad interaction design](docs/Experience.md) describes the reference workflows and platform differences.
- [Keyboard and permissions](docs/Keyboard.md) covers globe switching, Full Access, privacy and test cases.
- [Speech providers](docs/Providers.md) and [Scribe Live](docs/Live.md) cover OpenRouter, Groq, OpenAI, Gemini, Anthropic, Cloudflare Direct and Cloudflare Worker v2.
- [Sync and recovery](docs/Sync.md) covers stale documents, migration and Android interoperability.
- [Privacy](PRIVACY.md) describes what stays local, what can reach a provider and what the keyboard can access.

## Optional PostHog and Sentry setup

**Skip this section to build without telemetry.** You can enable either service independently. Each service sends data to your own project. Speech provider keys are configured separately in the app.

1. Open **`Config/Local.xcconfig`**. If it does not exist, copy [Config/Local.xcconfig.example](Config/Local.xcconfig.example) and use your own team and bundle ID. Keep existing signing settings.
2. In **PostHog Cloud → Project settings**, copy the public project token starting with `phc_`. Set the region to `eu` for EU Cloud or `us` for US Cloud.
3. In **Sentry → Settings → Projects → your iOS project → Client Keys (DSN)**, copy the public client DSN. **Remove only the leading `https://` from the DSN.** Xcode treats `//` as a comment. Sesle adds HTTPS at runtime.

Replace the placeholders below, including the angle brackets. For a service you do not use, set its enabled flag to `NO` and leave its credential blank.

```xcconfig
SESLE_POSTHOG_ENABLED = YES
SESLE_POSTHOG_PROJECT_TOKEN = <your public project token>
SESLE_POSTHOG_REGION = eu
SESLE_SENTRY_ENABLED = YES
SESLE_SENTRY_PUBLIC_DSN = <public-key>@<ingestion-host>/<project-id>
```

Build and run the **Sesle** scheme in Xcode. Only the host app sends diagnostics. On first launch, configured services are on by default. Use **Settings → Usage and diagnostics** to switch each service off or back on. Changing the build file requires a rebuild. Changing a switch takes effect without a rebuild.

To verify, dictate a short test sentence. Look for `voice_result` in PostHog and `voice.result` in Sentry. If the settings section is missing, check the flags, region and credential formats. The app hides services with missing or unsupported settings.

**Keep the local file out of Git.** It is already ignored. Never enter personal API keys, Sentry auth tokens or passwords here. Public ingestion values can be extracted from a distributed app. [Data fields, supported hosts and testing](docs/telemetry.md)

## Project map

- `App/` holds the SwiftUI app, native note editor, microphone, recording coordinator, Files UI and private storage.
- `Keyboard/` contains the UIKit input extension. `Shared/VoiceBridge.swift` implements the host-to-keyboard handoff.
- `Live/` contains WidgetKit controls, Live Activity and the note shortcut. `Shared/RecordingIntents.swift` defines their cross-target contracts.
- `Sources/SesleCore/` contains the dependency-free Swift package for speech, matching, sync, retention and keyboard logic. Its tests are in `Tests/SesleCoreTests/`.
- `UITests/` contains first-use UI checks for a clean simulator. Run `./Tools/ui-test.sh` on macOS to collect screenshots.
- `Tools/project.py` regenerates the checked-in Xcode project after adding or removing target source files. It uses Python’s standard library. Keep local signing settings in the ignored `Config/Local.xcconfig`.

No Android source tree or network dependency is needed to build the iOS project. For a personal Worker use your own [compatible deployment](docs/Providers.md#personal-cloudflare-worker).
