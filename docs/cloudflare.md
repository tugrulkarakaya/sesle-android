# Sesle 0.8.0 · Personal Cloudflare Worker

The optional Worker lets one owner use Cloudflare for transcription and writing. Your phone stores the HTTPS address and a private access token. The default setup needs only a Workers AI binding named `AI` and your own `SESLE_TOKEN`. Cloudflare bills model usage to the Worker owner. Direct provider connections in Sesle bypass this Worker.

## Choose your model

| Feature | Model | Requirements |
|---|---|---|
| Workers AI · Whisper Turbo | [`@cf/openai/whisper-large-v3-turbo`](https://developers.cloudflare.com/workers-ai/models/whisper-large-v3-turbo/) | Workers AI quota |
| ElevenLabs · Scribe V3 | [`elevenlabs/scribe-v3`](https://developers.cloudflare.com/ai/models/elevenlabs/scribe-v3/) | Third-party model access and eligible Cloudflare billing |
| ElevenLabs · Scribe V3 Live | `scribe_v3_live` | Optional `ELEVENLABS_KEY` for a direct WebSocket to ElevenLabs with real-time transcription access |
| Smart editing, Compose, Revise and iOS meeting text features | [`@cf/openai/gpt-oss-20b`](https://developers.cloudflare.com/workers-ai/models/gpt-oss-20b/) | Workers AI quota |

Check [Cloudflare pricing](https://developers.cloudflare.com/workers-ai/platform/pricing/) and Scribe availability for your account. File-based Scribe sends audio to ElevenLabs through Cloudflare. Only Live uses the separate ElevenLabs secret.

## Update an existing Worker

**Upgrade the app and redeploy the Worker together.** Installing the Android 0.8.0 APK leaves your deployment unchanged. The app checks for Worker protocol v2. Older clients expect v1 and cannot verify this deployment. Legacy proxy transcription IDs no longer work.

1. Use the current source package. Set `name` in [wrangler.toml](../worker/wrangler.toml) to your existing Worker name, preserve account-specific settings and custom domains, and keep the `AI` binding.
2. Run the tests and deploy below. Retain a valid `SESLE_TOKEN` and any Live secret you still use. Remove obsolete proxy secrets from this Worker in the Cloudflare dashboard.
3. Reconnect each updated client. Select a model from the table and verify the connection again. Try a short recording and Compose separately to check speech and editor access.

## Test and deploy

1. Install Node.js 22 or later. For a new deployment, choose a unique name in `worker/wrangler.toml` to avoid replacing an existing service.
2. Run these commands from the project root. The Node tests use local fixtures. If you have the standalone `workerd` binary, also run `workerd test test.capnp` from the Worker directory for an offline runtime check with a fake AI binding and WebSocket service.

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

## Connect on Android

1. Open **Choose provider → Cloudflare** during setup or **Settings → Provider and model → Cloudflare** later. Pick a model.
2. Tap **Set up connection**. Enter the HTTPS origin printed by Wrangler, such as `https://sesle.example.workers.dev`, and the matching `SESLE_TOKEN`. Omit paths, query strings and port numbers. Never enter a provider API key in the token field.
3. Tap **Verify and save**. This checks the URL, token, binding presence, protocol and model list without sending audio or running inference. Real requests can cost money. Only a real request checks account access, Live credentials, quota and billing.
4. Under **Settings → Spoken language**, try **Auto** and a manual language hint. Switch back to **Auto** for mixed-language speech.

## What the Worker sends

File mode uploads the new recording when you stop. Live streams audio while recording. Cancellation cannot recall data already sent. Sesle warns after four minutes and stops automatically at five. The Worker accepts WAV files up to 9,600,044 bytes, enough for five minutes of 16 kHz, 16-bit mono audio. Model limits and Worker CPU limits can further restrict long uploads.

Smart editing sends the transcript for cleanup. **Compose always uses the editor**, even with Smart editing off. Revise includes the current one or two drafts with new instructions. On iOS, meeting summaries and questions use the selected meeting transcript. Ordinary Android note dictation sends the new recording and any requested transcript edit. Existing note contents stay on the device. Android dictionary and snippet expansion runs locally for ordinary dictation. See [privacy](../PRIVACY.md) and the [Android test guide](testing.md).

## Worker protocol v2

Each request uses `Authorization: Bearer <SESLE_TOKEN>`. POST requests require a known content length.

- `GET /models` returns `{"sesle":2,"editor":"@cf/openai/gpt-oss-20b","data":[{"id":"@cf/openai/whisper-large-v3-turbo"},{"id":"elevenlabs/scribe-v3"}]}`. The Worker adds `{"id":"scribe_v3_live"}` when the Live secret is configured.
- `POST /audio/transcriptions` accepts multipart `model`, `file` of type `audio/wav` and optional `language`. It returns `{"text":"…"}`.
- `GET /live` upgrades to a WebSocket. It accepts an optional `language` query parameter. The Worker contacts a fixed ElevenLabs endpoint and rejects redirects.
- `POST /chat/completions` accepts JSON with exactly two `messages` containing instructions and input, in that order. Each content string is limited to 32,768 UTF-16 units and the request to 131,072 bytes. The Worker calls the fixed editor using the [Responses format](https://developers.cloudflare.com/workers-ai/configuration/open-ai-compatibility/#responses-api-for-gpt-oss). Output is capped at 2,048, 4,096 or 8,192 tokens depending on input length. It returns only final text in `choices[0].message.content` with `finish_reason` set to `stop`. Reasoning items are omitted. Incomplete or refused responses fail.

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
