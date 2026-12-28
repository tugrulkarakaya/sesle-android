# Sesle · Cloudflare connections

## Cloudflare Direct

Use this connection for Whisper Turbo and GPT-OSS without deploying a Worker. A Cloudflare account and network access are required.

1. Open [Workers AI](https://dash.cloudflare.com/?to=/:account/ai/workers-ai) and choose **Use REST API**. Copy the 32-character **Account ID**.
2. Choose **Create a Workers AI API Token**. Restrict it to that account with **Workers AI Read** and **Workers AI Edit**. Keep the token private. Avoid using a global API key or a Worker access code. See [Cloudflare's REST instructions](https://developers.cloudflare.com/workers-ai/get-started/rest-api/).
3. In Android, open **Connect Groq → Advanced → Cloudflare Direct** on first setup or **Settings → Models & cost → Speech recognition → Cloudflare Direct** later. On iOS, use **Provider & key → Advanced** and select **Cloudflare Direct · Whisper Turbo**. Paste the two values into their respective fields and tap **Verify and save**. This checks the model catalog without sending a recording or generating text. A real request is still needed to confirm inference permissions and available quota.
4. Use **Auto** or choose a spoken language. Try a short, non-sensitive recording. On Android, GPT-OSS 20B handles Smart editing and Compose by default. Revise uses GPT-OSS 120B on Direct and on Workers that have reported support for it. Open a writing task in **Models & cost** on Android or **Writing** on iOS. Select **Cloudflare Direct** and **GPT-OSS 120B** to try the larger model. Existing per-task choices stay in place when you change speech providers.

The app sends speech as base64 WAV to [Whisper Turbo](https://developers.cloudflare.com/workers-ai/models/whisper-large-v3-turbo/) and text to the non-streaming [Responses API](https://developers.cloudflare.com/workers-ai/configuration/open-ai-compatibility/#responses-api-for-gpt-oss). Both use the fixed host `api.cloudflare.com`. Verification uses the account model search endpoint. Only the account ID goes into the URL. The token travels in the authorization header.

**Cloudflare Worker** remains available for existing deployments, including Scribe and Live. These connections use separate credentials. Removing one preserves the other. To switch accounts, enter a new token along with the new ID. Costs assume one shared daily Workers AI allowance. Other usage on the same account can reduce it.

| Connect directly | Choose a writing model for each task |
|:---:|:---:|
| <img src="cloudflare-direct.png" width="265" alt="Cloudflare Direct account ID and API token fields"/> | <img src="cloudflare-models.png" width="265" alt="Whisper Turbo with 120B for editing and 20B for drafts"/> |

## Personal Cloudflare Worker

Android 0.10.0 and iOS 0.4.0 can use your own Cloudflare Worker for speech, writing or both. Choose **Advanced** to configure each operation. This single-owner setup needs a Workers AI binding named `AI` and a secret named `SESLE_TOKEN`. The phone stores the HTTPS address and token. Cloudflare bills the Worker owner. Requests assigned to another provider bypass the Worker.

## Choose your model

| Feature | Model | Requirements |
|---|---|---|
| Workers AI · Whisper Turbo | [`@cf/openai/whisper-large-v3-turbo`](https://developers.cloudflare.com/workers-ai/models/whisper-large-v3-turbo/) | Workers AI quota |
| ElevenLabs · Scribe V3 | [`elevenlabs/scribe-v3`](https://developers.cloudflare.com/ai/models/elevenlabs/scribe-v3/) | Third-party model access and eligible Cloudflare billing |
| ElevenLabs · Scribe V3 Live | `scribe_v3_live` | Optional `ELEVENLABS_KEY` for a direct WebSocket to ElevenLabs with real-time transcription access |
| Writing, standard editor | [`@cf/openai/gpt-oss-20b`](https://developers.cloudflare.com/workers-ai/models/gpt-oss-20b/) | Workers AI quota |
| Writing, larger editor | [`@cf/openai/gpt-oss-120b`](https://developers.cloudflare.com/workers-ai/models/gpt-oss-120b/) | Updated Worker v2 and Workers AI quota |

Whisper and both GPT-OSS models share the same daily Workers AI allowance. For example, use 20B for frequent edits and try 120B for Compose and Revise. See [model costs](models.md#price-comparison) and [Cloudflare pricing](https://developers.cloudflare.com/workers-ai/platform/pricing/). File-based Scribe sends audio to ElevenLabs through Cloudflare and has separate third-party charges. Only Live uses the ElevenLabs secret.

## Update an existing Worker

**Already using Worker v2 with 20B?** You can keep using it. To enable 120B, update the existing deployment in place. Keep your current Worker URL and token. Updating the app alone leaves the Worker unchanged.

1. Take the current `worker` directory. In [wrangler.toml](../worker/wrangler.toml), match the **existing Worker name**. Preserve its account, domain settings and `AI` binding.
2. Follow steps 1–3 below to test and deploy to the same account. Skip secret creation. Your existing `SESLE_TOKEN` and any Live secret stay in use.
3. In each updated app, reopen the Cloudflare connection and tap **Verify and save** using the saved credentials. The updated `/models` response lists both editor IDs. Select 120B for the operations where you want it. Test those operations with non-sensitive samples.

The original v2 Worker always used 20B, even when sent another writing model ID. Treat a v2 manifest without `editors` as 20B-only. Android checks `/models` before each 120B writing request so an older deployment cannot silently substitute 20B. Older v2 clients continue to use 20B on the updated deployment. If upgrading from v1, update both app and Worker, select a supported speech model and verify again. Legacy proxy routes have been removed.

## Test and deploy

1. Install Node.js 22 or later. For a new deployment, choose a unique name in `worker/wrangler.toml` to avoid replacing an existing service.
2. Run these commands from the repository root. The Node tests use local fixtures. If you have the standalone `workerd` binary, also run `workerd test test.capnp` from the Worker directory for an offline runtime check with a fake AI binding and WebSocket service.

```sh
cd worker
node --test test.mjs
npx wrangler@4 login
npx wrangler@4 whoami
```

3. Check the account shown by `whoami`. The following command creates an internet-accessible Worker or updates the Worker with that name. A new deployment rejects requests until you set a valid token.

```sh
npx wrangler@4 deploy
```

4. For Live only, run `npx wrangler@4 secret put ELEVENLABS_KEY`. For a new connection, generate 64 random letters and digits in a password manager. The minimum is 32 characters. Paste the token at the interactive prompt to keep it out of source files and shell history.

```sh
npx wrangler@4 secret put SESLE_TOKEN
```

**Anyone with your token can spend your quota.** If it leaks, replace it with the last command and update **Settings → API keys → Cloudflare**. A shared service would need per-user authentication, spending controls, rate limits and load testing.

## Connect Sesle

1. On Android, choose **Advanced** during setup. Once connected, open **Settings → Models & cost**, tap the role you want to change and choose Cloudflare. On iOS, open **Settings → Provider & key → Advanced** and choose a speech model under **Model** or a writing model under **Writing**.
2. Enter the HTTPS origin printed by Wrangler, such as `https://sesle.example.workers.dev`, and the matching `SESLE_TOKEN`. Omit paths, query strings and port numbers. Never enter a provider API key in the token field.
3. Tap **Verify and save**. This checks the URL, token, binding presence, protocol and model list without uploading audio or running inference. Real requests can cost money. Only a real request checks model access, Live credentials, quota and billing.
4. Check each selected operation. For speech, try **Auto** and a manual language hint. Switch back to **Auto** for mixed-language speech.

## What the Worker sends

File mode uploads the new recording when you stop. Live streams audio while recording. Cancellation cannot recall data already sent. Sesle warns after four minutes and stops automatically at five. The Worker accepts WAV files up to 9,600,044 bytes, enough for five minutes of 16 kHz, 16-bit mono audio. Model limits and Worker CPU limits can further restrict long uploads.

When assigned to Cloudflare, Smart editing sends the transcript for cleanup, Compose sends transcribed instructions, and Revise includes the current one or two drafts with the new instructions. Compose and Revise use their own writing choices even when Smart editing is off. On iOS, meeting summaries and questions send the selected meeting transcript to the speech connection’s default writing model. Ordinary Android note dictation keeps existing note contents on the device. Dictionary and snippet expansion runs locally. See [privacy](../PRIVACY.md) and the [Android test guide](../android/docs/testing.md).

## Worker protocol v2

Each request uses `Authorization: Bearer <SESLE_TOKEN>`. POST requests require a known content length.

- `GET /models` returns `{"sesle":2,"editor":"@cf/openai/gpt-oss-20b","editors":["@cf/openai/gpt-oss-20b","@cf/openai/gpt-oss-120b"],"data":[{"id":"@cf/openai/whisper-large-v3-turbo"},{"id":"elevenlabs/scribe-v3"}]}`. The Worker adds `{"id":"scribe_v3_live"}` to `data` when the Live secret is configured.
- `POST /audio/transcriptions` accepts multipart `model`, `file` of type `audio/wav` and optional `language`. It returns `{"text":"…"}`.
- `GET /live` upgrades to a WebSocket. It accepts an optional `language` query parameter. The Worker contacts a fixed ElevenLabs endpoint and rejects redirects.
- `POST /chat/completions` accepts JSON with exactly two `messages` containing instructions and input, in that order. Set `model` to one of the two exact `editors` IDs. Omitting `model` selects 20B. Other values, including `null`, return HTTP 400 before inference. Each content string is limited to 32,768 UTF-16 units and the request to 131,072 bytes. Both editors use [Responses](https://developers.cloudflare.com/workers-ai/configuration/open-ai-compatibility/#responses-api-for-gpt-oss) with low reasoning effort. Output is capped at 2,048, 4,096 or 8,192 tokens depending on input length. The response includes only final text in `choices[0].message.content` with `finish_reason` set to `stop`. Reasoning items are omitted. Incomplete or refused responses fail.

The Worker awaits each binding call directly with [rejectIfBusy](https://developers.cloudflare.com/workers-ai/features/reject-if-busy/). It submits no batch jobs and performs no automatic retries. The Worker code logs no request bodies and returns empty HTTP error responses.

## Language hints

With Auto, Sesle omits `language`. The Worker sets `multilang_mode=true` for Live. A manual choice sends one of the following 36 codes. The Worker forwards it as `language` for Whisper and `language_code` for both Scribe routes. Language coverage and recognition quality depend on the model. Interface language is independent.

| Language | Code | Language | Code |
|---|---|---|---|
| English | `en` | Turkish | `tr` |
| Spanish | `es` | German | `de` |
| French | `fr` | Portuguese | `pt` |
| Italian | `it` | Dutch | `nl` |
| Arabic | `ar` | Russian | `ru` |
| Hindi | `hi` | Japanese | `ja` |
| Korean | `ko` | Chinese | `zh` |
| Polish | `pl` | Swedish | `sv` |
| Norwegian | `no` | Danish | `da` |
| Finnish | `fi` | Greek | `el` |
| Czech | `cs` | Hungarian | `hu` |
| Romanian | `ro` | Ukrainian | `uk` |
| Bulgarian | `bg` | Croatian | `hr` |
| Serbian | `sr` | Slovak | `sk` |
| Catalan | `ca` | Hebrew | `he` |
| Indonesian | `id` | Malay | `ms` |
| Vietnamese | `vi` | Thai | `th` |
| Tamil | `ta` | Urdu | `ur` |

## Troubleshooting

| HTTP status | What to check |
|---|---|
| 400 | Language code, supported model ID, audio format or message contents |
| 401 | Worker and phone tokens, then the Live credential if applicable |
| 402 or 403 | Account billing and model permissions |
| 413 | WAV or message size and request content length |
| 426 | WebSocket upgrade support on the Live route |
| 429 | Capacity, quota or rate limits. Wait before retrying. |
| 502 | Model availability, incomplete output or unexpected upstream response |
| 503 | Missing `AI` binding, missing Live secret or temporary unavailability |
