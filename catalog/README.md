# Daily updates

In Android 0.14.3 (25) and iOS 0.8.0 (9), **Settings → Updates** shows the installation channel, app version, catalog revision and check times. Successful checks are valid for 24 hours. A failure can retry after one hour. **Check now** bypasses these timers. The app requests background time and checks when active. The system decides when it can run.

| Installation | Version check and action |
| --- | --- |
| Google Play | Android reports the installer as `com.android.vending`. The Play In-App Updates API checks eligibility for the installed version, account and track. Open the Play listing to update. |
| Other Android APKs | The system installer, file manager, chat attachment, ADB, alternative installer or unknown source all use GitHub Releases. The original download URL is irrelevant. A different package or signing certificate gets release notes with a compatibility warning. |
| App Store | MarketplaceKit identifies the distributor. Apple Lookup receives the bundle ID and storefront country from StoreKit, with a locale fallback. Only the matching bundle can produce an App Store link. |
| TestFlight or another iOS marketplace | The distributor manages updates. TestFlight offers no public beta version check. Open TestFlight from Settings. The app never embeds App Store Connect credentials. |
| Simulator or iOS builds classified as other | Use GitHub Releases for source updates. Install a newer build using Xcode. |

The [signed catalog](v1/manifest.json) always comes from GitHub repository ID 1512836154, independently of the version check. Store failures never switch to GitHub releases. Changing the installer clears stale release metadata and preserves the verified catalog. Downloads use bounded HTTPS requests with conditional validators where available. No provider credentials, audio or text enter these checks. The keyboard never initiates them. Updates require user action or the store’s own update policy.

## GitHub releases

Publish a stable GitHub Release with the tag `android-vX.Y.Z` or `ios-vX.Y.Z` when a build is available. Legacy `vX.Y.Z` releases belong to Android. Clients compare three numeric components in the most recent 30 releases, skipping drafts, prereleases and other platforms. Pushing to main, creating a tag alone or increasing an internal build number does not announce a release.

Android 0.14.1 and later can notify once per update. For a GitHub release, attach a signed APK as `Sesle-X.Y.Z-N.apk` before publishing, with a higher Android version code `N` and the same certificate as the GitHub 0.14.0 APK. Use a draft to verify the file and its checksum first. The app checks the repository, tag, exact asset URL, upload state, size and build number. An incompatible installation or a missing asset gets a link to the release notes. Android verifies the APK signature at installation. Play installations only use Play.

## Catalog v1

Edit [models.json](v1/models.json). The [price guide](../docs/models.md) describes the original estimates. **ratesDate** is the date of the catalog rates, separate from the date of other bundled estimates.

- **schema** is 1. Use a new directory for a breaking format. Keep older feeds available.
- **revision** must increase on each publication, including corrections. The last verified revision is retained locally. An older revision, a different file at the same revision, invalid data or a failed download cannot replace a good cached snapshot.
- **builds** maps platform names to inclusive integer **min** and optional **max** bounds for Android versionCode and iOS CFBundleVersion. Missing platforms are ineligible. A writer may further restrict its own builds. Omit its builds to inherit the file bounds.
- **openRouterWriters** lists selectable `provider/model` IDs in order. The existing `chat-v1` adapter must support the model. **usdPerMillion** is an optional pair of input and output prices in USD per million tokens. Missing prices are unknown. Unknown capabilities are ignored. Retain at least one compatible writer per supported build.
- **audioUSDPerHour** maps existing service and speech IDs to low and high rates. The legacy Cloudflare namespace covers Scribe on a personal Worker. Gemini token rates and Workers AI neuron rates remain bundled.
- Selecting a model still requires a user action. Saved models, custom IDs, recording plans, Worker capabilities, secrets, endpoints, authentication and request formats stay under local control. V1 cannot introduce a new speech adapter or replace a provider. It does not scrape prices or change models daily.

## Publish a reviewed change

1. Edit the source, raise the revision and review affected models and prices. Check both ends of any build range. Keep line endings as LF.
2. The maintainer signs the exact source bytes offline with a private P-256 key held outside the checkout. The script checks the new signature against [the public key](public-key.txt) before writing the envelope.

   ```sh
   python3 catalog/publish.py --sign /secure/location/catalog-p256.pem
   python3 catalog/publish.py
   ```

3. Commit both JSON files together. The default branch is the live channel. CI verifies the schema, rates, unique IDs, signature and the exact correspondence of the payload to the source. Never put a signing key into a pull request, CI workflow or app.
4. Open **Settings → Updates → Check now** on each supported build. Verify the revision, model picker and estimates. Test offline and with a pinned writer. A failed check should preserve the last good snapshot. A clean, offline install starts with the bundled models.

The envelope is Base64 of the original UTF-8 JSON bytes and a DER ECDSA/SHA-256 signature. It is limited to 64 KiB. Android and iOS each pin the public key in the app. For a key change, distribute new trusted client code before changing the signer. A fork maintaining its own feed must replace both pins, the public verification file, repository IDs and release links.
