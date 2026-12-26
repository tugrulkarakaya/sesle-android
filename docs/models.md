# Choosing a speech and writing model

Sesle uses the recording for transcription and the resulting text for writing. The writing prompt depends on whether you are dictating, composing or revising. Dictation with smart editing off skips the writing request. Compose and revisions still use one. Provider prices and availability can change.

## OpenRouter with one key

1. In **Settings → Provider and model → OpenRouter**, enter an [OpenRouter API key](https://openrouter.ai/settings/keys). The app stores it separately from OpenAI. No Groq account or Worker is needed.
2. Choose **Whisper Turbo** for everyday replies or **Whisper V3** for a full-size alternative. Choose **Auto** to let OpenRouter select the speech provider. **Prefer lower cost** puts DeepInfra first. **Prefer speed** puts Groq first. These set a preference via `provider.order`. An alternative can handle the request. No provider, price or latency is guaranteed.
3. Select a writing model. **GPT-OSS 20B** is the default for low-cost cleanup. Try **GPT-6 Luna** for writing with OpenAI or **GPT-OSS 120B** for more complex drafts. A custom editor must accept chat completions and return text. Use its catalog ID, such as `openai/gpt-6-luna`. Never put a key or URL in this field.
4. Tap **Verify and save**. Sesle checks the key and selected speech model using metadata. This makes no recording or paid test prompt. Try a short invented dictation and Compose separately to check billing, accuracy and editor access. For another selection at the same service you can reuse the saved credential.

OpenRouter forwards requests to model providers. Speech priorities do not affect the editor. The provider processing the text may differ from the one processing the voice. Check account data preferences and actual per-request cost in OpenRouter's dashboard. [Speech API and routing](https://openrouter.ai/docs/guides/overview/multimodal/stt) · [Whisper Turbo endpoints](https://openrouter.ai/api/v1/models/openai/whisper-large-v3-turbo/endpoints)

## Direct OpenAI

The previous optional `gpt-4o-mini-transcribe` model is scheduled to retire on **February 26, 2027**. Saved selections now use `gpt-transcribe`, OpenAI's recommended model for recorded speech. This model charges $0.0045 per audio minute. The `languages[]` form field carries a manual hint. Auto omits it. The streaming alternative `gpt-live-transcribe` costs $0.017 per minute and targets live transcript updates.

**GPT-6 Luna accepts text and image input.** Sesle already used Luna to edit the transcript and write drafts. It uses the model with reasoning effort set to none. The separate GPT-4o mini text model is scheduled to retire on **January 14, 2027**. At standard short-context rates, Luna costs about 33% less per input token and 17% less per output token than that text model.

[Retirement dates](https://developers.openai.com/api/docs/deprecations/) · [Speech guide](https://developers.openai.com/api/docs/guides/speech-to-text/) · [GPT Transcribe](https://developers.openai.com/api/docs/models/gpt-transcribe/) · [Live transcription](https://developers.openai.com/api/docs/models/gpt-live-transcribe/) · [GPT-6 Luna](https://developers.openai.com/api/docs/models/gpt-6-luna/) · [GPT-4o mini](https://developers.openai.com/api/docs/models/gpt-4o-mini/)

## Price comparison

Approximate USD list rates checked December 26, 2026. Speech costs below assume one billed hour. Writing rates are per million tokens. Minimum durations, rounding, provider fallback, reasoning tokens, discounts, platform fees, taxes and account charges can change the actual cost. These estimates exclude free quotas.

| Speech connection | Model or endpoint | Per audio hour |
|---|---|---:|
| OpenRouter | Whisper Turbo on DeepInfra | $0.0120 |
| Personal Worker | Workers AI Whisper Turbo | $0.0308 |
| OpenRouter | Whisper Turbo on Groq or Prime Intellect | $0.0400 |
| Direct Groq | Whisper Turbo | $0.0400 |
| Direct OpenAI | GPT Transcribe | $0.2700 |

| Writing connection | Model | Input | Output |
|---|---|---:|---:|
| OpenRouter | GPT-OSS 20B | $0.03 | $0.13 |
| OpenRouter | GPT-OSS 120B | $0.09 | $0.36 |
| Direct OpenAI or OpenRouter | GPT-6 Luna | $0.10 | $0.50 |
| Personal Worker | Workers AI GPT-OSS 20B | $0.20 | $0.30 |
| Historical comparison | Direct GPT-4o mini text | $0.15 | $0.60 |

For example, 100 requests averaging 500 input and 100 output tokens cost about $0.0028 for GPT-OSS 20B via OpenRouter or $0.0100 for Luna, before speech charges. A long prompt or a revision including the previous draft increases input tokens. For Cloudflare, [10,000 free neurons per day](https://developers.cloudflare.com/workers-ai/platform/pricing/) cover at most about 214 minutes of Whisper Turbo at 46.63 neurons per minute if nothing else uses the allocation. Editing draws from the same allowance. See the [Worker v2 guide](cloudflare.md) for setup.

[OpenRouter chat catalog](https://openrouter.ai/api/v1/models) · [Whisper Turbo on Cloudflare](https://developers.cloudflare.com/workers-ai/models/whisper-large-v3-turbo/) · [GPT-OSS 20B on Cloudflare](https://developers.cloudflare.com/workers-ai/models/gpt-oss-20b/) · [Groq speech rates](https://console.groq.com/docs/speech-to-text)

## How to measure quality and delay

Use the same short Turkish, English and mixed-language samples on the same network. Include a negation, prices, names and a spoken correction. Compare the transcript with the recording first. Then compare the edited result with the original transcript and count unwanted changes. Track the median and slowest Stop-to-result times for comparable durations with editing off and on. Provider dashboards can measure different intervals. The automated tests use fixtures and do not establish live speed or recognition accuracy.
