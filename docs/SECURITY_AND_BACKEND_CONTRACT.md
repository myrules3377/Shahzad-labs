# Shahzad premium — Security and backend contract

This document records what the Android client currently does and what a production backend must implement before multi-user chat, central audit, or server-backed accounts can be described as active.

## Security boundary

- The Android app must never contain the administrator master code, a service secret, or a signing key in source, assets, resources, Gradle config, or the APK.
- Admin unlock is sent only over HTTPS to `POST /v1/admin/unlock`. The client expects `{ "accessToken": "..." }`. The server must compare the submitted code against a server-side secret hash using a constant-time comparison, rate-limit attempts, apply IP/device throttling, emit security audit events, and issue a short-lived scoped token.
- Store the master-code hash in a secret manager/environment secret. Prefer a memory-hard password hashing scheme such as Argon2id with a unique salt. Never log the submitted code. Do not put the literal master code in this repository.
- Client-side role hiding is a user-interface control, not an authorization boundary. Every privileged API must verify the bearer token and role on the server. A modified APK must not be able to read admin data or perform admin actions.
- All endpoints require HTTPS. Reject plain HTTP, embedded URL credentials, and untrusted redirects. Rotate/revoke expired or compromised tokens.
- Android local records are encrypted with the existing SecureVault (Android Keystore-backed AES-GCM). Local user accounts created by this version are device-local; they are not yet shared with other devices.

## Required endpoints

### Admin authentication

`POST /v1/admin/unlock`

Request:
```json
{ "masterCode": "<entered-once>" }
```

Success:
```json
{ "accessToken": "<short-lived-scoped-token>", "expiresAt": "2026-12-02T20:00:00Z" }
```

Failures must return a generic 401/429 response. Do not disclose whether the stored secret or account identifier was close to correct.

### Shared user accounts

For multi-device sign-in, replace device-local registration with:
- `POST /v1/auth/register` — validate unique 7-digit public ID, name, password policy and optional profile metadata.
- `POST /v1/auth/login` — return a short-lived access token and refresh token; persist refresh credentials only in Android secure storage.
- `POST /v1/auth/logout` and `POST /v1/auth/refresh`.
- Server-side password hashing, rate limiting, account recovery, device/session revocation and authorization checks are required.

### Encrypted Hub

The client must not label messages end-to-end encrypted until a reviewed client-side cryptographic protocol and key lifecycle exist. TLS protects data in transit; it does not, by itself, provide end-to-end encryption.

Proposed endpoints:
- `GET /v1/chats`, `POST /v1/chats`
- `GET /v1/chats/{chatId}/messages?cursor=...`
- `POST /v1/chats/{chatId}/messages`
- `PATCH /v1/messages/{messageId}` and `DELETE /v1/messages/{messageId}`
- `POST /v1/messages/{messageId}/reactions`
- `GET /v1/statuses`, `POST /v1/statuses`, `DELETE /v1/statuses/{statusId}`

Status visibility must be enforced server-side:
- `ALL` — all permitted chat members/viewers.
- `PRIVATE` — author only.
- `CONTACTS` — only explicitly selected contact IDs.

For audio, video and file attachments, use authenticated upload-session creation, short-lived signed upload URLs, content-type/size limits, malware scanning where files are processed, and authorized download URLs. Do not accept arbitrary filesystem paths from clients.

If E2EE is added, encrypt message and media payloads on sender devices, authenticate recipients, protect private keys in platform secure storage, support key rotation/recovery, and document device-loss behavior. The server should store ciphertext and public metadata only. Use a well-reviewed protocol/library; do not invent a custom cipher or hand-roll key exchange.

Realtime transport may use authenticated WebSocket `/v1/realtime` events for new, edited, deleted and reaction messages. The REST API remains the source of truth for reconnect and synchronization.

### Monitoring and feedback

- `POST /v1/feedback` accepts a user-scoped category, message, timestamp and app version.
- `GET /v1/admin/feedback` requires admin role.
- `POST /v1/admin/audit` records event type, tool identifier, timestamp, user ID and a privacy-filtered query summary.
- `GET /v1/admin/audit` requires admin role and pagination.
- Redact passwords, access tokens, API keys, email addresses and government identifiers before storing query text. Apply retention limits and an access audit trail.

### Public research

A server-side research endpoint (for example `POST /v1/research`) must identify its search/index sources, respect robots.txt and site terms, use reasonable crawl limits, filter private data, return URLs and publication/update dates, and preserve citations. "Search every legal website" is not a technically achievable or supportable guarantee. The client must distinguish no result, source failure and uncertain claims; it must never fabricate an answer merely to avoid saying it does not know.

## Current client status

Implemented in the Android feature branch:
- Device-local registration/login with 7-digit ID, name, optional selected photo, salted PBKDF2 password hash, and encrypted local session persistence.
- First-login English VIP walkthrough.
- Admin unlock client call to the HTTPS endpoint above (the endpoint itself is not deployed by this repository).
- Non-admin UI restrictions for API Vault, Tools Hub, Internet & Research and bulk upload.
- Marine animated background with fish/dolphin illustrations and translucent app surface colors.
- Per-user encrypted local chat archive.
- Persistent Roman Urdu default with an in-app language toggle for Roman Urdu, English, Urdu and Hindi.
- Local encrypted tool audit and feedback queue with user ID and timestamps.
- Admin UI to view local audit/feedback and store an HTTPS backend URL.

Not yet implemented or verified:
- A deployed backend, central user accounts, central analytics, or remote feedback delivery.
- The Encrypted Hub's multi-user message API, realtime sync, edit/delete/reactions, attachments or visibility policy.
- End-to-end encryption/key exchange.
- Universal web crawling. The existing AI and public-research provider path remains as configured in the current project.
- A successful Android build/test for this branch. CI should run on the review pull request; do not distribute an APK until it passes.

## Operational setup checklist

1. Deploy the backend and configure the master-code hash as a secret; do not use the literal secret in code.
2. Implement and test every endpoint above with strict server-side authorization, rate limiting, request validation, retention and audit policies.
3. Set the HTTPS API base URL in the Admin Backend Settings card.
4. Test ordinary-user/admin access with separate accounts and direct API calls (not only visible UI navigation).
5. Review CI build/test results and perform real-device testing before releasing an APK.
