# Sesle 0.14.3 · Android device testing

Use Android 13 or later. Start with a blank draft and fictional text. **The demo, navigation and local writing tools work without an API key.** Real recordings require internet access and may use paid quota. Review the [privacy policy](../PRIVACY.md) before recording.

**Upgrading?** Install version 0.14.3 (code 25) over an existing APK signed with the same certificate to keep local settings and data. The Accessibility service class changed in 0.6.0. If the bubble stops appearing, [enable the service again](#dictate-in-another-app). Uninstalling removes local keys, settings, notes, history, counters, dictionary and snippets. Use a separate test device or profile for fresh-install checks.

## First launch and navigation

On a fresh install, expect the Dictate screen with **Connect Groq** and a short explanation of why dictation needs a key. Expect one system notification request on first launch. Microphone and Accessibility remain separate. Open **Get Groq key** from the connection form, check that it takes you to the Groq console, then return to the form without creating a key. Close the form to try the demo.

In a build with reporting configured, open **Settings → Usage and diagnostics**. Turn off one service, restart the app and check that the switch stays off. Upgrading should preserve existing choices. A build without reporting destinations should hide this setting.

1. Open **Dictate → Try a demo**. Tap the mic and then the square. A sample sentence should appear without a microphone prompt, recording or network request. You can repeat this later from **Settings → Help and privacy → Try a demo**.
2. Open **Library**. It should start on **History** the first time. Switch to **Notes**, then to the **Settings** tab. Android Back from either top-level page should return to **Dictate**.
3. Open **Settings → Smart editing → Writing styles → Personal**. Use the header arrow, Android Back and a tap outside a sheet in turn. Each should go up one level. Repeat and use **Close** to return directly to Settings. Enter the same flow from Dictate after setup and check that Close returns there.
4. In **Settings → App language**, switch among English, Turkish, Spanish, German, French and Portuguese. English is the default. Check that **Settings → Spoken language** stays unchanged. Search for a language, select it, then return to **Auto** for mixed-language tests.

On a Galaxy S22 Ultra or another phone with a tall navigation bar, try both gestures and three-button navigation. Increase the font size. Scroll to the bottom of **Smart editing** and check that **Done** is fully visible and tappable. Repeat with **Verify and save** on a new key form while the keyboard is open. The header should remain reachable as the body scrolls.

## Local notifications

1. Deny notifications on a fresh install. Check setup and recording still work and no prompt repeats on restart. Verify that a previous refusal or a disabled notification stays disabled after upgrade.
2. Allow notifications on a new profile. Without an API key, expect one setup reminder after about 24 hours. Confirm saving a key cancels it. In **Settings → Notifications**, verify that weekly summaries are enabled and the Compose tip is off. Switch each independently.
3. With History off, complete a dictation before Sunday 19:00 local time. Check for one summary after the cutoff, with counts only. Tapping it opens stats. A week without dictation should produce nothing. Pause or reset counts before the next cutoff and confirm the pending summary disappears.
4. On a profile without Compose activity, enable the tip and finish ten dictations. Confirm one tip about a day later. On another run complete a Compose request during that day and verify cancellation. A notification tap never starts the microphone.

## Update source

1. Install from a Play test track. Confirm Google Play is listed in **Settings → Updates**. Use a second eligible version on the same track to test opening the listing.
2. Install an APK through a file manager. Check for GitHub as the source. A locally signed build should warn about compatibility when a newer public release is available.
3. In both cases, select **Check now** and verify the signed catalog independently. Test offline and confirm cached results survive. Changing the installer should clear the app check without removing the catalog.

## Local dictionary and snippets

1. Open **Settings → Dictionary → Add word**. Enter `Groq` as the correct spelling and `Grok` as the frequent misspelling. Save it. In **Test locally**, type `Grok and Grokking`. Expect `Groq and Grokking`.
2. In **Settings → Snippets → Add snippet**, set the spoken phrase to `my sample signature`. Put `Alex Example` and `Test team` on separate lines. Try leaving before saving, keep the changes when prompted, then save. Enter the phrase in **Test locally** and check the line break.
3. In **Snippets → Import or export → Export JSON**, choose a private location. This file is **plain text**. Check that it contains only dictionary entries and snippets, without keys, notes, history or stats.
4. Delete only the sample snippet. Use **Import entries** to open the file. With just the two sample entries, expect one new entry and one duplicate skipped. Confirm, retest the snippet and remove the test file from storage.
5. With a Turkish keyboard, save two snippets with different outputs. Use `sign here` for the first trigger. For the second, replace the lowercase `i` with its dotless counterpart. Check that search and **Test locally** distinguish them. With both triggers saved and the spoken language set to automatic, `SIGN HERE` should remain unchanged. Select Turkish as the spoken language and verify that the same text expands to the second snippet. Repeat after exporting and importing both entries on a clean test profile.

## Connect and record

1. On a fresh installation, tap **Dictate → Connect Groq**. Check the Whisper Turbo, GPT-OSS 20B and 120B defaults. Tap **Advanced** to see all speech providers. Go back to the Groq form. Check that an empty key shows an inline message.
2. Enter your own Groq API key and tap **Verify and save**. To test another service, tap **Use another provider** on the home screen. Verification should send no audio. For [Cloudflare Direct](../../docs/cloudflare.md#cloudflare-direct), enter the account ID and API token. For a personal Worker, use its HTTPS address and `SESLE_TOKEN`.
3. Tap **Microphone**. Try denying access once. Then grant access while using the app. If Android no longer prompts, use **Settings → Microphone → Open app info → Permissions → Microphone**. Dictate should work with the bubble disabled.
4. With **Auto** and **Smart editing** enabled, tap the mic. Wait for **Listening**, say “I won’t send fifteen pounds on Tuesday” and tap the square. Check the amount, day and negation. If the text changed, switch between **Original** and **Edited**. Verify that **Copy** copies the version on screen.
5. Open **Settings → Models & cost → Speech recognition** and select another model. Repeat the same sentence several times on the same network with the same editing setting. The time beside the model measures the wait from stop to result. Record errors and timeouts alongside successful attempts.

### Models and cost

1. In **Settings → Models & cost**, expand the estimate. Check the 30-day workload and [dated rates](../../docs/models.md#how-the-monthly-estimate-works). With Groq Whisper Turbo, 20B for Smart editing and Compose, and 120B for Revise, expect about $0.96 with Smart editing on and $0.78 with it off. Set Revise to 20B and confirm $0.90 with Smart editing on. Changing local history or word totals should have no effect.
2. Open **Compose → Groq → GPT-OSS 120B**. Review the prospective estimate. Cancel before applying and verify the original selection and estimate remain. Repeat and apply. Change speech providers. Compose should keep 120B while any unassigned roles follow the new speech default.
3. Try **Compose → Claude → Claude Haiku 5.5** with a direct Anthropic key or select Claude through OpenRouter. Choose a different provider for Revise. Check the recipient disclosure, then [test a bilingual revision](#compose-and-revise). Only the chosen speech service should receive audio. Check requests by model and provider in your own dashboard.
4. In **API keys**, inspect the roles using each key. On a disposable profile, remove a writing-only connection. Affected steps should prompt for reconnection without sending text to a replacement service. Reconnect or choose **Use automatic selection** for one role.
5. Try cancelling **Reset writing models**, then confirm it. Check all three writing roles return to Auto with the speech model and saved keys unchanged.
6. Preview an unpriced custom OpenRouter model. Expect a partial estimate or unavailable price. Check the estimate and action buttons on a compact screen with large text in each interface language.

### Editing checks

Repeat these with Smart editing on and off. Model wording can vary. Review the meaning as well as the punctuation.

| Say | Check |
|---|---|
| “Um, meet me tomorrow morning, sorry, tomorrow afternoon.” | The correction is clear and the final time is afternoon. |
| “It might be Tuesday or Wednesday. I’m still not sure.” | Both days and the uncertainty survive. |
| “First buy milk, second buy bread.” | The list keeps the order without adding an item. |
| “My sample signature.” | The saved snippet expands locally with both lines. |

For mixed-language dictation, switch between English and Turkish in one recording with **Auto** selected. Check for accidental translation or missing words. The provider receives what you say. Sesle applies your saved dictionary and snippets locally.

## Dictate in a Sesle note

Use your existing online provider and microphone permission. Leave the Accessibility service off. On a test profile, enable History and note the latest entry and **Dictation stats** totals before starting.

1. Open **Library → Notes → New note**. Type `First. Last.` and put the cursor between the sentences. Tap **Dictate note**, say “Middle”, then tap **Stop and insert**. Check that both original sentences survive in order with the new word between them.
2. Select the inserted text, including any punctuation it added. Dictate “Center” and stop. Only the selection should change. Move the cursor to the end and append two more short recordings. Check that each appears once.
3. Select some text, start another recording and tap **Cancel**. The draft should be unchanged. Tap **Save** and reopen the note. Dictate an edit, discard it and check that the saved version survives.
4. Open a Dictate or History result, choose **Save as note**, and add a sentence by voice. Check that the original result stays intact. Repeat with **Smart editing** off. Only the new recording should be processed.
5. Check that the editor added no new **History** rows. Completed recordings should increase totals when counting is on. Try **Pause counting** and repeat once. Restore the previous setting.

After enabling the bubble below, return to Sesle. Check the note editor, search boxes and key form with the keyboard open. The floating bubble should stay hidden throughout Sesle. Confirm that the editor’s own microphone and **Save** are reachable at large font sizes.

## Dictate in another app

1. Open **Settings → Dictation bubble → Enable bubble**. Read the disclosure and try **Not now**. Confirm that Dictate still works. To test insertion, reopen the disclosure, select **Agree and open settings**, then enable **Sesle dictation bubble** under Android Accessibility. Look under **Installed apps** on some devices. Review [Android’s restricted settings guidance](https://support.google.com/android/answer/12623953?hl=en) if blocked. Grant access only to an installation you trust.
2. Open **Settings → Dictation bubble → Bubble appearance**. Preview all four sizes, adjust opacity and enable **Shrink when idle**. Try the dot and instant search-field options. **Save** should return to Dictation bubble.
3. Open an empty draft in another notes app. Tap a text field and drag the idle bubble to either edge. After three seconds, tap the smaller bubble, wait for the timer, speak and tap the square. Leave the cursor in place. Expect one insertion. Sesle should never send a message.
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

## Compose and revise

Use fictional details. Record your latest History entry and stats first. With Smart editing off, Compose still sends the transcript to its selected writer. Revise can use a separate service.

1. On **Dictate**, select **Compose** above the mic. Tap the mic and say “Tell Alex I might be ten minutes late on Friday. Make it friendly. Also in Spanish.” Stop and check for English and Spanish drafts. Both should preserve the delay, day and uncertainty. The writing directions should be absent.
2. Select Spanish and use **Copy**. Paste into a test field and confirm that only Spanish appears. Try **Copy both** and check for one blank line between versions. **Save as note** should open the selected language. Close the note without saving.
3. Tap **Revise** and say “Change Friday to Monday and make it shorter.” Check both languages. Try **Undo last revision** offline and confirm the earlier pair returns. Reconnect, start a revision and cancel. The previous text should remain available. **New draft** should start without earlier instructions or versions.
4. In a note, select one word between two sentences. Tap **✦ → Start composing**, describe a replacement and stop. Check that closing the preview changes nothing. Repeat and tap **Insert**. Only the selected range should change. Save and reopen the note.
5. Open a blank field in another app. Tap the bubble, tap **✦** once while recording, speak and stop. The field should remain empty until you choose **Insert**. Check that only the selected language appears once and that nothing is sent. Repeat, move the cursor in a populated field and confirm insertion becomes unavailable. Switching fields must clear the preview.
6. Check that Compose and Revise added no History rows or stats. Ask for the literal phrase “my sample signature” and check that the local snippet did not expand. Change the model under **Settings → Models & cost** and verify you cannot revise the previous draft through the new connection.
7. Switch back to **Dictate** and restore Smart editing. Repeat the normal bubble tap and hold tests. Ordinary dictation should still work without selecting a mode on the idle bubble.

## Library and retention

1. Open **Library → Notes → New note**. Write a short note, choose **Pin to top**, save and find it by searching. On Dictate, use **Save as note** on a result. Check that both notes appear.
2. In **Library → History**, look for results from both Dictate and the bubble. New installations enable history. Updates preserve saved preferences, so use **Enable history** if needed. Copy from a row, then open an entry to review it. History keeps up to 30 results. Entries at least seven days old expire on the next journal access or dictation. Results over 8,192 characters are skipped.
3. **Only on a disposable test profile**, select **Manage history → Turn off and clear**. Check that saved notes remain. Dictate again, reopen Sesle and confirm history stays off.
4. Open **Library → History → Dictation stats**. Counting starts enabled and works independently of history. Check that recording time and word totals increase after a new dictation. Choose **Pause counting** and repeat. Totals should stay fixed. Words per minute is an estimate.

## Encrypted file sync

1. Update both devices to 0.7.1 or later. On the first device, create a sample note, term and snippet. Go to **Settings → File sync → Create encrypted file**. Choose a new writable document accessible to both devices. Use a unique password of at least 12 characters.
2. After upload, select **Open existing file** on the second device. Choose the same document. Check that a wrong password fails, then use the correct password. The note, term and snippet should appear. Credentials, history and counters should stay local.
3. Edit the note on the second device and tap **Sync now**. Wait for the file provider to finish uploading before syncing on the first device. Check the edit. Sync one device at a time.
4. Pin the note and add another entry. Sync both devices in turn. Delete the extra entry and sync again. Check that the deletion travels to the other device and the pin remains.
5. With a test provider that supports version history, preserve the latest file and present an earlier copy at the same location. On a linked device, expect sync to stop without changing local data or overwriting the older file. Restore the latest version and retry. See [recovery steps](features.md#sync-between-two-android-devices) if the file cannot be verified.
6. Choose **Disconnect file** and check that the local notes and document remain.

**Upgrade test.** Start with an existing version 1 link and update all devices before syncing. With the previously shared entries unchanged in the document, check that sync upgrades the file and a new device can merge with it. Repeat on a separate test link missing a previously shared entry. Expect sync to stop without applying the unexplained deletion. Older clients cannot read version 2.

## Cancellation, limits and cleanup

- Cancel a file-mode recording before tapping stop. No audio should upload and no text should appear. **Live streams during recording** and cancellation cannot recall audio already sent.
- Test network loss and a rejected key. Check that errors are understandable and a retry works after recovery. Close the key form during verification and check that a late response does not save a new credential or change screens.
- If your quota allows, record past one minute and then try a full five-minute session. Check the warning at four minutes and automatic processing at five. Update an older [Worker deployment](../../docs/cloudflare.md) before testing.
- Remove disposable connections in **Settings → API keys → provider → Remove connection → Remove from device**. Revoke test credentials separately at the provider. Remove exported and synced test files separately from their storage locations.

For a bug report, include the app and Android versions, phone, keyboard, navigation mode, model and exact steps with fictional data. Keep credentials and private messages out of reports. Use [private reporting](../../SECURITY.md) for security or privacy concerns.

## Provider upgrade tests for 0.10.0

- Upgrade a 0.9.0 Worker installation. Add Cloudflare Direct, verify Whisper with Auto and a manual language, and compare 20B editing with a 120B revision. Check that an invalid account ID and an ID change with no new token are rejected. Remove Direct and confirm the saved Worker still works.
- Upgrade a 0.8.0 test installation with an existing connection. Check that its speech model, saved keys and OpenRouter preferences survive. Confirm that fixed roles are preserved and only automatic 20B revisions on supported services move to 120B.
- On the OpenRouter connection form, enter a dummy key. Open **Speech model**, **Speech provider preference** and **Writing defaults** in turn. Only one list should be open. Tap the heading or press Back to collapse it and check that the key is still present. Clear the dummy key before verification.
- With OpenRouter connected, open **API keys → OpenRouter**. Only credentials should be editable. Open **Models & cost → Speech recognition → OpenRouter** to edit the three selectors using the saved key. Compare with the **Models & cost** card on Dictate.
- Test both Whisper models on OpenRouter with **Auto**, **Prefer lower cost** and **Prefer speed**. Verify a malformed custom model ID stays on the form. Changing the writing model or routing preference should invalidate revision of an existing draft.
- With the original Worker v2, check 20B still works and 120B requires an update. [Upgrade the same Worker](../../docs/cloudflare.md#update-an-existing-worker), keep the URL and token, then verify again. Test a 20B edit and a 120B draft. Confirm the cost details show one shared daily Workers AI allowance. A v1 Worker should fail verification.
- Edit the Worker address with the token field empty. The saved token must never go to the new origin. Check that Scribe Live requires its own ElevenLabs secret on the Worker. Test network and quota errors with disposable data.

## Device transfer on two devices

- Start with disposable data. Open Device transfer and verify that all switches are off. Select only Dictionary and Snippets. Check the QR, manual entry including leading zeros, cancellation and a wrong code. Deny camera access and verify manual entry.
- Share through the system sheet. Open with Sesle when the sender preserves the MIME type or use Import a shared copy. Check the review counts. Import twice and verify that no notes or duplicate phrases appear. Verify the sync link stays unchanged.
- Select settings and disposable provider keys. Check the 20-character code, provider names, separate switches for new and existing keys and unchanged credentials for services absent from the copy. Try another model before using the imported Worker and verify it requires a local connection check.
- Test **Copy code** with a four-digit code starting with zero and with a 20-character code. Check that the clipboard preview hides the code. On import, use **Paste code** to fill the masked field, then choose **Review copy**. Invalid clipboard text must leave typed input alone. Test with the last code as well.
- Reopen the latest code after closing the screen and restarting. Check replacement, forgetting and expiry after 15 minutes. A previously saved copy and its code can still be used. Remove copies and revoke the disposable keys.

## Update notifications

- On a GitHub build signed with the release key, allow notifications. With a newer stable release available, use **Settings → Updates → Check now** twice. Verify one notification and no automatic download. Tap the notification and leave the app. After the APK finishes downloading, expect a completion message and one Sesle notification with the filename. Tap it to open Downloads, select the APK, confirm the update and check that local data survives. Repeat using **Download APK**. Cancel a download and check that no success alert appears.
- Disable **Settings → Notifications → App updates** and check that the pending update notification is removed. Manual updates should remain available. Repeat with system permission denied.
- Confirm that Preview and differently signed APKs offer release notes only. A Play-installed build eligible for an update must open the Play listing without queuing any APK.
