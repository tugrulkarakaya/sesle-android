# Designing Compose for a small Android keyboard

Users can speak a finished message or describe a message they want to write. The difference matters most in another app, where inserting “tell my team…” into a chat could expose instructions. Compose therefore always ends in review.

## Where each control belongs

| Surface | Start | Review | Finish |
|---|---|---|---|
| Dictate tab | Choose Dictate or Compose above the same microphone. | Reuse the latest result area. Keep spoken language separate from the requested output languages. | Copy, save as a note, or close. The large mic starts a fresh draft. |
| Another app | Tap the bubble, then tap the sparkle in the recording strip. TalkBack offers Start composing. | Stay above the keyboard without taking focus. Keep the original field as the only possible insertion target. | Insert the selected version once, or copy. Closing restores the usual microphone. |
| Note editor | Tap the mic to dictate or the sparkle to start a writing request. | Preview over the draft. Neither speech path requires Accessibility. | Insert into the original selection. Save the note separately. |

The idle bubble keeps its existing footprint. A second permanent button would cover more of the text field. A long press already records until release, and dragging already moves the bubble. A control that disappears when the mic shrinks would be hard to discover in search fields. Instead the sparkle stays available during tap recording. Once selected, Compose remains active for that recording. Cancel and restart to return to direct dictation.

## Reviewing two languages

When a second language is requested, two [labeled tabs](https://developer.android.com/develop/ui/compose/components/tabs) select which text is visible. Copy, Insert and Save work on that text. Copy leaves both versions available. Android has [one primary clip](https://developer.android.com/develop/ui/views/touch-and-input/copy-paste), so users who need both texts together can choose **Copy both**. It writes one plain-text block separated by a blank line. Neither selecting a language nor inserting changes the clipboard.

**Revise** starts a new recording with the current draft versions as context. It can update the pair or target one language by voice. Cancel or failure keeps the last good draft. One local Undo restores the previous versions and their selection. The model can make mistakes, especially with competing corrections, so review names, numbers and dates before inserting.

## Review checks

- Android recommends [touch targets of at least 48 dp](https://developer.android.com/guide/topics/ui/accessibility/apps). Recording preserves the mic position on both edges. If translated action labels wrap, Revise moves to a second row.
- A changed cursor disables insertion. A new input connection, app change or screen lock clears the bubble draft. The panel scrolls within the measured space above the keyboard and stays open while the user reviews it.
- The Android tests use simulated fields, recordings and provider results. They check layouts, cancellation, stale callbacks, selection and revision recovery. They do not measure recognition or writing quality. Use the [device checks](testing.md) to assess real provider output and keyboard behavior.

See [data handling](../PRIVACY.md#compose-and-revise) and [the implementation](architecture.md#compose-and-spoken-revisions).
