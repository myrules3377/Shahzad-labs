# Shahzad premium

**Shahzad premium** is an Android AI and communication client backed by Cloudflare Workers and Cloudflare D1.

## Project handoff and web research requirements

The durable research behavior, source-count rules, directory discovery plan, and verification checklist are maintained in [`docs/WEB_RESEARCH_REQUIREMENTS.md`](docs/WEB_RESEARCH_REQUIREMENTS.md). Update that handoff when research requirements change so work can resume even if a chat thread reaches its message limit.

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
- Admin review is disclosed in Advance Chat policy consent version 4. For messages encrypted after the Admin public key is registered, the authorized Admin device can decrypt eligible content locally; the Worker never receives the Admin private key or plaintext. Message-list reads and attachment downloads are audited. Older messages without an Admin-wrapped key remain unavailable. Soft-deleted message envelopes remain available to the Admin history view while retained in the database/archive.
- Rooted or modified Android devices can weaken local storage and screen-capture protections.
- A GitHub commit does not deploy the Worker or apply D1 migrations automatically.


## Combined roadmap implementation notes

- The authoritative production D1 binding is `dp`; the Worker source accepts `DB` only as a backward-compatible fallback.
- Apply `migrations/0013_combined_roadmap_foundation.sql` to the same D1 database before enabling the new VIP-room, moderation, link-risk and push-token routes.
- Admin message review is client-side: message envelopes are decrypted only on the registered Admin device using its locally held private key. The Worker stores ciphertext and audit records, not plaintext.
- Advance Chat consent version 4 is required before opening Advance Chat. The notice discloses that the registered Admin public key is a wrapped-message recipient for eligible messages; Admin review and attachment access are limited to the authorized Admin device and are audited. Users with an older consent version must accept version 4 before opening Advance Chat.
- Admin live UI settings are stored in D1 and fetched by clients. VIP room codes are six digits, hashed server-side, rate-limited and expire within 1–24 hours.
- Link safety checks inspect message drafts locally. Only a risk level and count are sent to the Worker; the URL and message text are not uploaded. Three separate suspicious-link events within 15 minutes trigger a 24-hour messaging restriction.
- The app currently has Android device TextToSpeech and realtime polling notifications. FCM delivery is not verified: Firebase project configuration and sender credentials are not present in this repository.
- WebRTC call interfaces are placeholders. Live calling requires a signaling service and verified STUN/TURN configuration. Automatic translation and decoy-PIN behavior remain optional/unverified modules.


## Phase 2 AI provider adapter compatibility

The dynamic provider router currently supports these request protocols:

- **Gemini** — native Gemini `generateContent` requests to `generativelanguage.googleapis.com`.
- **Groq** — OpenAI-compatible chat-completions requests to `api.groq.com`.
- **OpenAI-compatible providers** — chat-completions requests to `api.openai.com` and explicitly approved compatible endpoints.
- **Cloudflare AI** — OpenAI-compatible chat-completions through `gateway.ai.cloudflare.com` (AI Gateway endpoint configured for the OpenAI-compatible interface).

The endpoint allowlist is intentionally limited to those hosts. Native Anthropic Messages API endpoints and Cloudflare REST API endpoints are not supported by the current adapter and must not be configured as provider endpoints. Anthropic models may only be used through an explicitly configured Cloudflare AI Gateway OpenAI-compatible route when the Gateway account supports that model and route. This does not constitute native Anthropic adapter support.

A host being allowlisted does not guarantee model availability, credentials, account entitlements, or upstream connectivity. Those must be tested independently from protocol validation.
