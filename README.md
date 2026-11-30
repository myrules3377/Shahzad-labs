# SHAHZAD INTELLIGENT AI

Private Android client app. This repository is the standalone Phase 1 foundation for SHAHZAD INTELLIGENT AI.

## Phase 1
- Kotlin + Jetpack Compose Android app shell
- Dark/light theme, Home, Tools and Settings navigation
- Six API Vault sections with locally encrypted key storage using Android Keystore (AES-GCM)
- PIN-based app lock (PBKDF2-HMAC-SHA256)
- Gemini text chat integration (Gemini API key supplied by the user)
- Inline video preview for direct media URLs, playback controls, fullscreen dialog and separate DownloadManager action
- Five tool categories with ten planned slots each
- GitHub Actions debug APK workflow

## Build
Requires JDK 17 and Gradle 8.11.1:
```bash
gradle --no-daemon :app:assembleDebug
```
APK output: `app/build/outputs/apk/debug/app-debug.apk`

GitHub Actions runs on pushes to `main` and manual dispatch. Download the APK from the workflow run's Artifacts section.

## API setup
Open Settings > API Vault. Add your own provider key and model. The Phase 1 live chat currently supports Gemini text generation. Image, voice, video-provider and translation integrations are reserved for later phases; their keys/configuration can be stored now but those provider actions are not yet wired.

For GitHub access, use a fine-grained personal access token limited to this repository and only the permissions needed for future actions. Never commit tokens or API keys to this repository.

## Security notes
Keys are encrypted at rest using an AES-GCM key managed by Android Keystore. The PIN verifier is stored as a salted PBKDF2-HMAC-SHA256 hash. Device compromise, debugging, screen capture, malicious keyboards, or runtime instrumentation can still expose secrets while the app is using them. Client-side apps cannot guarantee API-key secrecy. Use provider-side quotas/restrictions and rotate exposed keys.

The GitHub Actions workflow currently produces an unsigned debug APK for testing, not a signed Play Store release.
