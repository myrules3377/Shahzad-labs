# Shahzad premium

**Shahzad premium** is an Android AI client with a separately deployable Node.js backend. The backend source lives in this repository so it can be reviewed, built and hosted on infrastructure you control.

## Current architecture

- **Android:** Kotlin, Jetpack Compose, encrypted local vault, account gateway, personalized dashboard, first-login VIP walkthrough and marine theme.
- **AI:** The current text-generation adapter uses the Gemini API key supplied by the user. Provider access, quota and model availability are not guaranteed.
- **Research:** Each chat question first searches the on-device PDF/TXT/Markdown library and also attempts public-web research, even when local matches exist. The app and backend use DuckDuckGo's public HTML results (not a dedicated search API), validate public HTTPS destinations, check each candidate site's robots.txt, fetch a small number of relevant pages and pass source extracts/URLs to the AI answer pipeline. It does not crawl the entire internet or guarantee every legal website is indexed.
- **Backend:** Node.js 20, Express, PostgreSQL and authenticated WebSockets. It provides account/session endpoints, admin setup/unlock, encrypted chat/status metadata, central audit/feedback, public research and Google Drive OAuth.
- **Storage:** Message and attachment ciphertext is stored in the connected Google Drive app folder. PostgreSQL stores metadata and access-control records. The Android app keeps encrypted local backups of synced messages; attachment backups are retained locally when sent or explicitly downloaded.
- **Encryption:** Chat payloads use AES-256-GCM with recipient-specific RSA-OAEP-SHA256 wrapped keys. Contacts must compare SHA-256 key fingerprints through a separate trusted channel. This implementation has not received an independent cryptographic security audit; do not treat it as a certified secure messenger.
- **Hosting:** backend/ is a normal Node.js service and can be self-hosted. render.yaml is an optional Render deployment blueprint. **Replit is not used.** No server is automatically deployed by pushing code to GitHub.
- **Google Drive:** The backend uses Google OAuth with the drive.file scope and creates/uses an app-owned folder. It does not receive unrestricted access to the user's entire Drive.

## Admin setup and hosting

1. Deploy backend/ to your chosen HTTPS-capable host, or use the optional Render Blueprint.
2. Configure the required environment values from backend/.env.example in the host's secret/environment settings. Never commit real secrets.
3. Configure a Google OAuth Web Client and the exact callback URL ending in /v1/drive/oauth/callback.
4. Open the app as administrator, enter the one-time ADMIN_SETUP_TOKEN, and create the first master code. The backend stores a bcrypt hash; the master code is not embedded in the APK.
5. Save the backend's HTTPS URL in Admin Panel, connect Google Drive and verify both connection indicators. The setup guide hides only after both checks succeed.

See:
- Backend deployment and Google Drive setup: docs/RENDER_DEPLOY_AND_GOOGLE_DRIVE.md
- GitHub Copilot server implementation prompt: docs/COPILOT_RENDER_SERVER_PROMPT.md
- Security boundary and API contract: docs/SECURITY_AND_BACKEND_CONTRACT.md

## User and admin access

- User registration uses a 7-digit ID, display name, password and optional profile photo.
- Passwords are stored as salted hashes. Local session data and the app's local records use the encrypted Android vault.
- First login opens an English VIP feature walkthrough before the dashboard.
- Standard users cannot open API Vault, Internet & Research, Tools Hub or bulk upload. Restricted actions show a notice instead of crashing.
- Admin-only screens configure the backend and inspect activity/feedback. Server-side routes also enforce the ADMIN role; hiding buttons in the Android UI is not treated as authorization.

## Chat and privacy

- The Encrypted Hub supports text and encrypted file attachments, edit/delete, reactions/comments, statuses with All Viewers, Only You and Selected Contacts, message copy and a jump-to-latest control.
- The current attachment picker enforces a 25 MB per-file limit. Audio and video can be shared as files within that limit; live audio/video calling is not implemented.
- A device that has not restored its password-encrypted private-key backup cannot decrypt old messages sent to its previous device.
- Central audit and feedback are sent when the user has a valid online session. Failed/offline delivery remains local; a durable automatic retry queue is not yet implemented.
- Never put passwords, API keys, OAuth secrets or private keys in public messages or research queries.

## Build and verification

GitHub Actions runs:
- Android Gradle compilation and unit tests, then packages APK.zip and Android.zip.
- Backend JavaScript syntax checks and security regression tests.

The Android artifact is an **unsigned debug APK for testing**, not a signed production release. A green CI result does not prove that the backend is deployed, Google Drive OAuth is connected, all devices behave correctly or the encryption design has been independently audited.

The PR should remain a draft until current Android and backend CI pass and the owner has completed real-device, backend authorization and Google Drive integration tests.
