# Phase 4 — Preview Capacity, API Classification & Billing Audit

Date: 2026-12-08
Branch: `feature/phase2-preview-gates`
Scope: read-only inspection of isolated Preview plus Cloudflare account-level metadata.
Production safety: no Production Worker, Production D1, billing policy, or `main` branch was modified.

## Executive result

**Phase 4 load-test gate: BLOCKED — do not start staged VU ramp yet.**

Reasons:
1. Cloudflare billing usage and spend-policy reads returned HTTP 403 (Cloudflare API authentication/permission error). The current connection does not have the required Billing Read permission. Therefore current billable spend and existing spend limits are not verified.
2. Cloudflare Spend Management policies are account-wide for Workers and separately account-wide for Durable Objects. A blocking policy can pause other apps in the same account, including Production. Do not create or change a blocking policy without reviewing the existing policies, current spend, billing cycle, and explicit owner approval of the threshold.
3. Worker source has adaptive per-user AI quotas, but no general request-rate limiter was found in the global request path. Admin unlock has a narrow failed-attempt lockout; it is not a general API rate limit.
4. Preview AI provider registry is empty, so real provider-backed AI load scenarios are not ready.

## Verified Preview resources

- Worker: `shahzad-labs-phase2-preview`
- Preview URL: `https://shahzad-labs-phase2-preview.myrules3377.workers.dev`
- Worker settings: usage model `standard`; compatibility date `2026-12-08`; `ADAPTIVE_QUOTA_ENABLED=true`.
- Worker bindings: Preview D1 `8bc41d68-1f64-44cb-924e-5d3c5eef1f49`; Durable Object namespace `170a44b6ea9540b3a2fa3c05a9e8d1cb`, class `QuotaCoordinator`.
- D1 metadata: 51 tables; file size 622,592 bytes (608 KiB); APAC region.
- Read-only D1 counts at inspection time: users 0, chats 0, messages 0, channel_members 0, chat_members 0, adaptive_daily_users 0, adaptive_provider_registry 0.
- Adaptive feature policies: MAIN_AI cap 30/day, CHAT_SUMMARIZE cap 16/day, OTHER_TOOLS cap 20/day; all three enabled in Preview D1.
- Durable Object namespace currently contains one object and reports `hasStoredData=true`. This is not evidence of a clean DO state; inspect its own storage before a destructive test.
- Observability Usage API returned 8,300 events in the selected 30-day window, but the returned breakdown named only Production Worker `restless-star-1b06` (Dec 3: 400; Dec 4: 3,800; Dec 5: 4,100). These are telemetry event counts, not billable Worker request totals and not Preview traffic totals.

## Billing and spending-limit inspection

Attempted read-only calls:
- GET `/accounts/{account_id}/billable-usage`
- GET `/accounts/{account_id}/billable-usage/info`
- GET `/accounts/{account_id}/billing/spend-policies`
- GET `/accounts/{account_id}/billing/spend-policies/activity`

All returned HTTP 403. Spend Policies specifically requires Billing Read (`billing:read`) or Billing Write (`billing:write`). No spend-policy records, balances, billing-period dates, or thresholds were retrieved. Do not infer that no policies exist.

Cloudflare's current Spend Management documentation says:
- Workers and Durable Objects have separate spending policies.
- Each policy applies across the account for that product, not to one Worker or one environment.
- A Workers usage-block policy can reject new invocations for every Worker in the account; a Durable Objects limit can pause supported DO operations across the account.
- Included usage is deducted before spend calculations; metering and enforcement can be delayed, so a threshold is not a guaranteed invoice ceiling.
- Notification-only policies do not block service.

Consequently, account-wide blocking is not a safe Preview-only test guard. Prefer notification policies plus strict test-side abort controls for Preview tests, unless the account owner explicitly approves the account-wide service interruption risk and threshold.

## API endpoint classification — source inspection

The Worker has a global bearer-token authentication gate after the explicitly public/pre-auth routes. Most endpoints are therefore **authenticated user** by default; routes marked `/v1/admin/*` additionally call `adminOnly()` in their handlers. Resource-level membership checks apply to chat/channel data.

### Public or pre-authentication routes

- `OPTIONS /*`: CORS preflight.
- `GET /health`: public health/D1 probe.
- `GET /v1/admin/setup/status`: setup state (email is masked).
- `POST /v1/admin/setup`: one-time setup token plus credential validation; permanently locks after setup.
- `POST /v1/admin/unlock`: Admin code; has a failed-attempt lockout (7 failures, 30-second lock).
- `POST /v1/auth/register`: public registration.
- `POST /v1/auth/login`: public login.
- `GET /v1/policy`: published policy.
- `GET /v1/wallpapers`: wallpaper metadata.
- `GET /v1/wallpapers/shared_{id}`: shared wallpaper binary.
- `GET /v1/drive/oauth/callback`: OAuth callback handled before the general bearer gate; OAuth state validation is required.

### Authenticated user routes

- `GET /v1/policy/status`, `POST /v1/policy/accept`
- AI: `POST /v1/ai/chat`, `/v1/ai/tool`, `/v1/ai/summarize`, `/v1/ai/attachment`
- Research/app: `POST /v1/research`, `GET /v1/app-builder/status`, `POST /v1/app-builder/confirm`, self-awareness GET/PUT/DELETE, feature/tool authorization.
- Account/user: key-backup GET/POST, users GET, public-key POST, contacts GET/POST, push-token POST.
- Chat/community: channels, channel members/subscribe/posts, chat settings/presence, blocks/reports, chats/messages/state, statuses, reactions, realtime poll and WebSocket, Drive upload.
- VIP room routes and safety link-event routes.
- These still require per-resource membership, feature policy, or role checks where applicable.

### Admin-only routes

Admin-only checks are present for AI provider configuration and registry, quota policy, wallpaper management, policy draft/publish, UI configuration, chat/message moderation/access, self-awareness policy and user inspection, app config Save/Deploy, exports/Drive export, user list/activity, analytics/archive, Drive connect/status/disconnect, monitoring and audit.

### Rate-limit and quota classification

- Adaptive AI quota gate applies to the four AI POST routes when `ADAPTIVE_QUOTA_ENABLED=true`.
- User hard ceilings are 30 MAIN_AI, 16 CHAT_SUMMARIZE, 20 OTHER_TOOLS per Pakistan-local day; D1 feature-policy enablement is also checked.
- Provider request/token capacity is separately reserved through the Durable Object when providers are configured.
- Quota reservation failure is fail-closed (503); exhausted user quota returns 429.
- Admin unlock lockout is not a global rate limiter.
- No global per-IP/per-user throttling was found around public register/login, health, or general authenticated API routes.
- The `noAuthRoutes` array is declared but the visible auth call is still `auth(req,env,false)`; do not treat that array as proof of an unauthenticated route.

## CI status

For commit `89b4c03df2ee4c5beb65f5701ef1932b2330b289`:
- Android and Cloudflare Worker CI #327: completed, success.
- Phase 2 isolated Preview gates #128: completed, success.

These CI results do not replace the missing billing verification or the need for a safe runtime load test.

## Required blockers to clear before k6 ramp

1. Reconnect Cloudflare with **Billing Read** permission and rerun billable-usage, spend-policy, policy-activity, and current billing-period reads. Billing Write is not needed for inspection.
2. Confirm the existing Workers and Durable Objects policy thresholds/actions and current balances. Do not change them during this audit.
3. Decide an owner-approved test cost ceiling and whether account-wide interruption is acceptable. If not, use alert-only policies and a strict Preview-only test harness with conservative caps; this is not a hard guarantee against Cloudflare account charges.
4. Inspect the one existing Preview QuotaCoordinator object's storage and document its baseline before using it in tests. Do not delete/reset it as part of a test.
5. Add or verify request-level throttling/abuse protection for public login/register and non-AI API traffic before high-concurrency ramp.
6. Configure synthetic provider credentials only if provider-backed AI scenarios are required; the current Preview registry has zero providers.
7. Start with low-volume health/auth checks only after the above controls and baseline are confirmed. Ramp one stage at a time; stop on the approved latency/error thresholds, any 429/5xx anomaly, resource quota signal, or any environment-isolation uncertainty.

## Phase 4 disposition

**BLOCKED / INVESTIGATION IN PROGRESS.** No k6 traffic was generated. No D1 writes were performed in this audit. No billing settings were changed. Production remains untouched.


## Owner direction update — 2026-12-08

The project owner directed the team to stop pursuing Billing API access for this phase and cancel load-test stages that had not started. Accordingly:

- No further Billing API permission request or billing-read attempt is part of the Phase 4 execution path.
- No 10-minute steady load or staged 10→5,000 VU ramp will be started. These unstarted high-load tests are **WAIVED by owner direction**, not passed.
- No high-load performance certification is claimed. The measured p95/p99/error thresholds remain unverified.
- Existing read-only Preview audit, quota inspection, endpoint classification, and CI verification remain valid.
- This is a scope closure, not a performance-test pass. Any future load campaign requires a separately approved test scope and safety review.
- No Cloudflare token scopes, account billing settings, spend policies, Production Worker, Production D1, or Production data were modified or revoked by this update.

**Phase 4 disposition under revised scope: CLOSED — AUDIT COMPLETE; UNSTARTED LOAD TESTS WAIVED.** The original high-concurrency performance objective is explicitly not certified.
