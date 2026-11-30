# Shehzad Premium

Private Android AI client — standalone Phase 1 foundation for **Shehzad Premium**.

## Phase 1 included
- Kotlin + Jetpack Compose home, chat, tools and settings screens.
- Dark/light theme toggle and active/inactive text-agent indicator.
- Six API Vault sections: Agent & Text, Picture & Image, Audio & Voice, Video & Translation, GitHub & Build, Security & Private Lock.
- User-supplied keys encrypted at rest with AES-GCM using a key held by Android Keystore.
- PIN verifier using salted PBKDF2-HMAC-SHA256; optional app lock.
- Direct Gemini text-generation requests from the Android app; no application backend or pairing server.
- Inline Media3 video preview with player controls, fullscreen view and a separate DownloadManager action.
- Five tool categories with ten planned slots each (50 planned slots; these are placeholders, not 50 active integrations).
- GitHub Actions workflow builds an unsigned debug APK on pushes to `main` and manual dispatch.

## Build
The workflow uses JDK 17 and Gradle 8.11.1:
```bash
gradle --no-daemon :app:assembleDebug
```
APK output: `app/build/outputs/apk/debug/app-debug.apk`. Download the artifact from the successful GitHub Actions run.

## API setup
Open Settings → Agent & Text API and save your own Gemini API key. The Phase 1 live chat supports Gemini text generation. Image, voice, video-provider, translation and GitHub automation integrations are not yet implemented; those vault sections currently store configuration only. A saved key means **saved locally**, not verified as valid or unlimited.

## Security and limitations
API keys are encrypted on the device with AES-GCM and Android Keystore. PIN verification uses a salted PBKDF2-HMAC-SHA256 hash. Client-side applications cannot guarantee API-key secrecy: keys may be exposed while in use on a compromised or instrumented device. Apply provider-side restrictions and quotas, never commit keys or tokens to Git, and rotate any key that may have been exposed.

GitHub token entry is local storage only in this phase; no remote GitHub action is wired into the app. The workflow produces an unsigned debug APK for testing, not a signed Play Store release.
