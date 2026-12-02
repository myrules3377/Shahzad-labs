# Shahzad premium — current security and backend contract

## Deployment state

The repository includes an Android client, a Render Blueprint (`render.yaml`) and a Render-compatible Node.js/PostgreSQL backend. The backend source is committed, but it is NOT live until the owner imports the repository into Render, deploys the Blueprint, configures Environment values/PostgreSQL and completes Google Drive OAuth. The default Blueprint selects Free test resources only: the free web process can sleep and free Postgres expires after 30 days. For production always-on chat, select a paid web plan and a durable paid Postgres plan before entering real user data. Until those steps pass, Android must continue to show the server or Drive as Not Set / Not connected. No Render URL, service secret, Google credential, admin code, or refresh token is committed here.

## Administrator setup

- The Android app does not contain a preset master code.
- On first Admin entry, the client calls GET /v1/admin/setup/status.
- When not configured, it asks the administrator for the one-time ADMIN_SETUP_TOKEN from Render Secrets and a new master code (10+ characters).
- POST /v1/admin/setup validates the one-time setup token and stores only a bcrypt hash of the newly chosen code in the backend PostgreSQL settings table.
- Later Admin logins call POST /v1/admin/unlock; the backend checks the submitted code against the hash and returns a signed JWT.
- ADMIN_SETUP_TOKEN, JWT_SECRET, DRIVE_TOKEN_ENCRYPTION_KEY, DATABASE_URL and Google OAuth secrets belong only in Render Secrets. Do not embed any of them in the APK, source, README, or chat.
- UI hiding is not the security boundary. Every privileged server route checks the JWT role. A modified APK must not be able to call Admin APIs as a normal user.

## User accounts and sessions

- Central account routes: POST /v1/auth/register and POST /v1/auth/login.
- IDs must be exactly 7 digits; 0000000 is reserved for the server-side Admin identity.
- Passwords are bcrypt-hashed server-side and PBKDF2-hashed for the device-local profile record. Tokens are stored in the Android encrypted vault.
- The app can still create device-local accounts without a shared backend URL. Such accounts cannot use multi-user chat or central analytics until linked to the same Render server.
- A session token currently expires after 7 days; refresh/revocation and account recovery are not implemented in this version.

## Encrypted Hub, Drive storage and privacy

- Realtime event channel: authenticated WebSocket /v1/realtime; REST endpoints remain the source of truth.
- Chats/messages: GET/POST /v1/chats, GET/POST /v1/chats/{chatId}/messages, PATCH/DELETE /v1/messages/{messageId}.
- Reactions: POST /v1/messages/{messageId}/reactions. Comments are encrypted by the client and the backend stores the encrypted envelope.
- Statuses: GET/POST /v1/statuses and DELETE /v1/statuses/{statusId}. The backend enforces ALL, PRIVATE, and SELECTED recipient visibility.
- Client encryption uses AES-256-GCM for message/media content and RSA-OAEP-SHA256 to wrap the random content key for each recipient. The backend stores message/status ciphertext envelopes in the administrator's connected Google Drive and keeps routing metadata in PostgreSQL.
- The account RSA private key backup is encrypted on-device with PBKDF2-HMAC-SHA256 (310,000 iterations) and AES-256-GCM using the account password. Only that ciphertext backup is stored server-side. A new device needs the correct account password to restore it. Losing both the password and every device/key backup means previous encrypted messages cannot be recovered.
- Contacts' public-key SHA-256 fingerprints are shown in the chat. The user must compare a contact's fingerprint with that contact over another trusted channel before selecting the verification control. Changed fingerprints require re-verification.
- All Viewers encrypts to every public key returned by the server's user directory; that mode trusts the server directory and does not independently verify thousands of individual fingerprints. For a higher-assurance audience, use Selected Contacts and verify each selected contact.
- The client saves outgoing and downloaded encrypted attachment envelopes in app-private local storage under filesDir/hub-backup. A user-initiated decrypted export is placed in the app-specific Downloads folder. Each attachment is currently limited to 25 MB in the Android client.
- Google Drive OAuth requests the drive.file scope. This is a least-privilege scope for files created by or explicitly shared with this app; it does not mean the app can silently read every existing file in the user's Drive.
- This initial cryptographic design has not received independent security review. Contact fingerprint confirmation, key backup and AES/RSA envelope encryption improve confidentiality, but formal key rotation/revocation, recovery policy review and external protocol audit are still outstanding. Do not describe this as an independently audited production messenger.

## Admin monitoring and feedback

- Tool activity is recorded locally with timestamp, user ID, tool identifier and a privacy-filtered query summary; when a shared session is online, POST /v1/admin/audit sends the event to PostgreSQL.
- The four AI-answer feedback actions are Thumbs Up, Thumbs Down, Comment and Reflect / App Status. Local feedback is saved first; when online, it is sent to POST /v1/feedback. Reflect / App Status additionally publishes a private encrypted status.
- GET /v1/admin/monitoring is Admin-only and returns central activity segments and feedback, plus user count. The Admin screen also shows device-local records.
- If the device is offline, the local copy remains available. Automatic background delivery of failed central requests is not implemented; retry requires the user to submit again or refresh while online.

## Local library and public research

- The Android app indexes text-based PDFs, TXT and Markdown notes selected via the Android document picker. Scanned PDFs without text extraction and Word DOCX documents are not currently indexed by this importer.
- Every normal non-sensitive question starts a local ranked-chunk lookup and an online research attempt; retrieved local and online passages are provided together to the AI prompt where the selected answer path uses the language model. Local evidence remains usable if the online source is unavailable.
- The backend public research uses DuckDuckGo HTML result pages and only fetches public pages that pass its robots.txt check, DNS/IP safety filters, size/time limits and content-type checks. This is not a guarantee to search every website or every lawful page. Search results may be unavailable or incomplete. Sources should be cited only when actually retrieved; unsupported answers must not be fabricated.
- Sensitive-looking credentials, email addresses and common personal identifiers are screened before public search. This screening is heuristic and is not a guarantee that every form of private data is detected.

## Build and release

- Android CI builds/tests the debug APK and packages both APK.zip and Android.zip after successful tests.
- Backend CI installs Node dependencies and performs a JavaScript syntax check.
- A green CI run confirms those automated checks only; it does not prove Render deployment, Google Drive authorization, device behavior, full cryptographic review, or the ability to crawl every public website.
- Do not release or merge as production-ready until the latest Android and backend CI jobs are green, Render and Drive show live connection status, and real-device/account/security tests are completed.
