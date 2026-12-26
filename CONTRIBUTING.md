# Contributing to Sesle

For small fixes, open a pull request directly. For a larger change to the interface or a provider, it helps to describe a concrete use case first. Report security and privacy concerns through the [private reporting process](SECURITY.md).

## Build the app

Open the folder containing `settings.gradle` in Android Studio. For command-line builds, use JDK 17, Android SDK Platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME` or specify your SDK location in a local `local.properties` file. The repository includes the Gradle Wrapper. The first build downloads its dependencies.

```sh
./gradlew :speech:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

On Windows, run `gradlew.bat`. If an extracted archive lost the executable bit on Linux or macOS, use `bash ./gradlew` with the same task names. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. To check the release bundle locally, run `./gradlew :app:bundleRelease`. Distribution requires release signing.

The Worker tests run on Node.js 22 with simulated responses. They require no provider keys, real recordings or Cloudflare deployment.

```sh
node --test worker/test.mjs
```

## Check your change

- Review the [feature overview](docs/features.md) and [setup screen](docs/setup.png) for context. Keep code, tests and public documentation in English. Put localized Android text in the appropriate `res/values-*` directories.
- For speech and editing changes, test English, Turkish and mixed-language dictation. Check that names, dates, amounts and negations retain their meaning.
- For bubble and accessibility changes, follow the [device testing guide](docs/testing.md). Include results for password fields, moving the cursor, locking the screen and cancelling a recording. Identify which checks ran on a physical device and which used simulation.
- Use synthetic credentials and responses for network tests. Explain any changes to permissions, data sent to providers or information stored on the device.
- Inspect the staged changes and run the checks below. The Python scripts check translation coverage, verify the Gradle launcher files and flag some common secret patterns. Review the diff manually as well.

```sh
git diff --cached --check
git diff --cached
python3 .github/check-source.py
python3 .github/check-translations.py
```

When updating Gradle, verify both the Wrapper JAR and the `-bin.zip` distribution against the [official checksums](https://gradle.org/release-checksums/). Review changes to the launchers. Update `distributionSha256Sum` and the checksums in the source check together.

CI runs checks on pushes and pull requests. It does not publish packages. Contributions are covered by the project’s [MIT license](LICENSE). Review [third-party notices](THIRD_PARTY_NOTICES.md) when changing dependencies.
