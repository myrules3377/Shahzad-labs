# Shahzad premium backend — Replit setup

This repository contains a Replit-compatible Node.js service in `backend/`. It is not live until you import/deploy it in your Replit account, create its database, and add the required secrets. The Android app must show "Not connected" until the health and Google Drive checks succeed.

## 1. Create the Replit app

1. In Replit, create a new Node.js app.
2. Import this repository, or upload/copy the `backend/` folder and the root `.replit` file into the Replit app.
3. Ensure the runtime is Node.js 20 or newer.
4. In Replit's Database tool, create/use a PostgreSQL database. Replit exposes the connection string through the `DATABASE_URL` environment variable for that app.
5. Open Shell and run:
   ```sh
   cd backend
   npm install
   npm start
   ```
6. Replit's run configuration in the root `.replit` is `cd backend && npm start`; the service listens on `0.0.0.0:$PORT`.

Use a persistent web-server deployment type suitable for long-lived WebSocket connections. In Replit's publishing settings, configure the run command as `cd backend && npm start`, expose the app's HTTP port, and add deployment secrets as well as development secrets. Replit separates deployment-time secrets/settings from workspace development settings, so verify both environments.

## 2. Add Replit Secrets

Add these names in Replit Secrets. Generate new random secret values; never commit real values to GitHub or send them in chat.

| Secret name | How to create / purpose |
|---|---|
| `JWT_SECRET` | Random secret at least 32 characters (recommended 64+ random bytes encoded as hex). Signs API sessions. |
| `ADMIN_SETUP_TOKEN` | One-time bootstrap secret at least 24 characters. It protects the first admin master-code setup. It is NOT the master code. |
| `DRIVE_TOKEN_ENCRYPTION_KEY` | Exactly 32 random bytes encoded as 64 hex characters. Encrypts Google's refresh token at rest. |
| `GOOGLE_CLIENT_ID` | Google Cloud OAuth 2.0 Web application client ID. |
| `GOOGLE_CLIENT_SECRET` | Matching Google OAuth client secret. |
| `GOOGLE_REDIRECT_URI` | Exact HTTPS callback URL: `https://YOUR-REPLIT-HOST/v1/drive/oauth/callback`. |
| `APP_ORIGIN` | Optional comma-separated allowed browser origins. Native Android API requests do not depend on CORS. |
| `DATABASE_URL` | Automatically supplied by the Replit PostgreSQL database integration. |

Do not paste the database URL, OAuth secret, JWT secret, encryption key, setup token or master code into a source file, GitHub commit, issue, or public chat.

## 3. Create the Google Drive OAuth client

1. In Google Cloud Console, create/select a project.
2. Enable the Google Drive API.
3. Configure the OAuth consent screen and add your own Google account as a test user while the app is in testing.
4. Create an OAuth Client ID of type **Web application**.
5. Add the exact Replit callback URL from `GOOGLE_REDIRECT_URI` to Authorized redirect URIs.
6. Copy the client ID and client secret into Replit Secrets.
7. Deploy/restart the Replit service after setting the secrets.

The backend requests only `https://www.googleapis.com/auth/drive.file`. This is intentionally narrower than full-Drive access: it lets the app work with files it creates or that the user explicitly shares with it. This service creates a folder named `Shahzad premium encrypted` and stores encrypted message/status envelopes and encrypted attachments there. It does not automatically index every pre-existing file in the Google Drive account.

## 4. First-time administrator setup

1. Start Shahzad premium and select **Administrator access** on the gateway.
2. Paste the Replit HTTPS server URL.
3. Tap **Check server setup**.
4. On the first setup only, enter the Replit `ADMIN_SETUP_TOKEN` secret in the one-time setup field.
5. Create and confirm your own administrator master code (10+ characters). The app sends it over HTTPS to the server; the server stores only a bcrypt hash. The master code is not embedded in the APK.
6. After first setup, the one-time setup token is no longer needed. Admin sign-in uses the master code you created.
7. If you lose the master code, use a controlled server-side reset procedure; do not add a fixed fallback code to the app.

## 5. Connect Google Drive in the Admin Panel

1. Open **API Vault & Admin Panel**.
2. In **Admin Panel • Live Connections**, save the Replit HTTPS URL.
3. Confirm HTTP Server shows **OK**.
4. Tap **Connect Google Drive** and sign in to the Google account that should own this app's encrypted data.
5. Approve the Drive permission prompt.
6. Return to the app and tap **Refresh connection status**.
7. The guide hides only after both the server health check and Drive account check return connected.

If Google does not return a refresh token, remove the app's prior authorization from the Google Account connections page and repeat the OAuth consent with offline access enabled. Never share the refresh token.

## 6. User accounts and chat

Each shared account needs a unique 7-digit ID and a password. When the same HTTPS URL is set on the sign-in screen, registration/login uses the central Replit account store and the Encrypted Hub can use the same server session. Without a server URL, the app can still create a device-local account, but multi-user chat and central monitoring remain unavailable.

Messages, status content and chat comments are encrypted on the Android device before upload. The backend stores ciphertext in Drive and routing/permissions metadata in PostgreSQL. Chat/file content uses AES-256-GCM with RSA-OAEP-SHA256 content-key wrapping per recipient. The account RSA private key can be backed up as PBKDF2-HMAC-SHA256/AES-GCM ciphertext derived from the account password; only the encrypted backup is stored by the backend. A new device needs the correct password to restore it. If both password and every device/key backup are lost, old encrypted content cannot be recovered. Compare each contact's SHA-256 fingerprint over another trusted channel before marking it verified. The All Viewers status mode trusts the server public-key directory; Selected Contacts is the higher-assurance option when each fingerprint is verified. This initial design has not received an independent cryptographic audit, and formal key rotation/revocation remains outstanding.

## 7. Health and troubleshooting

- Health endpoint: `https://YOUR-REPLIT-HOST/health`
- Admin setup status endpoint: `/v1/admin/setup/status`
- Admin Drive status endpoint (requires admin bearer token): `/v1/admin/drive/status`
- Use Replit deployment logs if the service does not start.
- A missing secret prevents startup intentionally. Add the exact secret names above and restart.
- A 401 from Drive normally means an expired/revoked access token or missing authorization; reconnect Drive from Admin Panel.
- A public research request may return fewer than five pages because the crawler skips blocked/non-public pages, follows robots.txt, applies request/time/size limits and protects against SSRF. This is not a guarantee to search every legal website.

## Security boundaries and current limitations

- UI hiding is not the security boundary. All privileged routes validate the server-side JWT role.
- Server secrets and the master code must never be put in Android resources, BuildConfig fields, source control or APK assets.
- Messages/files use client-side AES-256-GCM with RSA-OAEP key wrapping per recipient. An encrypted private-key backup is derived from the account password using PBKDF2 and AES-GCM; the server stores only that encrypted backup. New devices need the password to restore the key. If both the password and original key backup are lost, old encrypted messages cannot be recovered. Contact fingerprint verification, formal key rotation and independent cryptographic review are still required before this can be called fully audited production E2EE.
- Public web research uses public search results and only retrieves pages it can safely fetch and that permit crawling. No crawler can guarantee every website is searchable or lawful to scrape.
