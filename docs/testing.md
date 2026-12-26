# Sesle 0.6.0 · Android device testing

Use Android 13 or later. Start with a blank draft and fictional text. **The demo, navigation and local writing tools work without an API key.** Real recordings require internet access and may use paid quota. Review the [privacy policy](../PRIVACY.md) before recording.

**Upgrading from 0.5.2?** Install an APK signed with the same certificate over your existing installation to keep local settings and data. The Accessibility service class changed in 0.6.0. If the bubble stops appearing, [enable the service again](#dictate-in-another-app). Uninstalling removes local keys, settings, notes, history, counters, dictionary and snippets. Use a separate test device or profile for fresh-install checks.

## First launch and navigation

1. Open **Dictate → Try a demo**. Tap the mic and then the square. A sample sentence should appear without a microphone prompt, recording or network request. You can repeat this later from **Settings → Help and privacy → Try a demo**.
2. Open **Library**. It should start on **History** the first time. Switch to **Notes**, then to the **Settings** tab. Android Back from either top-level page should return to **Dictate**.
3. Open **Settings → Smart editing → Writing styles → Personal**. Use the header arrow, Android Back and a tap outside a sheet in turn. Each should go up one level. Repeat and use **Close** to return directly to Settings. Enter the same flow from Dictate after setup and check that Close returns there.
4. In **Settings → App language**, switch among English, Turkish, Spanish, German, French and Portuguese. English is the default. Check that **Settings → Spoken language** stays unchanged. Search for a language, select it, then return to **Auto** for mixed-language tests.

On a Galaxy S22 Ultra or another phone with a tall navigation bar, try both gestures and three-button navigation. Increase the font size. Scroll to the bottom of **Smart editing** and check that **Done** is fully visible and tappable. Repeat with **Verify and save** on a new key form while the keyboard is open. The header should remain reachable as the body scrolls.

## Local dictionary and snippets

1. Open **Settings → Dictionary → Add word**. Enter `Groq` as the correct spelling and `Grok` as the frequent misspelling. Save it. In **Test locally**, type `Grok and Grokking`. Expect `Groq and Grokking`.
2. In **Settings → Snippets → Add snippet**, set the spoken phrase to `my sample signature`. Put `Alex Example` and `Test team` on separate lines. Try leaving before saving, keep the changes when prompted, then save. Enter the phrase in **Test locally** and check the line break.
3. In **Snippets → Import or export → Export JSON**, choose a private location. This file is **plain text**. Check that it contains only dictionary entries and snippets, without keys, notes, history or stats.
4. Delete only the sample snippet. Use **Import entries** to open the file. With just the two sample entries, expect one new entry and one duplicate skipped. Confirm, retest the snippet and remove the test file from storage.

## Connect and record

1. On **Dictate**, tap **Choose provider → Groq**. The key form opens directly with **Groq · Whisper Turbo** selected. Use **Get a Groq key** to open the provider’s website. Leave the model as shown or tap **Change model**. OpenAI and Gemini also open their own key forms with a default model.
2. Try saving an empty field and check the inline message. Enter your own key for the selected provider and tap **Verify and save**. Verification sends the key to that provider without sending audio. If testing Cloudflare, [deploy your own Worker](cloudflare.md) first. Choose a model, check its route and enter your Worker HTTPS address and `SESLE_TOKEN`. Keep provider keys on the Worker.
3. Tap **Microphone**. Try denying access once. Then grant access while using the app. If Android no longer prompts, use **Settings → Microphone → Open app info → Permissions → Microphone**. Dictate should work with the bubble disabled.
4. With **Auto** and **Smart editing** enabled, tap the mic. Wait for **Listening**, say “I won’t send fifteen pounds on Tuesday” and tap the square. Check the amount, day and negation. If the text changed, switch between **Original** and **Edited**. Verify that **Copy** copies the version on screen.
5. Select another model from the model row on Dictate or **Settings → Provider and model**. Repeat the same sentence several times on the same network with the same editing setting. The time beside the model measures the wait from stop to result. Record errors and timeouts alongside successful attempts.

### Editing checks

Repeat these with Smart editing on and off. Model wording can vary. Review the meaning as well as the punctuation.

| Say | Check |
|---|---|
| “Um, meet me tomorrow morning, sorry, tomorrow afternoon.” | The correction is clear and the final time is afternoon. |
| “It might be Tuesday or Wednesday. I’m still not sure.” | Both days and the uncertainty survive. |
| “First buy milk, second buy bread.” | The list keeps the order without adding an item. |
| “My sample signature.” | The saved snippet expands locally with both lines. |

For mixed-language dictation, switch between English and Turkish in one recording with **Auto** selected. Check for accidental translation or missing words. The provider receives what you say. Sesle applies your saved dictionary and snippets locally.

## Dictate in another app

1. Open **Settings → Dictation bubble → Enable bubble**. Read the disclosure and try **Not now**. Confirm that Dictate still works. To test insertion, reopen the disclosure, select **Agree and open settings**, then enable **Sesle dictation bubble** under Android Accessibility. Look under **Installed apps** on some devices. Review [Android’s restricted settings guidance](https://support.google.com/android/answer/12623953?hl=en) if blocked. Grant access only to an installation you trust.
2. Open **Settings → Dictation bubble → Bubble appearance**. Preview all four sizes, adjust opacity and enable **Shrink when idle**. Try the dot and instant search-field options. **Save** should return to Dictation bubble.
3. Open an empty draft in a notes app. Tap a text field and drag the idle bubble to either edge. After three seconds, tap the smaller bubble, wait for the timer, speak and tap the square. Leave the cursor in place. Expect one insertion. Sesle should never send a message.
4. In **Settings → Writing styles**, set the styles below. With Smart editing enabled, say “Okay see you tomorrow” in a draft in each app. Compare capitalization and punctuation. Webmail uses the browser’s group.

| App | Group and style | Example |
|---|---|---|
| WhatsApp or Telegram | Personal → Very casual | okay see you tomorrow |
| Slack or Teams | Work → Enthusiastic | Okay, see you tomorrow! |
| Gmail or Outlook | Email → Formal | Okay, see you tomorrow. |
| Chrome or Sesle | Other → Casual | Okay see you tomorrow |

### Gestures and safety

Use **Settings → Dictation bubble → Bubble controls** for the following checks.

- Hold the bubble still, speak once the timer starts and release. Check for one insertion. Repeat and slide away before releasing to cancel. A second finger or a change of focus should never cause a duplicate or misplaced insertion.
- Drag before recording to **Pause 10 min**. Check another app, then choose **Resume bubble** on Dictate. Repeat and let the pause expire. Focus a supported field again.
- Drag to **Hide in this app**. Test another field in that app and one in another notes app. Restore the excluded package under **Excluded apps → Show bubble again**.
- With a physical keyboard, check that hiding the on-screen keyboard normally hides the bubble. Turn off **Require on-screen keyboard** and repeat. The editor still needs an active input connection.
- Check that the bubble stays hidden inside Sesle, on the lock screen and in password, phone and numeric fields. Some financial apps are blocked. Coverage is limited and banking websites are not detected. Never test with sensitive data.
- Move the cursor or change fields while a result is pending. Check that text is never inserted at the new destination automatically. If **Copy** appears, verify the target before pasting manually.

## Library and retention

1. Open **Library → Notes → New note**. Write a short note, choose **Pin to top**, save and find it by searching. On Dictate, use **Save as note** on a result. Check that both notes appear.
2. In **Library → History**, look for results from both Dictate and the bubble. New installations enable history. Updates preserve saved preferences, so use **Enable history** if needed. Copy from a row, then open an entry to review it. History keeps up to 30 results. Entries at least seven days old expire on the next journal access or dictation. Results over 8,192 characters are skipped.
3. **Only on a disposable test profile**, select **Manage history → Turn off and clear**. Check that saved notes remain. Dictate again, reopen Sesle and confirm history stays off.
4. Open **Library → History → Dictation stats**. Counting starts enabled and works independently of history. Check that recording time and word totals increase after a new dictation. Choose **Pause counting** and repeat. Totals should stay fixed. Words per minute is an estimate.

## Encrypted file sync

1. On a test device, create a sample note, term and snippet. Go to **Settings → File sync → Create encrypted file**. Choose a new writable document accessible to both devices. Use a unique password of at least 12 characters.
2. After upload, select **Open existing file** on the second device. Choose the same document. Check that a wrong password fails, then use the correct password. The note, term and snippet should appear. Credentials, history and counters should stay local.
3. Edit the note on the second device and tap **Sync now**. Wait for the file provider to finish uploading before syncing on the first device. Check the edit. Sync one device at a time.
4. Choose **Disconnect file** and check that the local notes and document remain. See [sync conflicts and deletions](features.md#sync-between-two-android-devices) before testing conflicting edits.

## Cancellation, limits and cleanup

- Cancel a file-mode recording before tapping stop. No audio should upload and no text should appear. **Live streams during recording** and cancellation cannot recall audio already sent.
- Test network loss and a rejected key. Check that errors are understandable and a retry works after recovery. Close the key form during verification and check that a late response does not save a new credential or change screens.
- If your quota allows, record past one minute and then try a full five-minute session. Check the warning at four minutes and automatic processing at five. Update an older [Worker deployment](cloudflare.md) before testing.
- Remove disposable connections in **Settings → API keys → provider → Remove connection → Remove from device**. Revoke test credentials separately at the provider. Remove exported and synced test files separately from their storage locations.

For a bug report, include the app and Android versions, phone, keyboard, navigation mode, model and exact steps with fictional data. Keep credentials and private messages out of reports. Use [private reporting](../SECURITY.md) for security or privacy concerns.
