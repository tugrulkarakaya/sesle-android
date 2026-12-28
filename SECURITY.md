# Security and privacy reports

Report unexpected microphone access, insertion into the wrong field, a bubble appearing over a password field, unexpected keyboard access or a leaked credential privately. Keep sensitive details out of public issues.

## Report privately

If the repository offers **Security → Report a vulnerability**, use that channel. See [GitHub’s private reporting guide](https://docs.github.com/en/code-security/security-advisories/guidance-on-reporting-and-writing-information-about-vulnerabilities/privately-reporting-a-security-vulnerability). If the option is missing, ask the maintainer to enable private reports. Keep any public request limited to asking for a private contact channel.

Include the Sesle build, platform and OS version, the selected model and the impact. Describe the steps you observed in your own test environment using synthetic data. Leave out real API keys, Worker access tokens, recordings, private transcripts, detailed device logs and signing files.

## If a credential leaks

1. Revoke the key with its provider. For a leaked Worker token, rotate `SESLE_TOKEN` in Cloudflare. Removing the local copy leaves the remote credential valid.
2. Check usage and charges. Save replacement credentials only on your device and, when needed, in the Worker’s secret settings.
3. Remove accidentally published information and notify the affected maintainer privately. Git history and older releases may still contain copies.

## For distributors

Enable private vulnerability reporting and available secret protection features. Keep signing keys separate from the repository and public CI jobs. Verify the APK with `apksigner verify --print-certs` from the Android SDK and compare the certificate fingerprint with a previously verified copy. For iOS, review App Group and Keychain access groups for each target. Keep local Xcode configuration, provisioning profiles and export credentials out of version control. Use release signing for public distribution.
