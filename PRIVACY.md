# Sesle privacy

Choose the policy for the app you use. Each describes storage, permissions, data sent to services, retention and deletion.

- [Android privacy policy](android/PRIVACY.md) covers the floating microphone, Accessibility, history, optional file sync, content reports and diagnostics.
- [iPhone and iPad privacy policy](ios/PRIVACY.md) covers the app, microphone, keyboard, Shortcuts, meetings, temporary recordings and diagnostics.

Online transcription sends audio to the speech service you select. Writing tasks send text to the selected writing service. A revision can include the current draft and your new instructions. An intermediary such as OpenRouter may forward data to another provider.

Credentials stay in device storage unless you explicitly include them in a code-protected device transfer. Anyone who obtains both the file and the code can reuse them. An optional encrypted sync file goes to the storage location you choose. Exports, clipboard contents and shared text can leave the app. Before recording other people, get their permission.

For [daily updates](catalog/README.md), the apps request a signed model catalog from GitHub and check the applicable release channel. These checks are independent of diagnostics.

Source builds omit reporting destinations unless configured. Check the platform policy and build settings for details. For a suspected exposure, use the [private reporting instructions](SECURITY.md).
