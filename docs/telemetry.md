# Optional usage and diagnostics

A plain checkout has no reporting destination and needs no telemetry credentials. Both adapters are independent. Missing or unsupported settings disable that adapter. Speech, editing and local storage do not depend on reporting.

## Configure a build

The separate Swift package product is `SesleTelemetry`. Only the host app links it. The keyboard and Live Activity have no reporting client.

1. Copy [Local.xcconfig.example](../Config/Local.xcconfig.example) to `Config/Local.xcconfig` if that file does not exist. Keep your signing settings. The local file is ignored by Git.
2. For PostHog, set `SESLE_POSTHOG_ENABLED = YES`, set `SESLE_POSTHOG_PROJECT_TOKEN` to the project's public token and choose `SESLE_POSTHOG_REGION = eu` or `us`.
3. For Sentry, set `SESLE_SENTRY_ENABLED = YES`. In `SESLE_SENTRY_PUBLIC_DSN` enter the public DSN with the leading `https://` removed because double slashes start an xcconfig comment. The module always uses HTTPS.
4. Rebuild the app. The expansion in App/Info.plist uses the YES-only build settings. Leave either service set to NO to exclude its value.

Use `swift test --filter TelemetryTests` for network-free contract tests. Use `Tools/check.sh` on a Mac to check the Xcode targets. Review the app privacy manifest and App Store privacy responses for the exact build you distribute. The manifest includes the optional diagnostics categories.

Use only PostHog Cloud public project tokens (`phc_`) and Sentry SaaS public DSNs for numeric projects on `o<number>.ingest[.<region>].sentry.io`. Never put a personal API key, auth token, DSN secret or speech credential in these fields. Public ingestion values can be extracted from a binary and misused to submit unwanted events. Configure quotas, retention and project-side IP removal where available.

## Inspect the data

The app shows a short notice when a configured destination first appears. Each available switch defaults to on. Turn off either service under **Settings → Usage and diagnostics**. Choices persist locally. The app suppresses sends before the notice has appeared. Opting out stops future reporting and cannot retract requests already sent.

- [PostHog Capture](https://posthog.com/docs/api/capture) receives `voice_result`. Chart median and p95 of `stop_to_result_ms` by `provider`, `speech_model` and `mode`. Use the `outcome`, `issue`, `writer` and `platform` fields to narrow results. A fresh random event ID serves as distinct ID. Person profiles and GeoIP enrichment are disabled. Unique user and retention metrics would be misleading.
- [Sentry envelopes](https://develop.sentry.dev/sdk/data-model/envelopes/) carry a `voice.result` transaction with a `voice.speech` span and, when measured, a `voice.writing` span. A failed attempt or fallback also emits a fixed error message and bounded tags. There is no automatic crash handler, exception stack, session replay or screenshot capture.
- Time starts at Stop or finalization and ends when the app processes the result or error. Speech time includes upload and waiting for the response. Writing time includes final processing. These times cannot isolate network latency, provider inference, or insertion into another app. A live connection only measures its remaining work. Retries are separate attempts. Cancelled sessions do not generate a result.
- The integration uses the public ingestion APIs directly. It does not send audio, text, notes, app names, URLs from user settings, custom model IDs, speech API keys, raw errors, or stable device identifiers. Network services can see the source IP address and request metadata. Delivery is best effort over HTTPS with redirects disabled and no persistent queue.

Before distribution, test one successful and one failed operation using invented content and a staging project. Verify the fields, switch each service off independently and check again after a restart. Check local consent requirements, privacy disclosures and store rules before enabling default-on reporting in a release.
