<p align="center"><img src="android/docs/play-screenshots/icon-512.png" width="86" height="86" alt="Sesle icon"/></p>
<h1 align="center">Sesle</h1>
<p align="center"><strong>Dictate a reply, draft a message, or capture a note by voice.</strong></p>
<p align="center"><a href="android/README.md#install-sesle">Install on Android</a> · <a href="ios/README.md#start-on-a-mac">Build for iPhone and iPad</a> · <a href="PRIVACY.md">Privacy</a> · <a href="CONTRIBUTING.md">Contribute</a></p>

Sesle is an open-source dictation app for Android, iPhone and iPad. Bring a provider key to transcribe speech. You choose who receives your audio and which models handle your writing. Provider quotas and charges apply. You can use Sesle without a Sesle account or a personal server.

| Platform | Start here | How to dictate outside Sesle |
| --- | --- | --- |
| **Android 13+** | [Install the APK](android/README.md#install-sesle) or [build with Gradle](android/README.md#build-and-test) | [Floating microphone](android/README.md#write-in-other-apps) with your existing keyboard |
| **iOS and iPadOS 17.4+** | [Set up Xcode on a Mac](ios/docs/Mac.md) · [Features](ios/README.md#what-you-can-do) | [Optional keyboard and Apple Shortcuts](ios/docs/Keyboard.md) |

The Android download and the development branch can differ. See the [Android guide](android/README.md) for versions and signing. The iOS project is available as source and still needs signing and device validation.

**Settings → Device transfer** sends a selected, code-protected copy to another device. See the [Android](android/README.md#move-to-another-device) and [iOS](ios/README.md#move-to-another-device) instructions. File sync remains separate.

**Settings → Updates** shows the [app update source and daily catalog checks](catalog/README.md). Google Play and App Store installs use their stores. Android APKs installed outside Play and local iOS builds check GitHub Releases. Compatible catalog changes apply automatically. You decide when to install a new app version.

## From a recording to a message

- **Dictate** when you know the words. Smart editing can correct spelling and punctuation. Turn it off to skip that writing request.
- **Compose** when you know the idea. Try “Tell the team the deadline moved to Friday. Keep it friendly and include a Spanish version.”
- **Revise** an existing draft by saying “Keep the date, but make the message shorter.” Review the result before sharing it.

You can also save notes, define dictionary entries and expand snippets. Encrypted file sync is optional. Read the [Android sync guide](android/docs/features.md#sync-between-two-android-devices) and [iOS compatibility notes](ios/docs/Sync.md) before sharing a file across devices.

## Choose a provider

Start with one Groq key, or connect OpenRouter, OpenAI, Gemini or Cloudflare. Anthropic is available for writing. Cloudflare Direct uses Workers AI without a personal Worker. The [optional Worker](docs/cloudflare.md) supports additional routes.

| Guide | Android | iPhone and iPad |
| --- | --- | --- |
| Models, data flow and estimated costs | [Models & cost](docs/models.md) | [Provider & key](ios/docs/Providers.md) |
| Test a change | [Device checklist](android/docs/testing.md) | [Simulator and device checklist](ios/docs/Mac.md#acceptance-checks) |
| Optional PostHog and Sentry | [Android configuration](android/docs/telemetry.md) | [iOS configuration](ios/docs/telemetry.md) |

## Build from source

Run the commands for the platform you want from the repository root. Local builds work without analytics keys. A provider key is unnecessary for automated tests.

**Android** requires JDK 17, Android SDK Platform 36 and Build Tools 35.0.0. Open `android/` in Android Studio or run

```sh
cd android
./gradlew :app:assembleDebug
```

**iPhone and iPad** require Xcode on macOS to build the app. Open `ios/Sesle.xcodeproj` or run

```sh
cd ios
./Tools/check.sh
```

The Swift package tests can also run on Linux. For all checks and release conventions, see [Contributing](CONTRIBUTING.md).

## Repository map

| Directory | Contents |
| --- | --- |
| [android/](android/) | Kotlin app, speech client, optional telemetry module, Gradle wrapper and Android guides |
| [ios/](ios/) | Swift app, keyboard extension, Live Activities, Swift packages, Xcode project and iOS guides |
| [worker/](worker/) | Optional personal Worker and separate Android content reporting service |
| [docs/](docs/) | Provider setup, cost references and [documentation index](docs/README.md) |
| [catalog/](catalog/README.md) | Signed model catalog, build compatibility and daily update checks. |

[Roadmap](ROADMAP.md) · [Report a security issue privately](SECURITY.md) · [MIT license](LICENSE) · [Android third-party notices](android/THIRD_PARTY_NOTICES.md)
