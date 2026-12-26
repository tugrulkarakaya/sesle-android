# Speech providers

Start with **OpenRouter · Whisper Turbo** and a personal [OpenRouter API key](https://openrouter.ai/settings/keys). For a first test, record a short, non-sensitive sentence and compare the result with the original. Provider access, usage limits, retention and charges depend on your account. A successful verification checks model metadata without sending a recording. It cannot confirm your remaining credit, permission to run the editor, or transcription accuracy.

## Routes and defaults

| Connection | File transcription | Smart editing, Compose and meeting text |
|---|---|---|
| [Groq](https://console.groq.com/docs/speech-to-text) | `whisper-large-v3-turbo` or `whisper-large-v3` | `openai/gpt-oss-20b` |
| [OpenRouter](https://openrouter.ai/docs/guides/overview/multimodal/stt) | `openai/whisper-large-v3-turbo` or `openai/whisper-large-v3` | GPT-OSS 20B, GPT-6 Luna, GPT-OSS 120B or custom chat ID |
| [OpenAI](https://developers.openai.com/api/docs/guides/speech-to-text/) | `gpt-transcribe` | `gpt-6-luna` |
| [Google Gemini](https://ai.google.dev/gemini-api/docs/audio) | `gemini-3.5-flash-lite` or `gemini-3.8-flash` | Selected Gemini model |
| Personal Cloudflare Worker | Workers AI Whisper Turbo or ElevenLabs Scribe V3 | Workers AI `@cf/openai/gpt-oss-20b` |

For direct connections, use the matching [OpenAI key](https://platform.openai.com/api-keys), [Gemini key](https://aistudio.google.com/apikey) or [Groq key](https://console.groq.com/keys). API billing can be separate from a consumer subscription. The app sends each request to the selected route only. OpenRouter may choose a different upstream provider within that route.

## OpenRouter

1. In **Settings → Provider & key**, choose an OpenRouter Whisper model. Enter the OpenRouter key in the secure field. **Speech routing** affects transcription only. Auto lets OpenRouter choose. Price priority tries DeepInfra first. Speed priority tries Groq first. These preferences allow fallback. Rates and latency vary.
2. Choose a **Writing model**. GPT-OSS 20B is the default. Select GPT-6 Luna or GPT-OSS 120B, or enter a compatible chat model ID such as `openai/gpt-6-luna`. Model IDs cannot specify a different service address.
3. Tap **Verify and save**. Verification checks the key and speech endpoint metadata. Test the writing model with a short, non-sensitive draft. Compose, revisions and meeting tasks use this editor. No separate Groq, OpenAI or Worker key is needed.

## Direct OpenAI, Gemini and Groq

On upgrade, older Mini Transcribe selections use GPT Transcribe. OpenAI recommends it for recorded speech. GPT-6 Luna does not accept audio and processes the text after transcription. Check [retirement dates](https://developers.openai.com/api/docs/deprecations/) and [current prices](https://developers.openai.com/api/docs/pricing/).

[SpeechClient](../Sources/SesleCore/SpeechClient.swift) accepts separate transcription and editor model ID overrides for direct connections. Leave each field empty to use its default. For OpenAI and Groq, choose a speech model compatible with file transcription and an editor compatible with chat completions. Gemini overrides must support `generateContent`, structured JSON output and, for transcription, inline WAV audio. A model ID cannot change the service address. Provider catalogs and deprecations change, so test custom models with sample data.

## Personal Cloudflare Worker

1. [Deploy Worker v2](https://github.com/tugrulkarakaya/sesle-android/blob/main/docs/cloudflare.md) in your own Cloudflare account. Use the `AI` binding and a random `SESLE_TOKEN` of 32 to 512 printable ASCII characters without spaces. Verify Workers AI model availability and billing for your account. Only [Scribe Live](Live.md) additionally needs `ELEVENLABS_KEY`. The Worker does not use Groq.
2. Enter the HTTPS origin, for example `https://example.workers.dev`, with the matching Worker token. Omit paths, ports and query strings. The operator receives this token and submitted audio and text. Never enter an upstream provider key as the Worker token.
3. Verify the selected model again after updating. Existing Worker tokens stay in Keychain. The two previous Groq proxy selections migrate to Workers AI Whisper Turbo. A saved token alone cannot enable recording. Verification requires a version 2 response from `GET /models`, the selected speech model and the expected Workers AI editor. This cannot establish quota or model billing access. Test speech and writing separately.

The Worker limits file transcription to two allowed models and fixes the editor. Select a preset instead of entering an override. Speech uses `POST /audio/transcriptions`. Text goes to `POST /chat/completions` with exactly one system and one user message. Each message is limited to 32,768 UTF-16 units and the chat request to 131,072 bytes.

## What leaves the device

- **Dictate** uploads a WAV after recording on file models. Scribe Live sends audio during speech and cannot retract it when cancelled. Auto omits the language hint. A fixed two-letter language code guides recognition. Gemini receives inline audio and a transcription instruction. OpenRouter receives inline WAV via its transcription endpoint. Other file routes receive multipart audio. Each upload is bounded to 9,600,044 bytes, equivalent to five minutes of mono 16 kHz PCM16 with a standard WAV header.
- **Smart editing** sends the transcript for conservative cleanup. Local checks reject large rewrites and many changes to figures, negation, links or email addresses. The caller retains the original on failure. Review important names, figures and dates.
- **Compose** sends the spoken request as text to the editor even with Smart editing off. A revision includes the current one or two drafts. Each returned draft is limited to 8,192 UTF-16 units. Incomplete or malformed drafts are rejected. No message is sent to a recipient.
- **Meetings** can require multiple WAV uploads. Obtain consent before recording. Summarizing sends that meeting's transcript to the selected editor. Each question submits the question and that transcript again. Other meetings and previous answers are excluded. Long transcripts are divided into sections, then the editor combines the extracts in a final request. This can increase latency and cost. The client accepts up to 192,000 UTF-16 units of transcript, 12 sections and 2,048 units per question. Review summaries, owners and deadlines against the original transcript.
- **Saving a summary as a note** creates an independent note. It can enter file sync if you use that feature. Copying or sharing text makes it available outside the meeting view.

The speech client uses an ephemeral HTTPS session, disables cookies and caching, and refuses redirects. Cancellation can stop further requests. It cannot recall material already uploaded. Provider terms determine processing and retention after upload.

## Verification

Run `swift test --filter SpeechClientTests` in the package directory. The tests use simulated responses and inspect request contents without personal credentials. They cover all nine file routes, language hints, unsafe edits, incomplete drafts, meeting scope, request limits and error handling. Real-device recording, provider access, accuracy and pricing require separate checks.
