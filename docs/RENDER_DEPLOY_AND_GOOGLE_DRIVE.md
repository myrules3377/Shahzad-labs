# Shahzad premium — Render server setup

This repository now includes a Render Blueprint at the repository root (`render.yaml`). It defines the Node.js API service and its PostgreSQL database. The GitHub commit does not deploy anything by itself: you must connect the repository to Render and approve the Blueprint in the Render Dashboard.

## 1. Deploy the Blueprint from GitHub

1. Open the Render Dashboard and connect your GitHub account if it is not connected.
2. Create a new Blueprint and select the private repository `myrules3377/Shahzad-labs`.
3. Select branch `feature/premium-dual-interface` and the Blueprint file `render.yaml`.
4. Review the resources and settings before applying the Blueprint.
5. The initial Blueprint is deliberately configured with Free test resources:
   - Web service: `shahzad-premium-backend`
   - PostgreSQL database: `shahzad-premium-db`
   - Region: Singapore
6. Apply the Blueprint. Render builds the backend from the `backend/` root directory and starts it with `npm start`.
7. Open the web service page and copy its HTTPS URL. It will look like `https://<service-name>.onrender.com`.

The service's health endpoint is:

```text
https://<service-name>.onrender.com/health
```

It should return JSON containing `ok: true`. Paste only the base HTTPS URL (without `/health`) into Shahzad premium's server URL field.

## 2. Important Free-plan warning

The Blueprint uses Free resources only to make initial testing possible without silently choosing a paid plan. Render's current documented limitations include:

- Free web services can spin down when idle and can be restarted by the platform. That is not suitable for dependable always-on real-time messaging.
- Free Postgres is limited to 1 GB, has no backups and expires 30 days after creation. Render provides a 14-day grace period after expiry to upgrade before deleting the database.
- Free service usage is subject to monthly instance-hour, outbound-bandwidth and build-pipeline limits.

**Do not store real users' long-term chat metadata in the Free database.** Before production use, upgrade the web service to an always-on paid plan and the Postgres database to a durable paid plan, and confirm the new plan and data-retention terms in Render. Do not approve any paid upgrade until you have reviewed its price.

Official Render references:
- Free plan limits: https://render.com/docs/free
- Blueprint specification: https://render.com/docs/blueprint-spec
- Monorepo/root-directory configuration: https://render.com/docs/monorepo-support

## 3. Generated server secrets

The Blueprint asks Render to generate these values. Keep them in Render's Environment settings; do not copy them into GitHub source files, Android resources, screenshots, issue comments or public chats.

| Environment key | Purpose |
|---|---|
| `JWT_SECRET` | Signs user and admin sessions. |
| `ADMIN_SETUP_TOKEN` | One-time protection for first administrator setup. This is not the admin master code. |
| `DRIVE_TOKEN_ENCRYPTION_KEY` | Encrypts the Google OAuth refresh token before storing it in PostgreSQL. |
| `DATABASE_URL` | Automatically linked to the Blueprint's Render Postgres database. |

If any generated value is lost, rotate it from the Render Dashboard and follow the service's re-deployment process. Rotating `JWT_SECRET` invalidates existing sessions. Rotating `DRIVE_TOKEN_ENCRYPTION_KEY` requires a controlled migration of the stored encrypted Drive refresh token before replacing the key; do not rotate it casually.

## 4. Configure Google Drive OAuth

1. In Google Cloud Console, create or select a project.
2. Enable the Google Drive API.
3. Configure the OAuth consent screen. During testing, add the Google account that will own the app's Drive files as a test user.
4. Create an OAuth 2.0 Client ID of type **Web application**.
5. In Render, open the `shahzad-premium-backend` service → Environment.
6. Add `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` with the values from Google Cloud.
7. The backend derives the callback URL from Render's `RENDER_EXTERNAL_URL` when `GOOGLE_REDIRECT_URI` is not manually set. After the Render service URL is known, add this exact URL to Google's **Authorized redirect URIs**:

```text
https://<service-name>.onrender.com/v1/drive/oauth/callback
```

8. Save the Render Environment changes and allow the service to redeploy.
9. In Shahzad premium, enter the Render HTTPS base URL in the Admin gateway and complete the first-time admin setup.
10. Open the Admin Panel → Live Connections → Connect Google Drive. Sign in to the intended Google account, approve the permission, return to the app and tap **Refresh connection status**.

The backend requests only the `drive.file` OAuth scope. It creates a folder called `Shahzad premium encrypted` and stores encrypted message/status envelopes and encrypted attachment files that this app creates. This limited scope does not silently read every existing file in the user's Drive or import a whole Drive library.

## 5. First administrator setup

1. Open Shahzad premium and choose **Administrator access**.
2. Paste the Render HTTPS server base URL.
3. Tap **Check server setup**.
4. On the first setup, find the generated `ADMIN_SETUP_TOKEN` in the Render service's Environment settings and enter it in the one-time setup field.
5. Create and confirm your own administrator master code (at least 10 characters).
6. The server stores only a bcrypt password hash of the master code. The literal code is never embedded in the APK or source repository.
7. Later admin logins use the master code. The one-time setup token is not the master code and should not be shared.

## 6. Connect users and use chat

- Set the same Render HTTPS base URL on each device's sign-in screen.
- Each account registers with a unique 7-digit ID and password.
- Online chat uses the server's HTTPS REST endpoints and authenticated WebSocket endpoint `/v1/realtime`.
- Message, status and attachment contents are encrypted on the Android device before upload. The backend stores encrypted content envelopes in the connected Google Drive and chat/routing metadata in PostgreSQL.
- The app also stores encrypted local attachment backups in app-private storage. Decrypted file exports are saved only when the user chooses the download action.
- Selected Contacts status should be used for a smaller audience where every contact's SHA-256 fingerprint can be checked through another trusted channel. All Viewers trusts the server's public-key directory.

## 7. Health checks and troubleshooting

- Base server URL: `https://<service-name>.onrender.com`
- Health: `/health`
- First-admin status: `/v1/admin/setup/status`
- Admin Drive status: `/v1/admin/drive/status` (requires admin bearer token)
- If the service fails to start, inspect Render → Service → Logs. The server intentionally refuses to start when `DATABASE_URL`, `JWT_SECRET`, `ADMIN_SETUP_TOKEN` or `DRIVE_TOKEN_ENCRYPTION_KEY` is missing or malformed.
- If Admin Panel says Google OAuth is not configured, confirm `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` are set and the service has redeployed.
- If Google returns a redirect URI mismatch, make sure the exact callback URL above is in Google's Authorized redirect URIs.
- If Drive connection was revoked or the refresh token stops working, reconnect through the Admin Panel.

## Security and reliability limits

- HTTPS protects data in transit; the client-side AES-GCM/RSA envelope encryption is a separate layer.
- Contact public-key fingerprints must be compared out of band before using Selected Contacts. Formal key rotation/revocation and independent cryptographic review remain outstanding.
- The public research crawler respects robots.txt and applies DNS/IP safety, response-size, request-time and content-type limits. It cannot guarantee searching every public website.
- Local library retrieval currently handles the supported text-based PDF/TXT/Markdown paths; it does not guarantee extraction from scanned PDFs or DOCX.
- A local copy is retained if central feedback delivery fails, but automatic background retry is not yet implemented.
