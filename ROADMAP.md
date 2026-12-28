# Sesle roadmap

Android and iOS share a repository, provider documentation and the optional personal Worker. Each app has its own release schedule. A check mark means the repository work is complete. Device checks and deployments are tracked separately.

## Repository transition

- [x] Preserve both Git histories. Keep Gradle in [android/](android/) and Xcode and Swift Package Manager in [ios/](ios/).
- [x] Separate native build checks, keep credentials local and document both setup paths.
- [ ] After the owner renames the Android repository, verify the remote, release links, installed-app help links and issue destinations. Keep the historical Android release tag intact.
- [ ] Verify both builds from a fresh checkout on their target platforms. Check the iPhone and iPad keyboard, microphone, App Groups and sync with a disposable document before distributing iOS.

## Daily app and model updates

- [x] Check stable GitHub releases by platform and compare numeric versions. Keep installation manual.
- [x] Publish a [signed shared catalog](catalog/README.md) with build ranges, capabilities, compatible OpenRouter writing models and selected speech and writing rates.
- [x] Verify snapshots on device, preserve the last good data offline and reject rollback. Keep existing selections unchanged.
- [x] Add independent daily checks, a manual refresh and last success times in Settings. Document the network requests and validate the feed in CI.
- [ ] Verify background execution on physical devices and test a second published revision on both platforms.
- [ ] Extend catalog coverage to other native adapters and add retirement guidance for selected models. New transports, codecs, authentication and parsers require client releases.
