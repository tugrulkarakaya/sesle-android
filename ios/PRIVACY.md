# Privacy and data flow

Sesle has no developer-operated account. You choose who handles audio and each writing task. A provider account, API limits and costs are independent of the app.

**Audio leaves the device for transcription.** File models send a recording after Stop. Meeting recordings can require multiple requests. Scribe Live sends frames during recording. Cancellation cannot retrieve content already transmitted. With a personal Cloudflare Worker the Worker and downstream service receive the relevant requests. Use only a Worker you trust. See [Providers](docs/Providers.md) and [Live](docs/Live.md).

**Cloudflare Direct.** Sesle stores the Cloudflare account ID and Workers AI token together in Keychain, separately from your personal Worker credentials. It sends them only to `api.cloudflare.com` for catalog checks and the tasks you select. The account ID is in the URL and the token is in the authorization header. No personal Worker is involved. [Cloudflare's data policies](https://developers.cloudflare.com/workers-ai/platform/data-usage/) apply.

**Routing.** OpenRouter receives your request and forwards it to the provider serving the selected model. A preferred provider can be replaced when unavailable. Speech and writing may be processed by different operators. Review [OpenRouter privacy settings](https://openrouter.ai/privacy) and provider terms. A personal Worker v2 uses Workers AI for its writing requests. You can select a separate writing service when ElevenLabs handles speech. Only the Live route uses an ElevenLabs secret. Direct [Anthropic](https://privacy.anthropic.com/) receives writing requests only when selected. A Claude request via OpenRouter uses the OpenRouter endpoint and key. Direct OpenAI refuses OpenRouter and Anthropic keys. Each service uses its own Keychain account. Separate writing keys stay distinct from speech keys, including when the provider is the same.

**Writing requests.** Each task follows the default editor unless you explicitly select a different provider or model. Smart editing sends the transcript to its selected editor. Compose sends spoken instructions as text, including translation requests. Revise by voice sends the new instructions and current draft or pair to the selected revision service. That also applies with Smart editing off. The existing note and surrounding host field are excluded. A summary or question sends the selected meeting transcript to the speech connection’s default editor, plus the question where applicable. This can require multiple calls. Providers apply their own retention and data policies.

**Estimates.** Monthly examples use fixed local rates and a sample workload. They do not retrieve billing records. Verification checks the selected service’s metadata, including budget indicators returned for an OpenRouter key.

**Local storage.** Credentials and the optional sync passphrase use the device Keychain. The app seals its local library and preferences with AES-GCM using a separate device-only Keychain key. The app excludes that folder from backups. Saved notes, meetings, dictionary and snippets stay until removed. Dictation history starts on, holds up to 30 entries and prunes entries older than seven days on the next relevant app access. Turning it off clears saved history. Compose, meetings and in-note speech skip history. Word and time counters can be reset separately.

Device transfer is optional and independent of file sync. You can share notes, dictionary entries, snippets, model and writing settings, and provider credentials. All categories start off. Recordings, meetings, history, permissions, analytics settings and sync credentials are excluded. An exported note or snippet can itself contain sensitive text.

The operating system shares an encrypted .seslecopy file with the destination you select. The recipient or share service may keep it. The camera is used only when you choose to scan a transfer QR. Scanning is local. The QR encodes the same code you can type. Treat it as a secret and keep it separate from the file.

A four-digit code offers limited protection. Copies containing API keys require a randomly generated 20-character code. Anyone with the file and code can reuse the keys and incur charges. Share keys only between your own trusted devices. Sesle protects the last code locally and allows you to reopen it for 15 minutes or until you replace or forget it. Expired codes are removed on the next lookup. Copies do not expire. Revoke exposed credentials with the provider.

**Temporary content.** File recording uses an iOS-protected temporary WAV, removed on success or discard. An interrupted request can keep the file available for retry within the app process. Old temporary takes are removed at the next clean launch. A crash, suspension, uninstallation or the OS purging temporary storage may interrupt recovery. Streaming audio uses memory buffers. Current Compose drafts and one undo step stay in memory. Copy uses a local clipboard item with a two-minute expiration. Explicit sharing and export can create external copies. Dictionary JSON is plaintext.

**Shortcuts.** Running the iOS 18+ Dictate with Sesle action a second time returns that shortcut recording's completed dictation to Apple Shortcuts. It skips the keyboard transfer. Only use shortcuts you trust. Later actions can copy, store or share the result outside the app. Those actions control their own storage and clipboard settings.

**Keyboard.** Basic typing works without Full Access. Full Access has broad operating-system permissions. Sesle uses it to coordinate an encrypted, short-lived transfer with the host app. There is no microphone capture or network request from the keyboard. A recording session can share dictation or Compose results when enabled. The keyboard does not request the text before or after the cursor. An unconsumed preview can appear in another eligible field within two minutes. Inserting a selected result consumes the transfer. Expired transfers are rejected and removed on the next accessible cleanup. Turn off sharing or clear the pending result from Settings.

**Optional file sync.** Only explicitly saved notes, dictionary entries, snippets and revision/deletion metadata enter the encrypted sync document. A meeting summary saved as a note is now a note. The Files provider can see metadata such as the filename and retain earlier copies. Disconnecting leaves local and remote entries intact. Keep separate backups and the passphrase. See [Sync](docs/Sync.md).

Removing a key in the app does not revoke it at the provider. Keychain items may survive uninstall. Before handing over a device, remove credentials, disconnect sync, delete saved content and revoke credentials at the provider if appropriate. Delete external exports separately.


## Daily updates

App Store installations query Apple with the app bundle ID and storefront country or region. TestFlight and third-party marketplaces manage their own updates. Local development builds check GitHub releases. The app independently checks GitHub for signed model data roughly once a day and on request. GitHub sees normal connection metadata such as the IP address and a cache validator. These checks never send provider keys, recordings, transcripts or notes. The app caches release metadata, model data and check times locally.

## Optional local notifications

On first launch, Sesle requests notification permission. Granting it enables weekly summaries for active weeks with statistics and a one-time setup reminder if a key is missing. Connecting cancels the reminder. The Compose tip is optional. Change these choices in Settings → Notifications. No notification server or push token is used. Notification previews may show dictation duration, word count and the change since last week on your lock screen. They never include transcripts, notes, audio or API keys. The operating system handles pending and delivered notifications. You can also disable notifications in system settings.

With statistics enabled, the encrypted local counters include recent weekly totals and progress up to ten dictations. Reset counts to erase these totals and progress. Local preferences remember notification choices, scheduled times, whether you dismissed the invitation and whether the Compose tip is still relevant. These settings and counts are excluded from file sync.

## Optional usage and diagnostics

Source builds without configured reporting services send no telemetry. Configured services start enabled and can be turned off separately in **Settings → Usage and diagnostics**. PostHog receives usage events and Sentry receives performance traces and handled error reports. These include platform, mode, provider, speech model, writing service, elapsed times and result or error categories. The services can see the network IP address and request metadata.

The reports contain no audio, transcripts, drafts, notes, provider credentials, screenshots or persistent user identifier. Disabling reporting stops future events. It cannot recall data already sent. See the [configuration and data fields](docs/telemetry.md), [PostHog privacy policy](https://posthog.com/privacy) and [Sentry privacy policy](https://sentry.io/privacy/).
