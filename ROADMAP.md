# Sesle roadmap

Android and iOS share a repository, provider documentation and the optional personal Worker. Each app has its own release schedule. A check mark means the repository work is complete. Device checks and deployments are tracked separately.

## Repository transition

- [x] Preserve both Git histories. Keep Gradle in [android/](android/) and Xcode and Swift Package Manager in [ios/](ios/).
- [x] Separate native build checks, keep credentials local and document both setup paths.
- [ ] After the owner renames the Android repository, verify the remote, release links, installed-app help links and issue destinations. Keep the historical Android release tag intact.
- [ ] Verify both builds from a fresh checkout on their target platforms. Check the iPhone and iPad keyboard, microphone, App Groups and sync with a disposable document before distributing iOS.

## Next feature — compatible model updates

**Goal.** Refresh model IDs, availability and dated cost estimates on both platforms without a store update when the installed client already understands the protocol. See the [catalog design and acceptance cases](catalog/README.md).

1. **Contract and fixtures**
   - [ ] Inventory the Android and iOS model IDs, writing roles, rates, request formats and response parsers. Preserve current per-platform defaults and saved choices.
   - [ ] Define one versioned schema and fixtures for both platforms. Test inclusive build ranges, capabilities, deprecation and missing prices.
2. **Offline behavior**
   - [ ] Ship a bundled catalog and a local resolver in each app. Match today’s provider requests and estimates before enabling remote updates.
   - [ ] Test the same fixtures in Kotlin and Swift. Cover old Worker deployments, custom OpenRouter IDs, fixed tasks and in-progress drafts.
3. **Publication and refresh**
   - [ ] Validate proposed data on pull requests. Publish reviewed, signed snapshots separately from app builds. Keep signing material out of source and untrusted workflows.
   - [ ] Add verified caching, stale and offline recovery, a daily refresh opportunity and manual refresh. Keep the keyboard extension and the recording path out of this network flow.
4. **Release and verification**
   - [ ] Explain the update request in both privacy notices. Show the last successful check, compatibility and replacement options in Settings.
   - [ ] Test old and new builds against the same snapshot. Simulate invalid signatures, rollback, unavailable services and a retired selected model.
   - [ ] Ship the first capable Android and iOS clients independently. Confirm a later data-only release changes a compatible model without changing either binary.

The current apps have no automatic catalog download. A new transport, codec, authentication flow or parser still requires a client release.
