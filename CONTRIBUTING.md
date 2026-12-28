# Contributing to Sesle

Small fixes are welcome as pull requests. For a larger change, describe a concrete use case and the affected platforms first. Use the [private reporting process](SECURITY.md) for security or privacy concerns.

## Start in the right directory

Clone the entire repository once. Both apps are ordinary source directories. Each has its own build tools. The commands below start from the repository root and run in separate shells.

### Android

Open `android/` in Android Studio. For command-line builds use JDK 17, Android SDK Platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME` or put your SDK location in `android/local.properties`. Keep the root license in the checkout because the app includes it in the legal notices.

```sh
cd android
./gradlew :speech:test :telemetry:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Use `gradlew.bat` on Windows. The debug APK appears at `android/app/build/outputs/apk/debug/app-debug.apk`. Use `./gradlew :app:bundleRelease` from the same directory to check the release bundle. Distribution requires release signing. See [Android setup](android/README.md#build-and-test) and [device tests](android/docs/testing.md).

### iOS and iPadOS

For the app, open `ios/Sesle.xcodeproj` on a Mac. The full check script runs Swift package tests and validates the project, app and extension sources, translations and property lists. On macOS it also runs an unsigned simulator build. See the [Mac and device checklist](ios/docs/Mac.md) for signing, entitlements and UI tests.

```sh
cd ios
./Tools/check.sh
```

For just the portable tests, run `swift test --package-path ios` from the repository root with Swift installed. Tests requiring Apple frameworks run on macOS.

### Workers

Use Node.js 22 or later. The tests simulate network responses. They require no deployment, provider credentials or recordings.

```sh
node --test worker/test.mjs worker/content-reports/test.mjs
```

## Before opening a pull request

- Keep code, tests and documentation in English. Put translations in Android resources or iOS localization tables. For writing changes, test English, Turkish and mixed speech. Check names, dates, amounts and negation.
- Use synthetic credentials and fixtures. Leave `android/telemetry.properties` and `ios/Config/Local.xcconfig` untracked. Optional diagnostics have separate [Android](android/docs/telemetry.md) and [iOS](ios/docs/telemetry.md) instructions.
- Test the platforms you changed. For cross-platform changes include compatibility tests. Distinguish physical-device checks from simulator and fixture tests. Explain changes to permissions, network requests, retention and migration.
- Review staged files for sensitive data. Run the following from the repository root after staging new files.

```sh
git diff --cached --check
git diff --cached
python3 .github/check-source.py
python3 .github/check-translations.py
python3 .github/check-docs.py
```

When updating Gradle, verify the Wrapper JAR and distribution against the [official checksums](https://gradle.org/release-checksums/). Review launcher changes. Update `distributionSha256Sum` and the checksums in the source check together.

## Releases

CI checks repository safety and documentation on every change. Separate workflows build the affected platforms or run Worker tests. They do not publish packages or deploy services. Tag new releases independently, for example `android-vX.Y.Z` and `ios-vX.Y.Z`. Keep historical tags and assets intact. See the [catalog guide](catalog/README.md) for signed data updates and release checks.

Contributions are covered by the [MIT license](LICENSE). Review the [Android third-party notices](android/THIRD_PARTY_NOTICES.md) when updating dependencies.
