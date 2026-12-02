# GitHub Copilot task prompt — Shahzad premium Render backend

Copy the prompt below into GitHub Copilot Chat while the `myrules3377/Shahzad-labs` repository is open.

---

You are the senior backend engineer working in the existing repository `myrules3377/Shahzad-labs`, branch `feature/premium-dual-interface`.

## Hosting rule — mandatory

- Use **Render** as the only target hosting platform for this task.
- Do not use Replit, do not add Replit configuration, and do not create a second hosting implementation.
- Do not hardcode service credentials, admin master codes, OAuth client secrets, JWT secrets, database URLs, setup tokens or encryption keys in source code, Gradle files, Android resources or commits.
- Do not create paid Render resources or approve a paid plan without the repository owner reviewing and approving the price first.
- The Android app must continue to accept the server's HTTPS base URL from the user. Do not hardcode a deployment URL in the APK.

## Start by reading

1. `README.md`
2. `docs/RENDER_DEPLOY_AND_GOOGLE_DRIVE.md`
3. `docs/SECURITY_AND_BACKEND_CONTRACT.md`
4. `render.yaml`
5. `backend/package.json`
6. `backend/server.mjs`
7. `app/src/main/java/com/shahzad/intelligentai/HubApi.kt`
8. `app/src/main/java/com/shahzad/intelligentai/MessageCrypto.kt`
9. `app/src/main/java/com/shahzad/intelligentai/EncryptedHubScreen.kt`
10. `app/src/main/java/com/shahzad/intelligentai/RestrictedFeatureNotice.kt`

Do not replace the existing implementation with an unrelated template. Review it first, keep working Android API contracts compatible, and make small, testable commits.

## Required backend work

1. Validate and complete the Node.js 20+ API in `backend/` for deployment through the root `render.yaml` Blueprint. The Blueprint must define the backend Web Service and Render Postgres, use the `backend/` root directory, set `/health` as its health check, and use environment variables for every secret.
2. Ensure the server binds to `0.0.0.0` and Render's `PORT`.
3. Preserve the first-run admin setup flow: no predefined master code; accept the one-time environment setup token; store only a bcrypt hash of the administrator's newly chosen master code; verify future unlocks server-side; rate-limit setup and unlock attempts.
4. Preserve role-based server authorization. UI hiding alone is never authorization.
5. Preserve user accounts, authenticated REST routes and authenticated WebSocket `/v1/realtime` events.
6. Preserve status privacy modes `ALL`, `PRIVATE`, and `SELECTED`, with server-side recipient enforcement.
7. Preserve client-encrypted AES-256-GCM content and RSA-OAEP-SHA256 per-recipient key wrapping. The server must not log or store plaintext message bodies, status bodies, attachment contents or comment text.
8. Keep Google Drive OAuth limited to `drive.file`. Store refresh tokens encrypted at rest with the server environment key. Derive the OAuth callback from Render's `RENDER_EXTERNAL_URL` when no explicit `GOOGLE_REDIRECT_URI` is configured; document the exact callback that the owner must register in Google Cloud.
9. Store message/status envelopes and attachment blobs in the connected Google Drive; store only routing, membership and necessary metadata in Postgres. Keep the Android 25 MB upload constraint in sync with server-side request limits.
10. Preserve audit/feedback routes and privacy filtering. Do not log secrets or unrestricted user queries.
11. Keep the public research crawler safe: private IP/localhost blocking, redirect re-validation, robots.txt compliance, payload limits, timeout limits, and private-data screening. Never fabricate a search result or citation.
12. Provide meaningful error messages and avoid leaking stack traces or secrets to clients.

## Tests that must be added or run

- Node syntax check: `npm run check`.
- Backend unit/integration tests for admin setup once-only behavior, wrong master code, user authorization, chat membership, edit/delete ownership, status privacy, encrypted comment validation, upload membership, and health endpoint.
- Verify Google OAuth callback construction when `RENDER_EXTERNAL_URL` is present.
- Verify the Render Blueprint YAML parses and all generated environment variables match backend requirements.
- Android build/tests: `gradle --no-daemon :app:assembleDebug :app:testDebugUnitTest`.
- Inspect the resulting APK for embedded secrets and confirm the build artifact packaging produces `APK.zip` and `Android.zip`.

## Release rules

- Commit all changes to `feature/premium-dual-interface`, not directly to `main`.
- Update docs when behavior changes.
- Keep PR #2 in Draft until Android CI and Backend CI both pass on the latest commit, the Render service and Drive connection have been verified by the owner, and real-device testing is complete.
- Do not say the backend is live until the owner completes the Render Blueprint deployment and the live `/health` endpoint returns `ok: true`.
- Do not call the messenger independently audited production E2EE; formal key rotation/revocation and independent security review are still outstanding.
- Do not claim Free Render hosting is always-on or permanent. Free Postgres expires after 30 days, and Free web services can spin down. Recommend paid persistent resources only after the owner explicitly reviews the cost.

Return a concise report listing changed files, tests run, test results, remaining blockers and exact Render owner actions. Never claim tests passed unless you actually ran them.
