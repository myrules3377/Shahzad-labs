# Shahzad Prime

**Shahzad Prime** is an Android AI and communication client backed by Cloudflare Workers and Cloudflare D1.

## Backend architecture

- **Backend:** Cloudflare Worker in `worker.js`.
- **Database:** Cloudflare D1, bound to the Worker as `dp`.
- **Private file storage:** Google Drive through the Worker OAuth integration.
- **Transport:** HTTPS only.
- **No Render or separate Node.js/PostgreSQL backend is used.**

## Deploy the Worker

1. Open the Cloudflare dashboard and select the Worker used by the app.
2. Deploy the current repository's `worker.js` source.
3. Confirm the active D1 binding is named `dp`. A legacy `DB` alias is accepted by the source as a compatibility fallback, but `dp` is authoritative.
4. Apply the SQL migration in `migrations/0002_safety_archive.sql` to the same D1 database before enabling message deletion under the archive flow.
5. Configure a Cron Trigger for the Worker (for example, daily) so the scheduled archive-expiry handler can purge eligible records after their three-year retention period.
6. Confirm `/health` reports the D1 service as healthy.

## Important security notes

- Existing client-encrypted messages remain encrypted. Envelope version 1 is treated as the legacy format; the Worker records envelope version metadata and accepts the supported version markers.
- Admin inspection is read-only and audited, but E2EE means the Admin sees metadata and ciphertext references, not decrypted message or attachment contents.
- Rooted or modified Android devices can weaken local storage and screen-capture protections.
- A GitHub commit does not deploy the Worker or apply D1 migrations automatically.
