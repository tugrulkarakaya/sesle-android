# Speech providers

Start with **Groq · Whisper Turbo** and a personal [Groq API key](https://console.groq.com/keys). For a first test, record a short, non-sensitive sentence and compare the result with the original. Provider access, usage limits, retention and charges depend on your account. A successful verification checks model metadata without sending a recording. It cannot confirm your remaining credit, permission to run the editor, or transcription accuracy.

## Routes and defaults

| Connection | File transcription | Smart editing, Compose and meeting text |
|---|---|---|
| [Groq](https://console.groq.com/docs/speech-to-text) | `whisper-large-v3-turbo` or `whisper-large-v3` | `openai/gpt-oss-20b` |
| [OpenAI](https://developers.openai.com/api/docs/guides/speech-to-text/) | `gpt-transcribe` or the older `gpt-4o-mini-transcribe` | `gpt-6-luna` |
| [Google Gemini](https://ai.google.dev/gemini-api/docs/audio) | `gemini-3.5-flash-lite` or `gemini-3.8-flash` | Selected Gemini model |
| Personal Cloudflare Worker | Groq Whisper Turbo or V3, Workers AI Whisper Turbo, or ElevenLabs Scribe V3 via Workers AI | Groq `openai/gpt-oss-20b` via your Worker |

For direct connections, use the matching [OpenAI key](https://platform.openai.com/api-keys), [Gemini key](https://aistudio.google.com/apikey) or Groq key. API billing can be separate from a consumer subscription. The app sends each request to the selected route only. There is no automatic fallback to another provider.

[SpeechClient](../Sources/SesleCore/SpeechClient.swift) accepts separate transcription and editor model ID overrides for direct connections. Leave each field empty to use its default. For OpenAI and Groq, choose a speech model compatible with file transcription and an editor compatible with chat completions. Gemini overrides must support `generateContent`, structured JSON output and, for transcription, inline WAV audio. A model ID cannot change the service address. Provider catalogs and deprecations change, so test custom models with sample data.

## Personal Cloudflare Worker

Use a [compatible Sesle Worker](https://github.com/tugrulkarakaya/sesle-android/tree/main/worker) you control. Update older deployments separately. For [Scribe Live](Live.md), set the Worker’s ELEVENLABS_KEY and choose the Live route. Only the Worker identity and token are checked up front. The WebSocket handshake tests speech access when you actually start a recording.

1. Configure the Worker's `SESLE_TOKEN` with a random secret of at least 32 characters. Set `GROQ_KEY` on the Worker for Groq speech and **all** editing, Compose and meeting text requests. Workers AI models also need the `AI` binding and eligible billing.
2. Enter the HTTPS origin, such as `https://example.workers.dev`, and the matching Worker token on the phone. Leave off paths, ports and query strings. The Worker operator receives this token, the recordings and any submitted text. Never enter a provider key as the Worker token.
3. Verification calls `GET /models` and checks the Sesle marker and selected speech model. Test both speech and editing. Older Workers using an unsupported redirect mode can pass verification and fail requests to Groq with HTTP 502.

The Worker limits file transcription to an allowlist of four models and fixes the editor. Select a preset instead of entering an override. Speech uses `POST /audio/transcriptions`. Text goes to `POST /chat/completions` with exactly one system and one user message. Each message is limited to 32,768 UTF-16 units and the chat request to 131,072 bytes.

## What leaves the device

- **Dictate** uploads a WAV after recording on file models. Scribe Live sends audio during speech and cannot retract it when cancelled. Auto omits the language hint. A fixed two-letter language code guides recognition. Gemini receives inline audio and a transcription instruction. Other routes receive multipart audio. Each upload is bounded to 9,600,044 bytes, equivalent to five minutes of mono 16 kHz PCM16 with a standard WAV header.
- **Smart editing** sends the transcript for conservative cleanup. Local checks reject large rewrites and many changes to figures, negation, links or email addresses. The caller retains the original on failure. Review important names, figures and dates.
- **Compose** sends the spoken request as text to the editor even with Smart editing off. A revision includes the current one or two drafts. Each returned draft is limited to 8,192 UTF-16 units. Incomplete or malformed drafts are rejected. No message is sent to a recipient.
- **Meetings** can require multiple WAV uploads. Obtain consent before recording. Summarizing sends that meeting's transcript to the selected editor. Each question submits the question and that transcript again. Other meetings and previous answers are excluded. Long transcripts are divided into sections, then the editor combines the extracts in a final request. This can increase latency and cost. The client accepts up to 192,000 UTF-16 units of transcript, 12 sections and 2,048 units per question. Review summaries, owners and deadlines against the original transcript.
- **Saving a summary as a note** creates an independent note. It can enter file sync if you use that feature. Copying or sharing text makes it available outside the meeting view.

The speech client uses an ephemeral HTTPS session, disables cookies and caching, and refuses redirects. Cancellation can stop further requests. It cannot recall material already uploaded. Provider terms determine processing and retention after upload.

## Verification

Run `swift test --filter SpeechClientTests` in the package directory. The tests use simulated responses and inspect request contents without personal credentials. They cover all ten file routes, language hints, unsafe edits, incomplete drafts, meeting scope, request limits and error handling. Real-device recording, provider access, accuracy and pricing require separate checks.
