# Phase 2 implementation status — adaptive quota and provider router

**Branch:** `feature/phase2-preview-gates`  
**Deployment state:** isolated Preview Worker now runs the Phase 3 runtime slice from commit `2dba48d301e10e71307373fcef82fce618eca345` (deployment `276a954e40854535ac9c81e06fbe01d5`). The adapter-cleanup baseline `16adba0e...` is included. Deployment used content-only upload; existing Preview bindings and secrets were read back after deployment.  
**D1 state:** Preview D1 has migrations `0015` and `0016`; production D1 remains untouched.

## Implemented in this branch

### Quota coordinator
- Durable Object export remains `QuotaCoordinator`; the Worker uses one coordinator ID per Pakistan-local day.
- Hard category ceilings are enforced in the coordinator: `MAIN_AI=30`, `CHAT_SUMMARIZE=16`, `OTHER_TOOLS=20`.
- Equal-share calculation is `min(hard ceiling, floor(total enabled provider request capacity / distinct authenticated active users))`.
- Authenticated non-admin API activity is recorded in `adaptive_daily_users` while the adaptive feature flag is enabled.
- User request reservation is idempotent by request ID. Provider attempts have separate reservations.
- Provider token capacity reserves an estimate before the upstream request, then commits reported token usage where available. Abandoned provider reservations expire; daily Durable Object state is cleaned by an alarm.
- Special-user `quota_cap_enabled=true` applies equal-share allocation. Turning it OFF uses the Admin-configured allowance, still bounded by the category hard ceiling and provider capacity. OFF does not mean unlimited.
- Migration `0016` now defaults `quota_cap_enabled` to ON. This corrects the earlier unsafe default of OFF for newly created override rows.

### Provider routing and Admin APIs
- Dynamic provider registry supports Gemini, Groq, OpenAI-compatible and custom protocol records.
- Provider API keys use AES-GCM encryption with the separate Worker secret `AI_PROVIDER_ENCRYPTION_KEY`; the key is never returned by registry reads.
- Gemini and Groq use fixed protocol hostnames. OpenAI-compatible/custom endpoints must use HTTPS and an exact hostname from `PROVIDER_HOST_ALLOWLIST`. Redirects are rejected and each upstream attempt is limited to four seconds.
- The complete eligible provider pool is loaded (no five-provider query limit). A daily Durable Object rotation cursor selects a different primary provider on successive logical requests, with up to three circular fallback attempts. Priority/health/latency order seeds the rotation. A successful request calls only its selected provider; each individual attempt is capped at four seconds. Failed provider reservations are released; successful provider attempts are committed separately.
- New Admin endpoints:
  - `GET /v1/admin/ai/provider-registry`
  - `POST /v1/admin/ai/provider-registry`
  - `DELETE /v1/admin/ai/provider-registry/:providerId`
  - `GET /v1/admin/ai/quota-policy`
  - `PATCH /v1/admin/ai/quota-policy`
- AI request routes:
  - `POST /v1/ai/chat` — normal AI; tool identity can be supplied by the Android client.
  - `POST /v1/ai/summarize` — summary category, hard cap 16.
  - `POST /v1/ai/tool` — specialist tools, normally hard cap 20. Tone/language-style tool IDs 75, 76 and 85 are classified into `MAIN_AI` (30).
- Existing `/v1/admin/ai/providers` and legacy Gemini/Groq/Cloudflare AI fallback remain available. When `ADAPTIVE_QUOTA_ENABLED` is not `true`, the three AI request paths use the legacy provider flow. This preserves existing behavior until the new database and Cloudflare bindings are verified.
- Android `HubApi` exposes registry/quota API methods and the Admin screen now includes a dynamic multi-provider registry editor. Each provider has a horizontal row with name, model, endpoint, protocol, masked key status, enable state, priority, request/token capacity, health, latency, Save, Test and Delete controls. A separate Add Provider form is available. The registry GET response returns only `keyConfigured` and health metadata; it never returns the encrypted key or plaintext key. Android handles D1 numeric 0/1 flags when rendering key and enabled states. `GeminiClient` routes ordinary text through the gateway when configured and sends specialist tools/summaries to their category-specific routes. A gateway error explicitly marked as adaptive-quota-enforced never falls back to a local key; legacy-mode provider errors may use the previous local-key fallback only when the Worker explicitly marks it safe. Admin-disabled AI cannot be bypassed through local fallback. Network failures fail closed when the gateway is configured. If the managed gateway URL is configured but the session token is missing, Android now refuses to fall through to a locally stored provider key; it asks the user to sign in instead.

## Required Cloudflare configuration before activation

1. Apply `0015_adaptive_quota_foundation.sql` and then `0016_adaptive_quota_policy_controls.sql` to the same D1 database bound as `dp`.
2. Create and bind the SQLite-backed Durable Object namespace as `QUOTA_COORDINATOR`, exporting class name `QuotaCoordinator`.
3. Add Worker secret `AI_PROVIDER_ENCRYPTION_KEY` as exactly 32 bytes (hex or base64). Keep it out of GitHub and source files.
4. Set `ADAPTIVE_QUOTA_ENABLED=true` only after the D1 tables and Durable Object binding are read-back verified.
5. For OpenAI-compatible/custom providers, configure `PROVIDER_HOST_ALLOWLIST` as comma-separated exact hostnames. Gemini and Groq use their fixed provider hostnames.
6. Add provider entries through the Admin registry. Existing legacy provider keys are not automatically copied into the new registry.

## Known limitations / not production-complete yet

- Provider request reservations are atomic. Token usage is taken from upstream usage metadata when available; otherwise a conservative character-based estimate is used. Therefore token-cap accounting is approximate for providers that do not return usage metadata.
- Android image/PDF attachment requests now use authenticated `POST /v1/ai/attachment` when the gateway is configured. The Worker enforces the same logical user quota and provider request/token reservations; attachment bytes are limited to 15 MB and accepted MIME types are checked against file signatures. Image attachments can use compatible vision providers; PDF attachments are restricted to Gemini protocol providers. Legacy mode explicitly allows the existing direct local-key path, while adaptive-quota mode fails closed and cannot be bypassed.
- Provider endpoints now require HTTPS on port 443, exact protocol hostname/host allowlisting, valid DNS-label syntax, no IP literals (including shorthand numeric forms), no localhost/private/reserved suffixes, no userinfo/query/fragment, and redirects are rejected. This is strong hostname-level SSRF hardening. **DNS rebinding is not fully eliminated**: Cloudflare Workers fetch does not provide a general arbitrary external-origin IP pinning control. Full DNS-answer/IP pinning requires a dedicated outbound egress proxy that resolves A/AAAA, rejects non-public addresses, and pins the selected address through the connection. Until that exists, only Admin-trusted exact provider hostnames may be allowlisted; never allow user-supplied hosts.
- Specialist category selection currently comes from the authenticated app route and tool ID. A modified client can deliberately label a specialist request as ordinary chat; hard ceilings and shared provider capacity still apply, but strict adversarial category enforcement would require a server-side classifier/attested client policy.
- Tool routing maps summary IDs 3, 43, 79 and 91 to `CHAT_SUMMARIZE`; tone/language-style IDs 75, 76 and 85 to `MAIN_AI`; other specialist tool IDs to `OTHER_TOOLS`.
- Automated checks include the quota/router harness, provider-route source/security contract checks, nine-provider mock CRUD lifecycle, nine mocked connectivity calls, secret non-disclosure assertions, bounded failover simulation, and a disposable SQLite migration test for migrations 0015/0016 including provider constraints and cascade behavior. These provider CRUD/connectivity tests use an in-memory mock registry and mocked upstream HTTP responses; they do not prove live D1 CRUD or real vendor API credentials. The CI workflow runs Android `assembleDebug` and `testDebugUnitTest`.
- No production D1 migration, Durable Object namespace, Worker deployment, or APK release was performed by these commits.
- The final four-pass security/reliability/regression investigation is still pending.

## Regression protection

- The adaptive router is explicitly opt-in; legacy AI fallback remains active while the flag is unset/false.
- Login/session issuer, existing chat/message routes, Google Drive OAuth/storage, Secret Rooms and Admin legacy provider settings were not intentionally replaced.
- Automated Phase 2 tests cover category ceilings, equal-share limits, special-user override behavior, idempotency, concurrent reservations, provider token reservation/commit/release and endpoint allowlisting. Android compilation/unit tests and Worker syntax checks are wired into the branch CI workflow.

## Latest provider registry implementation and verification boundary

- The Admin connectivity test route is `POST /v1/admin/ai/provider-registry/:providerId/test`. It calls `adminOnly()` before provider lookup, decrypts the stored credential only inside the Worker, invokes the selected protocol adapter, stores health/latency/error-code metadata, and returns only status/model/latency or a sanitized error code.
- Registry reads join `adaptive_provider_health` and expose `keyConfigured`, never `encrypted_api_key`.
- The Android Admin UI is wired to registry GET/POST/DELETE and the provider test route. API-key input fields use password masking and are cleared after successful save.
- CI has a nine-provider mocked CRUD/connectivity/failover test. Live vendor connectivity, live D1 CRUD integration, and authorization testing against a disposable Worker/D1 deployment remain separate gates.
- Migrations 0015 and 0016 have been applied to an in-memory disposable SQLite database in CI. This validates SQL/table/constraint/cascade behavior, but is not a production D1 migration and does not replace a Cloudflare preview D1 verification.
- DNS hostname checks and redirect rejection are present, but DNS rebinding is not solved by the current Worker fetch path. A dedicated outbound egress proxy with DNS answer validation and IP pinning remains a release blocker.


## Current verification checkpoint — 8 December 2026

- **PASS — Preview D1 migrations:** migrations 0015 and 0016 were applied to the isolated Preview D1; the expected migration records and application schema were read back.
- **PASS — Preview Durable Object concurrency:** a real Preview Durable Object test accepted exactly 7 of 40 simultaneous reservations at capacity 7, released all 7, and accepted 7 in a second burst.
- **PASS — adapter security policy:** CI verifies the implemented Gemini, Groq, OpenAI-compatible and Cloudflare AI Gateway-compatible host policy, and rejects unsupported Anthropic-native and Cloudflare REST endpoints.
- **PASS — nine-provider mocked route lifecycle:** provider registry CRUD, mocked connectivity, secret non-disclosure, blank-key update preservation, sanitized errors and failover simulation passed in CI. These are mocked provider calls, not proof of real vendor credentials.
- **PASS — disposable SQLite migrations:** migrations 0015/0016 passed the disposable SQLite schema, constraints and cascade checks.
- **PASS — Preview Worker content update:** the isolated Worker was updated using the content-only upload endpoint first to adapter-cleanup source and then to the Phase 3 runtime source. Latest deployment: `276a954e40854535ac9c81e06fbe01d5`. Read-back confirmed its Preview D1 binding still points to `8bc41d68-1f64-44cb-924e-5d3c5eef1f49`, its `QuotaCoordinator` binding still points to `170a44b6ea9540b3a2fa3c05a9e8d1cb`, and all four existing secret bindings remain present.
- **MANUAL ADMIN VERIFICATION PENDING — authenticated Preview HTTP E2E:** no `PREVIEW_ADMIN_TOKEN` was added to GitHub Actions, so the deployed Worker’s authenticated Admin/provider route and quota/failover route have not yet been exercised end-to-end with a test account. This is a separate verification item; it does not invalidate the PASS results above.
- **Production protection:** no change was made to `main`, production Worker `restless-star-1b06`, or production D1 `sp_dp`.

Phase 2's isolated foundation/security/concurrency/mock-test gates have passed. Keep the final authenticated Preview HTTP E2E marked **Manual Admin Verification Pending**; do not claim that the live authenticated route has passed or that Phase 2 has no remaining verification items.

- **PASS — fresh Phase 2 + Phase 3 CI:** run #21 passed the adapter policy, Phase 3 runtime tests, and deterministic quota reservation/concurrency regression. Android/Worker CI run #220 passed Worker syntax, quota/router tests, provider mocked lifecycle, Phase 3 runtime tests, disposable SQLite migrations, Android `assembleDebug`, and Android unit tests.
- **PREVIEW PUBLIC SMOKE CHECK:** a new workflow step now checks the deployed Preview `/health` endpoint and confirms the App Builder and research routes require authentication. This public-only smoke check does not replace the still-pending authenticated Admin E2E.


## Phase 3 security follow-up — 8 December 2026

- App Builder requirements intake is now part of the Android chat flow: original request, app purpose, target platform, required features, and an explicit review checkbox are collected before a plan can be confirmed.
- Confirmation requires a signed-in session and calls authenticated `POST /v1/app-builder/confirm`. Worker requires both `confirmed=true` and `userConfirmed=true`, validates field lengths, checks the Admin `app_builder` feature switch, and writes an audit event.
- The confirmation response always states `executionStarted=false`. The plan receipt is stored encrypted in the Android SecureVault after server confirmation.
- No GitHub write, commit, repository mutation, APK build, or deployment is wired to the approval endpoint. This is deliberate: the build executor remains **NOT CONFIGURED**. Approval records consent only and does not execute work.
- App Builder master toggle remains default OFF.
- Added separate Admin master toggles `web_research` and `ziauddin_academic_research`, both default OFF in the Worker feature defaults and Admin UI.
- Worker `POST /v1/research` enforces `web_research`; Ziauddin Board mode additionally enforces `ziauddin_academic_research`. A 403 from either gate is not bypassed by an Android direct-search fallback.
- Preview Worker latest deployment: `49aa08f11cf742708d1e449db0ea257a` (source commit `fc141e2b9bb957cdcae7005c627e884cc7551a4e`). Content-only upload preserved Preview D1 `8bc41d68-1f64-44cb-924e-5d3c5eef1f49`, DO namespace `170a44b6ea9540b3a2fa3c05a9e8d1cb`, and all four secret bindings.
- CI run #42 passed the Phase 3 static/runtime contract, Preview health/auth smoke, adapter policy, and quota regression. Android/Worker CI run #241 has Worker verification PASS; Android `assembleDebug` is still in progress at this documentation checkpoint.
- Authenticated Preview Admin plan-confirmation and toggled research route E2E remain unverified because no Preview Admin JWT/token has been supplied to CI. Do not claim those authenticated requests passed.


## Current verification update — 8 Dec 2026

- Phase 3 Self-Awareness: added the `self_awareness` Admin master feature, default OFF. User preferences are self-entered only; private chats, listening history, browsing history, and inferred personality/sensitive traits are not analyzed.
- Users can view/edit their own likes, music/audio preferences, dislikes, learning/communication preferences and self-description. Sharing with Admin requires explicit consent; users can revoke consent and delete the profile.
- Admin can select allowed profile fields. Policy changes apply on the server immediately and disallowed fields are purged from stored profiles. Admin user-detail card displays account metadata and the same consented user-written summary; reads are audit logged.
- Preview Worker version #8: `d90ec1da-53b1-400d-b09a-5ee00ea8d269`; deployment `3991f007-43b9-491b-a38c-6da300be4198`. Preview D1, Durable Object, plain-text bindings, and secret names were read back and verified after deployment.
- Phase 2 Preview gates run #62: PASS, including security policy, Phase 3 regression checks, quota concurrency and deployed Preview health/auth smoke.
- Android/Worker CI run #261: PASS. `assembleDebug` and `testDebugUnitTest` completed successfully; Worker syntax, quota/security, provider registry/failover, Phase 3 regression and disposable SQLite migration tests passed.
- Authenticated Admin self-awareness policy/profile E2E remains pending because `PREVIEW_ADMIN_TOKEN` is not configured in GitHub Actions. Public Preview smoke does not prove authenticated Admin routes.
- `main`, production Worker `restless-star-1b06`, and production D1 `sp_dp` remain untouched.
