# Phase 2 implementation status — adaptive quota and provider router

**Branch:** `feature/adaptive-quota-foundation`  
**Deployment state:** source-only preview; not deployed to the live Worker.  
**D1 state:** migrations `0015` and `0016` are not applied to production.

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
- A logical request tries at most three eligible providers in priority/health order. Failed provider reservations are released; successful provider attempts are committed separately.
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
- Android `HubApi` now exposes the registry/quota API methods. `GeminiClient` routes ordinary text through the gateway when configured and sends specialist tools/summaries to their category-specific routes. A gateway error explicitly marked as adaptive-quota-enforced never falls back to a local key; legacy-mode provider errors may use the previous local-key fallback only when the Worker explicitly marks it safe. Admin-disabled AI cannot be bypassed through local fallback. Network failures fail closed when the gateway is configured.

## Required Cloudflare configuration before activation

1. Apply `0015_adaptive_quota_foundation.sql` and then `0016_adaptive_quota_policy_controls.sql` to the same D1 database bound as `dp`.
2. Create and bind the SQLite-backed Durable Object namespace as `QUOTA_COORDINATOR`, exporting class name `QuotaCoordinator`.
3. Add Worker secret `AI_PROVIDER_ENCRYPTION_KEY` as exactly 32 bytes (hex or base64). Keep it out of GitHub and source files.
4. Set `ADAPTIVE_QUOTA_ENABLED=true` only after the D1 tables and Durable Object binding are read-back verified.
5. For OpenAI-compatible/custom providers, configure `PROVIDER_HOST_ALLOWLIST` as comma-separated exact hostnames. Gemini and Groq use their fixed provider hostnames.
6. Add provider entries through the Admin registry. Existing legacy provider keys are not automatically copied into the new registry.

## Known limitations / not production-complete yet

- Provider request reservations are atomic. Token usage is taken from upstream usage metadata when available; otherwise a conservative character-based estimate is used. Therefore token-cap accounting is approximate for providers that do not return usage metadata.
- Android attachment requests that carry raw attachment bytes still use the existing direct Gemini path because the current Worker AI endpoint accepts text prompts only. Those attachment calls are not covered by the new server-side quota router yet.
- Host allowlisting narrows custom-provider egress, but it is not a substitute for a network egress proxy with DNS-resolution/IP enforcement. Do not add untrusted custom hostnames to the allowlist.
- Specialist category selection currently comes from the authenticated app route and tool ID. A modified client can deliberately label a specialist request as ordinary chat; hard ceilings and shared provider capacity still apply, but strict adversarial category enforcement would require a server-side classifier/attested client policy.
- Tool routing maps summary IDs 3, 43, 79 and 91 to `CHAT_SUMMARIZE`; tone/language-style IDs 75, 76 and 85 to `MAIN_AI`; other specialist tool IDs to `OTHER_TOOLS`.
- The quota/router source harness was executed against the current Durable Object and endpoint-validator code: hard ceilings, equal share, concurrent reservation atomicity, special override OFF, idempotency, provider token reserve/commit/release, stale reservation expiry, and endpoint allowlisting all passed. Worker/DO/router JavaScript syntax compilation also passed. GitHub Actions currently shows no run for this branch commit, so Android Gradle compilation/unit tests are not yet verified.
- No production D1 migration, Durable Object namespace, Worker deployment, or APK release was performed by these commits.
- The final four-pass security/reliability/regression investigation is still pending.

## Regression protection

- The adaptive router is explicitly opt-in; legacy AI fallback remains active while the flag is unset/false.
- Login/session issuer, existing chat/message routes, Google Drive OAuth/storage, Secret Rooms and Admin legacy provider settings were not intentionally replaced.
- Automated Phase 2 tests cover category ceilings, equal-share limits, special-user override behavior, idempotency, concurrent reservations, provider token reservation/commit/release and endpoint allowlisting. Android compilation/unit tests and Worker syntax checks are wired into the branch CI workflow.
