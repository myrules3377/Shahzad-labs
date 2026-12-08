# Phases 3–8 Consolidated Execution Specification

Status: APPROVED REQUIREMENTS — IMPLEMENTATION GATED
Branch: `feature/phase2-preview-gates`
Environment: isolated Preview only
Production isolation: `main`, Worker `restless-star-1b06`, and D1 `sp_dp` must remain untouched until the user's final explicit GO.

## Global execution rules

- Do all source changes on `feature/phase2-preview-gates`.
- Use only the isolated Preview Worker and Preview D1.
- Never merge to `main`, deploy Production, write Production D1, or use production/student accounts before final explicit GO.
- Ask before proceeding if a material schema, security, retention, or edge-case ambiguity remains.
- A phase is complete only when its stated gates have evidence. Static assertions and CI alone do not prove authenticated runtime E2E.
- Do not expose the retired legacy chat-module label, option, route, or feature reference.
- After each phase report tests, CI, edge cases, blockers, and exact evidence.

## Phase 3 — Authenticated Preview E2E

1. Inspect existing authentication, session/token validation, account registration/login, role checks, and Preview bindings.
2. Create or verify a dedicated disposable synthetic Preview test account/flow. Never use real students or production accounts.
3. Verify actual Preview registration/login or seeded disposable account login, valid bearer-token access, missing/invalid/expired-token rejection, and unauthorized-role rejection.
4. Confirm all tests hit only the Preview Worker and Preview D1.
5. Remove disposable test data after the test and verify cleanup.
6. Gate: authenticated runtime checks PASS and disposable account cleanup is confirmed.

## Phase 4 — Preview load and capacity investigation

### Stages
Run staged tests, checking health, latency, errors, rate limits, D1 and Durable Object behavior after each stage:
10 → 50 → 100 → 250 → 500 → 1,000 → 2,500 → 5,000 virtual users.

Do not advance automatically through a stage when health or thresholds fail. The 5,000-VU steady period is 10 minutes, reached only after all ramp stages pass.

### Scenarios
Keep relevant flows separate: login/session validation, chat/message requests, rate limiting, QuotaCoordinator lock/contention behavior, Admin policy reads, and channel/group membership requests. Admin writes must use synthetic test data only.

### Thresholds and stop conditions
- p95 latency ≤ 1 second.
- p99 latency ≤ 2 seconds.
- HTTP error rate < 1%.
- Unexpected 5xx rate < 0.1%.
- Automatically stop on D1/DO quota warning, rate-limit instability, unexpected cost warning, or any sign of Preview/production isolation failure.
- No quota bypass and no production fallback.
- Gate: clean latency/error/quota behavior and recovery after load. Otherwise stop and investigate before Phase 5.

## Phase 5 — Channel leadership, membership privacy, and groups

### Channel hierarchy and authority
- Channel creator is Creator/Owner.
- Owner may configure exactly 2 or exactly 4 Leaders; a saved final configuration of 3 Leaders is forbidden.
- Only Owner may appoint, replace, or remove Leaders.
- Every Leader may manage only their own Mini Leaders, up to 2. A Leader cannot manage another Leader's Mini Leaders.
- Owner may remove any Leader or any Mini Leader.
- If a 4-Leader configuration loses one Leader, it cannot be saved as 3: Owner must appoint a replacement or change the final configuration to 2.
- A Leader may temporarily have 1 Mini Leader after the other leaves; maximum remains 2.
- Ownership transfer is supported. After transfer, former Owner becomes a normal member.

### Member ID visibility
- In the creator's own channel, member IDs are never returned by normal UI or normal Owner/Admin APIs, including to the Owner. Internal membership IDs remain stored.
- Only a restricted backend security/audit function may access those IDs for legitimate security/abuse/leave investigations; access must be authorized and logged.
- In channels owned by others, IDs are hidden by default. The channel Owner may change a persisted per-channel Show/Hide display setting. This never changes internal membership records.
- Group member IDs are visible to all group members, including ordinary members and Group Admins.

### Group Admin
- Group creator becomes the first Group Admin.
- Groups support one or more Group Admins.
- Group Admin powers: add/remove members; appoint/remove other Group Admins; change group name, photo, and details; moderate/delete messages; manage invite link.
- Group Admin is independent of channel roles; channel roles do not grant Group Admin, and Group Admin does not grant channel roles/ownership.

### Membership leave audit
- Remove active membership immediately on leave.
- Retain only minimal security/audit data needed for accountability: internal user reference, channel/group reference, leave timestamp, and leave event.
- Do not retain message content, secrets, or unnecessary personal data.
- Restrict and log access; automatically delete after 90 days.

### Required implementation design
Before implementation, write a permission matrix covering appoint/remove/replace, ownership transfer, visibility changes, group admin powers, audit access, and leave cleanup. Enforce all permissions in Worker APIs, not only in UI.

## Phase 6 — Android and Worker integration

- Integrate the channel/group features as clean tabs/sections inside the existing chat/community area.
- Clearly show the current user's role: Member, Leader, Mini Leader, Group Admin, or Owner.
- Offline/disconnected role actions remain Pending until server confirmation; never show local-only success. Retries must be safe and idempotent.
- Refresh tokens automatically only if the existing auth system securely supports it; otherwise prompt for clean re-login.
- Hide unauthorized controls in the UI and independently enforce every permission in Worker endpoints.
- Run Android build and unit tests, Worker tests, and migrations against a disposable SQLite database/isolated Preview copy only. Never run destructive migration tests against existing Preview data.

## Phase 7 — Security, privacy, and audit

- All sensitive master switches default OFF.
- Worker checks active policy on every protected request; UI state is not authorization.
- Normal users may read published policy and consent/reject only.
- Only authorized Admins may create, edit, publish, or delete policy.
- Publishing a changed policy requires renewed user consent.
- Purge data associated with removed policy, except mandatory security audit records retained under a valid security/legal purpose.
- Audit every Admin policy create/edit/publish/delete with Admin identity, action/change summary, and timestamps.
- Audit UI, source, Android resources, Worker responses, docs, and configuration to ensure the forbidden legacy feature name does not appear anywhere.

## Phase 8 — Release readiness

Required gates:
- Android build PASS.
- Worker tests PASS.
- Migration compatibility PASS.
- Security/privacy audit PASS.
- Authenticated smoke tests PASS.
- Preview health verified.
- Rollback instructions and migration impact report ready.
- Backup/restore strategy verified and rollback rehearsal evidence available before production deployment.

Any critical failure means NO-GO. Phase 8 may prepare release materials but must not merge to `main`, modify Production Worker, or write Production D1 without the user's final explicit GO. After GO, perform backup/restore and rollback verification first, then controlled deployment and live health/auth/critical smoke checks.
