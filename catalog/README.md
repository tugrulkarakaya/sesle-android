# Model catalog design

**Status — planned.** This directory holds the contract proposal. There is no live feed, signing key or download job. Implementation milestones are in the [roadmap](../ROADMAP.md#next-feature--compatible-model-updates).

## One snapshot, two native clients

A new binary on each platform will include a known-good catalog, a verifier and a list of capabilities implemented by that binary. A signed snapshot may update **data** for existing integrations. Only native code defines hosts, credentials, serializers, prompts, parsers and allowed operations. A catalog cannot redirect a credential, add an arbitrary endpoint or install executable code.

| Existing implementation | Android | iOS |
| --- | --- | --- |
| Speech and provider IDs | [Model.kt](../android/speech/src/main/kotlin/app/sesle/speech/Model.kt) | [SpeechModel.swift](../ios/Sources/SesleCore/SpeechModel.swift) |
| Writing destinations | [ModelPlan.kt](../android/app/src/main/java/app/sesle/ModelPlan.kt) | [WritingRoute.swift](../ios/Sources/SesleCore/WritingRoute.swift) |
| Monthly cost examples | [MonthlyCost.kt](../android/app/src/main/java/app/sesle/MonthlyCost.kt) | [MonthlyEstimate.swift](../ios/Sources/SesleCore/MonthlyEstimate.swift) |

## Compatibility rules

- **Schema version** identifies the file format. Publish incompatible formats in separate paths such as `v1/` and `v2/`. Keep the previous format available for older clients. A client consumes only versions it understands.
- **Revision** is a monotonically increasing number within a schema. Publish model data and price data as a single consistent snapshot. Record the source, effective date, billing unit and currency for each rate. Display unknown prices as unavailable.
- **Build ranges** are independent for Android `versionCode` and iOS `CFBundleVersion`. Use inclusive minimums and optional inclusive maximums. Compare numeric build components, never marketing version strings. A missing platform entry means unsupported.
- **Capabilities** cover operation, request encoding, audio format, response parser and optional streaming protocol. Require every capability for the selected operation. Intersect with verified provider or Worker support. A matching version alone is insufficient.
- **Identity** consists of the provider, model ID and task. A provider preference for speech must never override a writing destination. Distinguish a deprecated model from one that can no longer serve requests.

## Safe delivery

1. Validate the schema, references, duplicate IDs, supported adapters, valid build ranges, roles and price units in CI. Test a shared set of fixtures against both native resolvers. Review each release before signing.
2. Fetch from a fixed HTTPS location on the approved repository or its release distribution. Use a bounded response size, timeout and conditional requests with an ETag. Send no API keys, audio, text, unique device IDs or account data. Filter locally. The hosting service can still see ordinary network metadata.
3. Verify the signature against a bundled public key using a platform library. Reject invalid data, unsupported schemas and lower revisions. Install a validated snapshot atomically. Publish corrections at a higher revision. Plan signing key rotation before the first release.
4. Start from bundled data on first use. Keep the last verified copy on errors. Check when the app becomes active if roughly 24 hours have passed, with backoff on failure and a manual check in Settings. Background scheduling is best effort. Never wait for a refresh to start recording.
5. Preserve fixed models and custom IDs. Keep a recording on its initial plan. Warn before retirement and offer compatible replacements. If a selected model is gone, explain the affected task and require a choice. Never silently switch a service, paid tier or text destination.

## Acceptance cases

| Scenario | Expected result |
| --- | --- |
| Same supported protocol, new ID | Eligible clients can select it without a store update. |
| Android supports a new codec, iOS lacks it | Only compatible Android builds offer that variant. |
| Build at either boundary, then one build outside | Both endpoints qualify. The outside build does not. |
| Unsupported JSON response format | Hide the model and offer an app update where appropriate. |
| Worker advertises only 20B | The catalog cannot enable a 120B request on that Worker. |
| Network unavailable, invalid signature, partial file or older revision | Keep the last verified snapshot or use the bundled one. |
| Price changes while a task is fixed | Show the new dated estimate without changing the destination. |
| New default, existing user selection or open draft | Preserve the choice and never reroute a draft during revision. |
