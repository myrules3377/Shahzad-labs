# Phase 2 — Durable Object quota coordinator and dynamic provider router

## Scope and release gate
Phase 2 adds the atomic quota admission component and provider-routing contract. It is developed on `feature/adaptive-quota-foundation` only. It must not be deployed until the Cloudflare Durable Object binding and migration `0016` are configured and verified. No production D1 migration or Worker binding change is performed by this source commit.

## Quota policy (Pakistan-local day)
- `MAIN_AI`: hard ceiling 30 requests/user/day.
- `CHAT_SUMMARIZE`: hard ceiling 16 requests/user/day.
- `OTHER_TOOLS`: hard ceiling 20 requests/user/day.
- Dynamic equal share per category is `min(hard ceiling, floor(C / U))`, where C is the configured eligible provider request capacity and U is the count of distinct authenticated users active in `Asia/Karachi` on that day.
- A special-user quota-cap toggle is explicit and reversible. ON enforces the normal dynamic equal-share rule. OFF bypasses that user's equal-share cap and uses the configured per-category allowance, still bounded by the category hard ceiling and real provider capacity. Turning it back ON restores normal equal-share allocation. OFF never means unlimited.
- Provider request capacity is reserved separately from the user allowance. Provider retries must not consume another logical user request; provider attempts remain separately metered.
- The Durable Object is the atomic admission gate; D1 remains the reporting/audit ledger. The DO is addressed by the Pakistan-local day key so all reservations for a day share one serialization point.

## Durable Object binding
Export class `QuotaCoordinator` from the Worker entry point and bind it as `QUOTA_COORDINATOR`. Configure a SQLite-backed Durable Object namespace migration in Cloudflare before deploying the Worker. Keep this separate from the existing D1 migration process. Do not deploy until the binding name and class migration are read-back verified.

## Dynamic provider registry and routing
The existing `adaptive_provider_registry` is the source of truth for Gemini, Groq, OpenAI-compatible and custom adapters. API keys remain AES-GCM ciphertext using the Worker-only encryption key and are never returned to Android or Admin UI. Provider selection must:
1. Select enabled providers ordered by priority and health/cooldown.
2. Enforce HTTPS endpoints, reject credentials in URLs, localhost/private/metadata IP literals, and disable redirects.
3. Enforce per-attempt timeout of at most 4 seconds and a bounded overall retry budget.
4. Release failed provider reservations; record each provider attempt separately.
5. Count one logical user request once, regardless of provider failover.
6. Never log prompts, API keys, bearer tokens or raw provider errors.

The existing fixed Gemini/Groq/Cloudflare endpoint must remain as a compatibility fallback until the dynamic router is integrated and regression-tested. No existing chat behavior is replaced by this foundation commit.

## Admin and UI requirements retained for later phases
- Admin provider registry will use clearly separated horizontal section headings/cards; each provider gets its own section with model, endpoint, protocol, request/token capacities, priority, enable state, and masked key status.
- User list rows are clickable and open a dedicated per-user section. Feature/module settings are separate sections; colorful large cards are a presentation requirement, not a reason to alter existing data contracts.
- The seven-phase roadmap remains: (1) schema foundation; (2) quota coordinator/provider router; (3) search/web answer engine; (4) local-first encrypted chat backup; (5) Admin users, records, overrides and review workflows; (6) Android UI integration and regression; (7) full security/performance/release verification. Add Phase 8 only if cross-cutting rollout/observability requires it.

## Privacy, safety and records
- Existing client-side end-to-end encryption remains authoritative; do not add a server-side decryption bypass.
- Security Review Mode may expose policy flags and safe metadata to authorized reviewers; it cannot disable safety rules or turn the system into a plaintext archive of harmful instructions.
- Store minimal event codes, timestamps, user identifiers, message fingerprints and limited safe context. Any authority disclosure must follow applicable law and valid legal process; never promise automatic police reporting or unrestricted access.
- Users need clear notice, access controls, retention limits, deletion handling, and audit trails before chat backup/review is enabled.
- Background Google Drive backup remains opportunistic via Android WorkManager constraints; exact off-peak execution cannot be guaranteed.

## Validation still required before Phase 2 is complete
1. Unit-test category ceilings, equal-share boundaries, override ON/OFF, idempotency and release behavior.
2. Exercise concurrent reservations against a local Durable Object-compatible harness or Cloudflare preview namespace.
3. Test provider capacity exhaustion, failed provider release, timeout, fallback ordering, malformed provider records and SSRF/redirect rejection.
4. Scan all changed files for credential-like strings and ensure secrets are never returned.
5. Compare branch diff against Phase 1 and confirm existing auth/chat/Drive/Secret Room code is unchanged unless a separately reviewed integration commit is made.
6. Run the Android and Worker CI workflows. No release APK is claimed from this phase until Actions confirms a fresh build.

## Current implementation note
The implementation has since progressed beyond the initial foundation described above. See [PHASE2_IMPLEMENTATION_STATUS.md](./PHASE2_IMPLEMENTATION_STATUS.md) for the exact Worker/Android API integration, quota classification, activation prerequisites, known limitations and current verification state. The adaptive router remains opt-in and is not deployed.