# Speech providers

Tap **Connect a provider**, follow **Sign up and create a Groq key**, paste the [new key](https://console.groq.com/keys) and tap **Verify and save**. One model-list request checks for Whisper Turbo and GPT-OSS 20B. This setup sends audio and text to Groq. Record a non-sensitive sentence and compare with the original. Model verification sends no recording or sample text. It cannot guarantee paid inference access, future credit or accuracy.

Choose **Advanced** to see the full form before connecting. Connected users open this form directly via **Settings → Provider & key**. The **Audio** section changes your transcription service only after **Verify and save**. A changed speech connection also updates tasks labeled **Default**. Check the rows before committing.

## Routes and defaults

| Connection | File transcription | Default editor and meeting text |
|---|---|---|
| [Groq](https://console.groq.com/docs/speech-to-text) | `whisper-large-v3-turbo` or `whisper-large-v3` | `openai/gpt-oss-20b` |
| [OpenRouter](https://openrouter.ai/docs/guides/overview/multimodal/stt) | `openai/whisper-large-v3-turbo` or `openai/whisper-large-v3` | GPT-OSS 20B by default, with GPT-6 Luna, GPT-OSS 120B, Claude or custom chat IDs available |
| [OpenAI](https://developers.openai.com/api/docs/guides/speech-to-text/) | `gpt-transcribe` | `gpt-6-luna` |
| [Google Gemini](https://ai.google.dev/gemini-api/docs/audio) | `gemini-3.5-flash-lite` or `gemini-3.8-flash` | Selected Gemini model |
| Cloudflare Direct | Workers AI Whisper Turbo | GPT-OSS 20B |
| Personal Cloudflare Worker | Workers AI Whisper Turbo or ElevenLabs Scribe V3 | Workers AI `@cf/openai/gpt-oss-20b` |

For direct connections, use the matching [OpenAI key](https://platform.openai.com/api-keys), [Gemini key](https://aistudio.google.com/apikey) or [Groq key](https://console.groq.com/keys). API billing can be separate from a consumer subscription. The app sends each request to the selected route only. OpenRouter may choose a different upstream provider within that route.

## Separate writing models

1. Under **Writing**, open **Smart editing**, **Compose** or **Revise by voice**. Choose a provider and model. Each task can have a different destination. Compose handles requested translations. A revision sends the instructions and previous draft or pair.
2. Use the provider’s saved key if available, or add a separate writing key. Each provider has one shared writing-only key slot, scoped by origin for Workers. Updating a slot affects every task using it. An Anthropic key cannot authenticate to OpenRouter, or vice versa.
3. Tap **Verify and save** in the task. Verification checks model metadata for the chosen service. A custom OpenRouter ID may be private, so Sesle checks the key and ID syntax only. A :free writer still requires a valid key but can have zero credit. Test custom IDs with an invented sample. This saves just the writing choice and leaves even unsaved speech edits alone. Changes to speech will no longer move this task. **Use default** releases one choice. **Reset writing models** restores all three to the active connection’s default. Resetting keeps stored keys. Use **Remove connection** separately to forget a key.

For example, keep Groq Whisper Turbo for audio and GPT-OSS 20B for Smart editing. Select **Compose → Anthropic → Claude Haiku 5.5** with a [direct key](https://platform.claude.com/settings/keys), then **Revise by voice → OpenRouter → Claude Sonnet 5.6** with an [OpenRouter key](https://openrouter.ai/settings/keys). Only the revision includes the current draft. Check the recipients before using confidential content.

Direct Anthropic supports `claude-haiku-5-5` and `claude-sonnet-5-6` through its Messages API. OpenRouter uses `anthropic/claude-haiku-5.5` and `anthropic/claude-sonnet-5.6` through chat completions. Groq offers GPT-OSS 20B or 120B. Direct OpenAI offers GPT-6 Luna, and Gemini offers both Flash models. A missing key or failed writer cannot silently redirect text to a different provider. Failed smart editing keeps the raw text for review.

## OpenRouter

1. In **Settings → Provider & key**, choose an OpenRouter Whisper model. Enter the OpenRouter key in the secure field. **Speech routing** affects transcription only. Auto lets OpenRouter choose. Price priority tries DeepInfra first. Speed priority tries Groq first. These preferences allow fallback. Rates and latency vary.
2. Choose a **Writing model**. GPT-OSS 20B is the default. Select GPT-6 Luna, GPT-OSS 120B or Claude, or enter a compatible chat model ID such as `openai/gpt-6-luna`. Model IDs cannot specify a different service address.
3. Tap **Verify and save**. Verification checks the key and speech endpoint metadata. Test the writing model with a short, non-sensitive draft. Meeting tasks and any writing tasks still set to Default use this editor. No separate Groq, OpenAI or Worker key is needed.

## Direct OpenAI, Gemini and Groq

On upgrade, older Mini Transcribe selections use GPT Transcribe. OpenAI recommends it for recorded speech. GPT-6 Luna does not accept audio and processes the text after transcription. Check [retirement dates](https://developers.openai.com/api/docs/deprecations/) and [current prices](https://developers.openai.com/api/docs/pricing/).

[SpeechClient](../Sources/SesleCore/SpeechClient.swift) accepts separate transcription and editor model ID overrides for direct connections. Leave each field empty to use its default. For OpenAI and Groq, choose a speech model compatible with file transcription and an editor compatible with chat completions. Gemini overrides must support `generateContent`, structured JSON output and, for transcription, inline WAV audio. A model ID cannot change the service address. Provider catalogs and deprecations change, so test custom models with sample data.

## Cloudflare Direct

Use this connection for Whisper Turbo and GPT-OSS without deploying a Worker. A Cloudflare account and network access are required.

1. Open [Workers AI](https://dash.cloudflare.com/?to=/:account/ai/workers-ai) and choose **Use REST API**. Copy the 32-character **Account ID**.
2. Choose **Create a Workers AI API Token**. Restrict it to that account with **Workers AI Read** and **Workers AI Edit**. Keep the token private. Avoid using a global API key or a Worker access code. See [Cloudflare's REST instructions](https://developers.cloudflare.com/workers-ai/get-started/rest-api/).
3. In **Settings → Provider & key**, expand **Advanced** if needed. Under **Audio**, select **Cloudflare Direct · Whisper Turbo**. Paste the two values into their respective fields and tap **Verify and save**. This checks the model catalog without sending a recording or generating text. A real request is still needed to confirm inference permissions and available quota.
4. Use **Auto** or choose a spoken language. Try a short, non-sensitive recording. GPT-OSS 20B handles writing by default. Under **Writing**, open Smart editing, Compose or Revise by voice. Select **Cloudflare Direct** and **GPT-OSS 120B** to try the larger model. Existing per-task choices stay in place when you change speech providers.

The app sends speech as base64 WAV to [Whisper Turbo](https://developers.cloudflare.com/workers-ai/models/whisper-large-v3-turbo/) and text to the non-streaming [Responses API](https://developers.cloudflare.com/workers-ai/configuration/open-ai-compatibility/#responses-api-for-gpt-oss). Both use the fixed host `api.cloudflare.com`. Verification uses the account model search endpoint. Only the account ID goes into the URL. The token travels in the authorization header.

**Cloudflare Worker** remains available for existing deployments, including Scribe and Live. These connections use separate credentials. Removing one preserves the other. To switch accounts, enter a new token along with the new ID. Costs assume one shared daily Workers AI allowance. Other usage on the same account can reduce it.

Meeting summaries and questions use the speech connection’s default editor.

## Personal Cloudflare Worker

1. [Deploy Worker v2](https://github.com/tugrulkarakaya/sesle-android/blob/main/docs/cloudflare.md) in your own Cloudflare account. Use the `AI` binding and a random `SESLE_TOKEN` of 32 to 512 printable ASCII characters without spaces. Verify Workers AI model availability and billing for your account. Only [Scribe Live](Live.md) additionally needs `ELEVENLABS_KEY`. The Worker does not use Groq.
2. Enter the HTTPS origin, for example `https://example.workers.dev`, with the matching Worker token. Omit paths, ports and query strings. The operator receives this token and submitted audio and text. Never enter an upstream provider key as the Worker token.
3. Verify the selected model again after updating. Existing Worker tokens stay in Keychain. The two previous Groq proxy selections migrate to Workers AI Whisper Turbo. A saved token alone cannot enable recording. Verification requires a version 2 response from `GET /models`, the selected speech model and the expected Workers AI editor. This cannot establish quota or model billing access. Test speech and writing separately.

The Worker supports two file transcription presets. Older v2 deployments expose GPT-OSS 20B. Under a writing task choose **Cloudflare Worker** and **Check available models** to discover GPT-OSS 120B. The Worker must explicitly advertise `@cf/openai/gpt-oss-120b` in `editors` on `GET /models`. Verification rechecks the selected model, and the chat body includes its exact ID. Speech uses `POST /audio/transcriptions`. Text goes to `POST /chat/completions` with exactly one system and one user message. Each message is limited to 32,768 UTF-16 units and the chat request to 131,072 bytes.

## What leaves the device

- **Dictate** uploads a WAV after recording on file models. Scribe Live sends audio during speech and cannot retract it when cancelled. Auto omits the language hint. A fixed two-letter language code guides recognition. Gemini receives inline audio and a transcription instruction. OpenRouter receives inline WAV via its transcription endpoint. Other file routes receive multipart audio. Each upload is bounded to 9,600,044 bytes, equivalent to five minutes of mono 16 kHz PCM16 with a standard WAV header.
- **Smart editing** sends the transcript for conservative cleanup. Local checks reject large rewrites and many changes to figures, negation, links or email addresses. The caller retains the original on failure. Review important names, figures and dates.
- **Compose** sends the spoken request as text to the editor even with Smart editing off. A revision includes the current one or two drafts. Each returned draft is limited to 8,192 UTF-16 units. Incomplete or malformed drafts are rejected. No message is sent to a recipient.
- **Meetings** can require multiple WAV uploads. Obtain consent before recording. Summarizing sends that meeting's transcript to the speech connection’s default editor. Each question submits the question and that transcript again. Other meetings and previous answers are excluded. Long transcripts are divided into sections, then the editor combines the extracts in a final request. This can increase latency and cost. The client accepts up to 192,000 UTF-16 units of transcript, 12 sections and 2,048 units per question. Review summaries, owners and deadlines against the original transcript.
- **Saving a summary as a note** creates an independent note. It can enter file sync if you use that feature. Copying or sharing text makes it available outside the meeting view.

The speech client uses an ephemeral HTTPS session, disables cookies and caching, and refuses redirects. Cancellation can stop further requests. It cannot recall material already uploaded. Provider terms determine processing and retention after upload.

## Monthly example

**Provider & key → Monthly example** calculates a 30-day example in USD locally. Rates are a snapshot dated 26 December 2026. Open the same example in a writing task to preview an unverified choice without changing any settings. The sample has 30 audio minutes per day, 50 edits with 500 input and 100 output tokens each, five drafts and five revisions with 1,500 input and 400 output tokens each. With Smart editing off, the estimate omits the edits. The full profile uses 15 audio hours, 1.20 million input tokens and 0.27 million output tokens. The default Groq example costs $0.60 for speech and $0.3012 for writing.

| Provider | Speech in USD | Text in USD per million input / output tokens |
|---|---|---|
| [Groq](https://console.groq.com/docs/models) | Turbo $0.04/h, V3 $0.111/h | GPT-OSS 20B $0.17 / $0.36, 120B $0.33 / $0.71 |
| [OpenRouter](https://openrouter.ai/models) | Turbo $0.011988–$0.04/h, V3 $0.027–$0.111/h | GPT-OSS 20B $0.03 / $0.13, 120B $0.09 / $0.36. Luna and Claude use the rates below. |
| [OpenAI](https://developers.openai.com/api/docs/pricing/) | $0.27/h | GPT-6 Luna $0.10 / $0.50 |
| [Anthropic](https://platform.claude.com/docs/en/about-claude/pricing) | Text only | Haiku 5.5 $0.10 / $0.50, Sonnet 5.6 $2 / $10 |
| [Gemini](https://ai.google.dev/gemini-api/docs/pricing) | 1,920 audio tokens and 200 transcript tokens per minute, plus 100 input tokens per request for 60 requests/day | Flash-Lite $0.30 / $2.50. Flash 3.8 $0.75 / $3.75 through December, $1.50 / $7.50 from January 2027 |
| [Workers AI](https://developers.cloudflare.com/workers-ai/platform/pricing/) | Whisper 46.63 neurons/min | GPT-OSS 20B 18,182 / 27,273 neurons per million, 120B 31,818 / 68,182 |
| [Scribe](https://elevenlabs.io/pricing/api) | Worker file $0.003333/min, Live $0.22/h | Uses the selected writing route |

Workers AI rows use $0.011 per 1,000 neurons. The lower total subtracts one shared 10,000-neuron allowance per day across speech and writing with evenly distributed usage. The upper total assumes it is already spent. Scribe charges remain separate. OpenRouter ranges include speech fallback, including when you select a priority. Unknown models show an unknown price and a subtotal of known rows only. Custom IDs that exactly match a known model on its original provider use that model’s rate.

Short Groq clips are subject to a ten-second minimum. Meeting summaries, questions, retries, variable thinking tokens, account or hosting fees and taxes are excluded. Free tiers, routing, pricing changes and account terms affect real charges. Check the provider dashboard for actual use. [Estimator source](../Sources/SesleCore/MonthlyEstimate.swift).

## Verification

Run `swift test --filter SpeechClientTests` and `swift test --filter MonthlyEstimateTests` in the package directory. The tests use simulated responses and inspect request contents without personal credentials. They cover all nine file routes, language hints, unsafe edits, incomplete drafts, meeting scope, request limits and error handling. Real-device recording, provider access, accuracy and pricing require separate checks.
