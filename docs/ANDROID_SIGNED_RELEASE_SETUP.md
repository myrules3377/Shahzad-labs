# Shahzad premium — signed Android release setup

The release workflow is intentionally manual and restricted to `feature/phase2-preview-gates`.

## Required GitHub Actions secrets

Configure these repository secrets before running **Signed Android Release (Preview Branch Only)**:

- `ANDROID_KEYSTORE_BASE64`: Base64 encoding of the release keystore file.
- `ANDROID_KEYSTORE_PASSWORD`: keystore password.
- `ANDROID_KEY_ALIAS`: release key alias.
- `ANDROID_KEY_PASSWORD`: private key password.

Never commit the keystore or passwords to Git. The workflow materializes the keystore under the ephemeral runner's temporary directory, builds APK and AAB, verifies both signatures, uploads artifacts for 14 days, and removes the temporary keystore even when the job fails.

Until all four secrets are configured and the manual workflow succeeds, no signed APK/AAB is considered verified.
