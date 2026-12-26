# Scribe Live with a private Cloudflare Worker

**Cloudflare Worker · Scribe Live** sends audio while the app records. Use it when reducing the wait after Stop matters. The app collects final segments and returns one transcript. The keyboard does not stream audio, display partial words or insert anything automatically.

## Setup

1. Use a trusted deployment of the Sesle Worker that supports `GET /live` with a WebSocket upgrade. Configure `SESLE_TOKEN` and `ELEVENLABS_KEY` as Worker secrets. Use Worker v2 with the Workers AI binding named `AI` for writing and editing.
2. In **Provider & key**, open **Advanced** if needed. Choose **Cloudflare Worker · Scribe Live**. Enter the Worker's HTTPS origin, for example `https://example.workers.dev`, and its private token. Keep provider API keys out of the Worker token field. Use a random token of 32 to 512 printable ASCII characters without spaces.
3. Select automatic language detection or a supported spoken language. Verify the connection, then try a short recording. The Worker's model list verifies access to the Worker. Only a real WebSocket handshake and recording test the Live route, credentials and upstream availability.

The Worker and ElevenLabs receive the streamed audio. A request to edit, compose or revise sends the resulting text to Workers AI by default, or to the [separate writer](Providers.md#separate-writing-models) assigned to that task. Cancelling stops further work. It cannot withdraw audio already sent, and charges may still apply. Use a file model for long meetings or if you want to wait until Stop before uploading audio.

## Connection contract

- Each recording owns one `LiveConnection`. The client validates an HTTPS origin and builds a `wss` request to the same host. It rejects redirects and places the Worker token in the Authorization header. Automatic detection omits the language query. A manual language uses a code such as `?language=tr`.
- The app calls `append` with signed little-endian 16-bit mono PCM at 16 kHz. No WAV header is sent. Writes stay in order on a separate task. The input limit is 9,600,000 bytes, or five minutes.
- A 200 ms frame contains 3,200 samples. Each JSON message uses `message_type` equal to `input_audio_chunk`, `audio_base_64`, `sample_rate` equal to 16000 and an explicit `commit` flag. The Worker selects `scribe_v3_live`, `pcm_16000` and manual commits.
- The client keeps one frame for the final commit. At each 20-second boundary it waits for 400 ms of following audio before committing separately. A short tail stays in the same segment.
- Stop capture and flush the converter before calling `finish()` once. It drains accepted bytes and waits up to 15 seconds for all final acknowledgements. Partial messages and timestamped duplicates are ignored. An empty transcript, missing acknowledgement, malformed response or disconnection fails without returning a partial result.
- `cancel()` terminates the connection. The client never retries, reconnects or switches providers silently. Transport errors are mapped to safe error categories. No payloads or secrets are logged by this client.

## Verification

Run `swift test --filter SpeechLive` for offline protocol and transport tests. They use an in-memory socket. On a signed iPhone or iPad, verify the authenticated Worker upgrade over both Wi-Fi and cellular. Test automatic and manual languages, an exact 20-second stop, a longer recording, loss of network, cancellation, device lock and explicit insertion from the keyboard. Confirm that interruptions surface an error without replaying audio. A local test run does not verify a deployed Worker or provider quality, latency or billing.
