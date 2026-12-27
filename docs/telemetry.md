# Optional usage and diagnostics

A plain checkout has no reporting destination and needs no telemetry credentials. Both adapters are independent. Missing or unsupported settings disable that adapter. Speech, editing and local storage do not depend on reporting.

## Configure a build

The separate Gradle module is `:telemetry`. PostHog and Sentry have separate adapters. The module uses OkHttp, already used by the speech library, with its own client.

1. Copy [telemetry.properties.example](../telemetry.properties.example) to `telemetry.properties` in the project root. This local file is ignored by Git.
2. For PostHog, set `POSTHOG_ENABLED=true`, set `POSTHOG_PROJECT_TOKEN` to the project's public token and choose `POSTHOG_REGION=eu` or `us`.
3. For Sentry, set `SENTRY_ENABLED=true` and paste the full HTTPS public DSN in `SENTRY_DSN`.
4. Rebuild with `./gradlew :app:assembleDebug`. Release automation can override each file setting with the corresponding environment variable prefixed by `SESLE_`. A disabled service has an empty credential in BuildConfig.

Use `./gradlew :telemetry:test` for network-free contract tests. Use `./gradlew :app:testDebugUnitTest --tests '*DiagnosticsTest'` to verify notice visibility and persistent switches with the current configuration. The general UI suite assumes the default keyless build.

Use only PostHog Cloud public project tokens (`phc_`) and Sentry SaaS public DSNs for numeric projects on `o<number>.ingest[.<region>].sentry.io`. Never put a personal API key, auth token, DSN secret or speech credential in these fields. Public ingestion values can be extracted from a binary and misused to submit unwanted events. Configure quotas, retention and project-side IP removal where available.

## Inspect the data

The app shows a short notice when a configured destination first appears. Each available switch defaults to on. Turn off either service under **Settings → Usage and diagnostics**. Choices persist locally. The app suppresses sends before the notice has appeared. Opting out stops future reporting and cannot retract requests already sent.

- [PostHog Capture](https://posthog.com/docs/api/capture) receives `voice_result`. Chart median and p95 of `stop_to_result_ms` by `provider`, `speech_model` and `mode`. Use the `outcome`, `issue`, `writer` and `platform` fields to narrow results. A fresh random event ID serves as distinct ID. Person profiles and GeoIP enrichment are disabled. Unique user and retention metrics would be misleading.
- [Sentry envelopes](https://develop.sentry.dev/sdk/data-model/envelopes/) carry a `voice.result` transaction with a `voice.speech` span and, when measured, a `voice.writing` span. A failed attempt or fallback also emits a fixed error message and bounded tags. There is no automatic crash handler, exception stack, session replay or screenshot capture.
- Time starts at Stop or finalization and ends when the app processes the result or error. Speech time includes upload and waiting for the response. Writing time includes final processing. These times cannot isolate network latency, provider inference, or insertion into another app. A live connection only measures its remaining work. Retries are separate attempts. Cancelled sessions do not generate a result.
- The integration uses the public ingestion APIs directly. It does not send audio, text, notes, app names, URLs from user settings, custom model IDs, speech API keys, raw errors, or stable device identifiers. Network services can see the source IP address and request metadata. Delivery is best effort over HTTPS with redirects disabled and no persistent queue.

Before distribution, test one successful and one failed operation using invented content and a staging project. Verify the fields, switch each service off independently and check again after a restart. Check local consent requirements, privacy disclosures and store rules before enabling default-on reporting in a release.
