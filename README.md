# Shahzad premium

Private Android AI client — standalone Phase 1 foundation for **Shahzad premium**.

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


## Phase 2 — section-wise tools

- The visible product name is standardized as **Shahzad premium**.
- A five-section tool registry defines 50 tools; the loader displays only the selected section's 10 tools at a time.
- Study & Writing (tools 1–10) are executable through the user's saved Gemini text API key.
- VIP Code & Change History (tools 11–20) has names, descriptions, parameter contracts and explicit planned status in the UI. GitHub API operations, code editing, durable change archives, rollback, build checks and release automation are not yet implemented.
- Sections 3–5 reserve the remaining 30 tool slots for future media, productivity and developer workflows.
- Tool status is honest: a saved API key is not proof of provider validity; tools marked planned are not presented as live.
- No backend server or pairing code is introduced. API calls remain direct from the Android client. Avoid embedding keys in source code or commits.
