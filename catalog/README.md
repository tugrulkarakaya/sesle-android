# Daily updates

Android 0.13.0 (21) and iOS 0.7.0 (8) introduce **Settings → Updates**. Both apps check two public GitHub resources when they become active and a check is due. The system also gets an opportunity to run a background check. The operating system decides when it can run. Each successful check is valid for 24 hours. A failed check can retry after one hour. **Check now** requests both immediately. Each row shows its own last success and any recent failure.

| Resource | What happens on the device |
| --- | --- |
| [Published releases](https://github.com/tugrulkarakaya/sesle-android/releases) | Show a link to a newer stable release for this platform. Installation always requires the user. |
| [Signed catalog](v1/manifest.json) | Verify a compatible snapshot and apply the new model choices and cost estimates automatically. |

The two checks are independent. Both use HTTPS, a fixed GitHub repository ID (1512836154), conditional requests and bounded downloads. Checks send no provider keys, audio, text, account details, installed version or device IDs. GitHub receives ordinary network metadata. No GitHub sign-in or personal Worker is required. The iOS keyboard and recording code never initiate these requests.

## App releases

Publish a stable GitHub Release with the tag `android-vX.Y.Z` or `ios-vX.Y.Z` when a build is available. Legacy `vX.Y.Z` releases belong to Android. Clients compare three numeric components in the most recent 30 releases, skipping drafts, prereleases and other platforms. Pushing to main, creating a tag alone or increasing an internal build number does not announce a release. GitHub Releases are the source for this check. Neither app queries an app store.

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
