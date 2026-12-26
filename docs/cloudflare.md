# Sesle 0.6.1 · Personal Cloudflare Worker

Use a Worker if you want to switch between Groq, Workers AI and ElevenLabs through one connection. **Groq, OpenAI and Gemini also work directly** with their own API keys. The Worker has no OpenAI or Gemini route.

When you choose Cloudflare, audio passes through your Worker to the selected transcription service. With smart editing on, the transcript also passes through your Worker to Groq. The phone stores your Worker address and access token. Keep the provider credentials in Worker secrets.

## Choose your model

| Selection under Cloudflare | What the Worker needs |
|---|---|
| Groq · Whisper Turbo or Whisper V3 | `GROQ_KEY` with access to the selected model |
| Workers AI · Whisper Turbo | Workers AI quota and the `AI` binding |
| ElevenLabs · Scribe V3 | The `AI` binding, access to `elevenlabs/scribe-v3` and eligible Cloudflare billing |
| ElevenLabs · Scribe V3 Live | `ELEVENLABS_KEY` with real-time transcription access |
| Smart editing with any of these models | `GROQ_KEY` with access to `openai/gpt-oss-20b` |

Check [Scribe V3 availability and pricing](https://developers.cloudflare.com/ai/models/elevenlabs/scribe-v3/) for your Cloudflare account. The file model uses Cloudflare billing. The ElevenLabs key is used only for Live.

## Update an existing Worker

Installing the APK leaves your deployed Worker unchanged. Older Workers may reject or ignore newer language codes and reject recordings over one minute. A successful connection check does not test these features.

Use the `worker` directory from the current source package. Set `name` in [wrangler.toml](../worker/wrangler.toml) to your existing Sesle Worker name. Preserve any custom domain and account-specific settings. Check the `AI` binding, then run the tests and deployment below in the same Cloudflare account. Keep existing secrets if they are still valid.

## Test and deploy

1. Install Node.js 22 or later. For a new deployment, set a unique name in `worker/wrangler.toml` to avoid replacing an existing service.
2. From the project root, run the following commands. The tests use fixtures. Check that `whoami` lists the intended account.

```sh
cd worker
node --test test.mjs
npx wrangler@4 login
npx wrangler@4 whoami
```

3. This command creates an internet-accessible Worker or updates the Worker with that name. A new Worker rejects requests until a valid `SESLE_TOKEN` is set.

```sh
npx wrangler@4 deploy
```

4. For a new setup, run the provider commands you need from the table. Create a separate `SESLE_TOKEN` in a password manager. Use 64 random letters and digits. The minimum length is 32 characters. Run the token command last. Paste secrets into the interactive prompts so they stay out of source files and shell history.

```sh
npx wrangler@4 secret put GROQ_KEY
npx wrangler@4 secret put ELEVENLABS_KEY
npx wrangler@4 secret put SESLE_TOKEN
```

**Anyone with your token can spend your quota.** If it leaks, replace it with the last command and update the phone under **Settings → API keys → Cloudflare**. This Worker is for a single owner. A shared product would need per-user authentication, spending limits, rate limits and load testing.

## Connect on Android

1. Open **Choose provider → Cloudflare** during setup or **Settings → Provider and model → Cloudflare** later. Pick a model.
2. Tap **Set up connection**. Enter the HTTPS origin printed by Wrangler, such as `https://sesle.example.workers.dev`, and the matching `SESLE_TOKEN`. Omit paths, query strings and port numbers. Never enter a provider API key in the token field.
3. Tap **Verify and save**. The check verifies the Worker address and access token without sending audio. Make a short, non-sensitive recording to check model access, quota and billing. Real requests can cost money.
4. Under **Settings → Spoken language**, try **Auto**, then choose **Spanish** and repeat a short Spanish phrase. Switch back to **Auto** for mixed-language speech. After an upgrade, test file mode with a recording over one minute. If your quota allows, repeat with a recording close to five minutes.

## Language hints

With Auto, Sesle omits `language`. The Worker sets `multilang_mode=true` for Live. A manual choice sends one of the following 36 codes. The Worker forwards it as `language` for both Whisper routes and `language_code` for both Scribe routes. Language coverage and recognition quality depend on the model. Interface language is independent.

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

## Recording limits and troubleshooting

File mode uploads the recording when you stop. Live streams over a WebSocket while recording. Cancellation cannot recall data already sent. Both modes display the final text after you stop. Sesle warns after four minutes and stops automatically at five. The Worker accepts WAV files up to 9,600,044 bytes, enough for five minutes of 16 kHz, 16-bit mono audio. Individual providers can impose additional limits.

Dictionary corrections and snippets run on the phone after online processing. The recording can contain a spoken trigger. Personal lists, notes, history, counters and exported JSON files are never synced through the Worker. See [privacy](../PRIVACY.md) and the [Android test guide](testing.md).

| HTTP status | What to check |
|---|---|
| 400 | Language code, model ID or audio format |
| 401 | Matching Worker and phone tokens, then the provider credential |
| 413 | Worker version, file size and request content length |
| 426 | WebSocket upgrade support on the Live route |
| 429 | Account quota and rate limits |
| 502 | Model access, Cloudflare binding or upstream response |
| 503 | Required provider secret on the Worker |
