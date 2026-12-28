# Choosing speech and writing models

Android 0.13.0 and iOS 0.7.0 can refresh OpenRouter writing choices and selected speech and writing rates from the [signed catalog](../catalog/README.md). Existing selections stay in place. Check **Settings → Updates** for the active revision.

This guide covers Android. For iPhone and iPad, see [iOS providers and costs](../ios/docs/Providers.md). Each app includes offline defaults.

In Sesle for Android, one connection can handle everything, or you can pick a different writing model for each task. Costs below are estimates for comparison. Providers bill your own accounts.

## Start with one key

On Android, **Connect Groq** uses Whisper Turbo for speech, GPT-OSS 20B for Smart editing and Compose, and GPT-OSS 120B for Revise. Get a [Groq key](https://console.groq.com/keys), then verify and save it. To start with another provider, choose **Advanced**. In particular, [OpenRouter](https://openrouter.ai/settings/keys) offers Whisper and Claude with one key. [Cloudflare Direct](cloudflare.md#cloudflare-direct) uses an Account ID and a Workers AI token. A [personal Worker](cloudflare.md#personal-cloudflare-worker) is optional.

The **Models & cost** card on Dictate and **Settings → Models & cost** open the same settings. **API keys** manages credentials. To change audio destinations, tap **Speech recognition** in **Models & cost**. To change only one writing task, tap its row.

Every recording starts with speech recognition. At most one of the three writing tasks runs for that recording.

| Role | Data sent | A choice to try |
|---|---|---|
| Speech recognition | Your new recording | Whisper Turbo for everyday dictation. Compare full Whisper V3 on the same clips. |
| Smart editing | The transcript and cleanup instructions | GPT-OSS 20B for frequent edits. Turn off Smart editing to keep the raw transcript and skip this request. |
| Compose | Your transcribed writing instructions | Try GPT-OSS 120B for more involved instructions, or Claude Haiku 5.5 for short drafts. |
| Revise | New instructions and the current one or two drafts | Use the same model as Compose for consistency or test Claude Sonnet 5.6 on more complex revisions. |

**Auto** follows the speech service. Groq, the standard OpenRouter preset and Cloudflare Direct use 20B for editing and drafting and 120B for revisions. A personal Worker uses 120B for revisions only after verification reports support. A 20B-only Worker keeps 20B. Other OpenRouter presets, OpenAI and Gemini keep their selected writing model across automatic roles.

**Fixed** stays with your chosen provider and model even after you change speech services. **Use automatic selection** relinks one role. **Reset writing models** previews each automatic destination and clears all fixed choices after confirmation. Compose and Revise still work with Smart editing off.

**Check where your data goes.** A separate writing service receives text, including the current drafts when revising. The speech provider handles the recording. For example, selecting a direct Groq speech model and direct Claude for Compose requires two keys. Selecting both models through OpenRouter requires one OpenRouter key. Verification checks connection metadata. A short, invented recording followed by Compose and Revise tests actual model access and may incur charges.

## OpenRouter with one key

- For Whisper Turbo or Whisper V3, **Auto** lets OpenRouter choose the speech provider. A cost preference puts DeepInfra first. A speed preference puts Groq first. Both use `provider.order`, so OpenRouter may fall back to another provider. These preferences do not apply to writing.
- Open **Models & cost → Speech recognition → OpenRouter** to change the speech model, provider preference or writing defaults. With a saved connection there is no need to paste a key again. Under **Writing defaults**, choose a preset or enter a custom chat model ID. Examples include `anthropic/claude-haiku-5.5`, `anthropic/claude-sonnet-5.6`, `openai/gpt-6-luna`, `openai/gpt-oss-20b` and `openai/gpt-oss-120b`. This field takes a catalog ID. Keep keys and URLs out of it.
- OpenRouter forwards requests to model providers. Review data preferences, actual provider and per-request charges in its dashboard. See [speech API and routing](https://openrouter.ai/docs/guides/overview/multimodal/stt).

## Direct providers

**OpenAI** uses [GPT Transcribe](https://developers.openai.com/api/docs/models/gpt-transcribe/) for completed recordings and [GPT-6 Luna](https://developers.openai.com/api/docs/models/gpt-6-luna/) for writing. Manual language hints use `languages[]`. Auto omits the field. Saved selections for `gpt-4o-mini-transcribe` use `gpt-transcribe` ahead of the older model's [scheduled retirement](https://developers.openai.com/api/docs/deprecations/) on February 26, 2027.

**Anthropic** handles writing with a separate Claude API key. Choose a speech provider first. Direct model IDs are `claude-haiku-5-5` and `claude-sonnet-5-6`. OpenRouter uses the dotted IDs above.

**Gemini** can transcribe audio and generate text. Transcription incurs audio input, instructions and transcript output tokens. Smart editing incurs a separate text request.

## Price comparison

USD list prices checked **December 26, 2026**. Speech prices assume one billed hour. Writing prices are per million tokens at standard short-context rates.

| Speech connection | Model or endpoint | Per audio hour |
|---|---|---:|
| Direct Groq | Whisper Turbo / V3 | $0.040 / $0.111 |
| OpenRouter | Whisper Turbo · DeepInfra / Groq or Prime Intellect | $0.012 / $0.040 |
| OpenRouter | Whisper V3 · DeepInfra / Together / Groq | $0.027 / $0.090 / $0.111 |
| Direct or personal Worker | Workers AI Whisper Turbo | $0.0308 before daily allowance |
| Personal Worker | ElevenLabs Scribe V3 / Live | $0.200 / $0.220 |
| Direct OpenAI | GPT Transcribe | $0.270 |
| Direct Gemini | Flash-Lite or Flash | Token-based, see below |

| Writing connection | Model | Input | Output |
|---|---|---:|---:|
| Direct Groq | GPT-OSS 20B | $0.17 | $0.36 |
| Direct Groq | GPT-OSS 120B | $0.33 | $0.71 |
| OpenRouter | GPT-OSS 20B | $0.03 | $0.13 |
| OpenRouter | GPT-OSS 120B | $0.09 | $0.36 |
| Direct OpenAI or OpenRouter | GPT-6 Luna | $0.10 | $0.50 |
| Direct Anthropic or OpenRouter | Claude Haiku 5.5 | $0.10 | $0.50 |
| Direct Anthropic or OpenRouter | Claude Sonnet 5.6 | $2.00 | $10.00 |
| Direct Gemini | 3.5 Flash-Lite | $0.30 | $2.50 |
| Direct Gemini | 3.8 Flash through December 31, 2026 | $0.75 | $3.75 |
| Direct Gemini | 3.8 Flash from January 1, 2027 | $1.50 | $7.50 |
| Direct or personal Worker | Workers AI GPT-OSS 20B | $0.20 | $0.30 |
| Direct or personal Worker | Workers AI GPT-OSS 120B | $0.35 | $0.75 |

Sources for speech and writing include [Groq](https://console.groq.com/docs/models), [OpenRouter writing models](https://openrouter.ai/api/v1/models), OpenRouter [Turbo](https://openrouter.ai/api/v1/models/openai/whisper-large-v3-turbo/endpoints) and [V3](https://openrouter.ai/api/v1/models/openai/whisper-large-v3/endpoints) endpoints, [OpenAI](https://developers.openai.com/api/docs/pricing/), [Anthropic](https://platform.claude.com/docs/en/about-claude/pricing), [Gemini](https://ai.google.dev/gemini-api/docs/pricing), [Workers AI](https://developers.cloudflare.com/workers-ai/platform/pricing/), [Cloudflare Scribe](https://developers.cloudflare.com/ai/models/elevenlabs/scribe-v3/) and [ElevenLabs Live](https://elevenlabs.io/pricing/api).

## How the monthly estimate works

The estimate uses a fixed 30-day example. It does not read your recordings, history or provider balance.

- Each day includes 30 minutes of speech across 50 ordinary dictations, five Compose requests and five revisions. That totals 15 hours per month. Turning editing off leaves the 50 ordinary recordings in the estimate.
- Each edit uses 500 input and 100 output tokens. Each Compose request and each revision uses 1,500 input and 400 output tokens. With editing on, the monthly writing total is 1.20 million input and 270,000 output tokens.
- Gemini speech uses [1,920 audio tokens per minute](https://ai.google.dev/gemini-api/docs/audio), an estimated 100 instruction tokens per recording and 200 transcript output tokens per minute. The 3.8 Flash range compares a full month at each published rate.
- Workers AI shares 10,000 free neurons per day across the account, resetting at 00:00 UTC. The low estimate assumes this entire daily allocation is available to Sesle. The high estimate values all usage at $0.011 per 1,000 neurons. On the free plan, hitting the limit can stop requests. Scribe and Live have separate charges. See [Worker setup and upgrades](cloudflare.md#update-an-existing-worker).
- OpenRouter speech estimates span the listed endpoints. If an editor price is unknown, only known components contribute to the subtotal. Actual billing can differ with [Groq's 10-second minimum](https://console.groq.com/docs/speech-to-text), rounding, reasoning tokens, retries, routing, provider plans, credits, taxes and fees. The comparison excludes other free allowances, platform subscriptions and iOS meeting usage.

| Example with editing on | Estimated USD per 30 days |
|---|---:|
| Groq Whisper Turbo, 20B for editing and Compose, 120B for Revise | $0.96 |
| Groq Whisper Turbo and GPT-OSS 20B for all writing | $0.90 |
| OpenRouter Whisper Turbo, 20B for editing and Compose, 120B for Revise | $0.28–$0.70 |
| Workers AI Whisper Turbo, 20B for editing and Compose, 120B for Revise | $0.00–$0.84 |
| Groq Whisper V3 and GPT-OSS 120B | $2.25 |
| OpenRouter Whisper Turbo and Claude Haiku 5.5 | $0.43–$0.86 |
| Workers AI Whisper Turbo and GPT-OSS 20B | $0.00–$0.78 |
| Workers AI Whisper Turbo and GPT-OSS 120B | $0.00–$1.08 |

Workers AI Whisper Turbo uses 46.63 neurons per audio minute. GPT-OSS 20B costs 18,182 neurons per million input tokens and 27,273 per million output tokens. For GPT-OSS 120B the respective rates are 31,818 and 68,182 neurons. This daily workload uses about 1,399 neurons for speech, rising to about 2,372 total with 20B or 3,285 with 120B. Both fit within the daily allowance if no other usage consumes it.

## How to measure quality and delay

Use the same short Turkish, English and mixed-language samples on the same network. Include a negation, prices, names and a spoken correction. Compare each transcript with the recording, then compare each edit with the original transcript and count unwanted changes. Track the median and slowest Stop-to-result times with editing off and on. The automated tests use fixtures and establish neither live latency nor Turkish writing quality.
