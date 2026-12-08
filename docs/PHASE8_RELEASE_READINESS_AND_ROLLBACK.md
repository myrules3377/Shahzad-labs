# Phase 8 — Release Readiness, Migration Impact & Rollback

Date: 2026-12-08
Branch: `feature/phase2-preview-gates`
Environment: isolated Preview only
Production disposition: **NO-GO**. No merge to `main`, Production Worker deployment, Production D1 migration, or Production data write is authorized.

## Current gate ledger

| Gate | Current evidence | Status |
|---|---|---|
| Android build and unit tests | GitHub Actions run #400 for commit `b0cb7c213530f30144ad3748aa4819b57def4bb3` — build, unit tests, and APK artifact upload passed | PASS |
| Worker syntax and source tests | Run #400 — Worker syntax, Phase 3 tests, Admin policy tests, disposable migration tests, Phase 5 contracts, retired-label scan, and Phase 7 checks passed | PASS |
| Migration compatibility | Disposable SQLite tests passed for migrations 0015–0017; Preview D1 migration 0017 applied and migration ledger verified | PASS (schema) |
| Security/privacy audit | Phase 7 source checks and repository retired-label scan passed in run #400 | PASS (static/source) |
| Authenticated smoke tests | Preview health, registration/login, valid token, invalid token, and normal-user Admin denial passed in run #400 after Preview Worker deployment | PASS (auth smoke only) |
| Preview health | Preview Worker version 10 deployed at 100% traffic; authenticated E2E health check returned PASS | PASS |
| Phase 5/6 new-route runtime tests | New channel leadership, Group Admin, privacy, and policy-rejection routes have not yet had a dedicated full synthetic runtime matrix | Pending |
| Rollback instructions | This document | Prepared, not rehearsed |
| Backup/restore strategy | Not verified; no restore rehearsal evidence | Blocked |
| 5,000-VU performance certification | Owner waived unstarted load tests under revised Phase 4 scope | Not certified |
| Rollback instructions | This document | Prepared, not rehearsed |
| Backup/restore strategy | Not verified; no restore rehearsal evidence | Blocked |
| 5,000-VU performance certification | Owner waived unstarted load tests under revised Phase 4 scope | Not certified |

Any critical pending or failed gate means NO-GO.

## Latest Preview deployment evidence

- Preview Worker: `shahzad-labs-phase2-preview`
- Version: `00a462e1-f1f2-44c8-9038-81e6ae0acc23` (version 10)
- Deployment: `269cf005-a942-42b6-b2a0-3f99f45982a8`, 100% traffic to version 10
- Source commit annotation: `b0cb7c213530f30144ad3748aa4819b57def4bb3`
- Preview D1: migration `0017_phase5_channel_group_governance.sql` is recorded in `d1_migrations`; all six governance tables and the two Mini Leader limit triggers were verified.
- Preview scheduled cleanup: daily at 03:00 UTC, to process expired membership leave audit records and existing expiry cleanup.
- Existing Preview users/chats/channels were not bulk-reset. The authenticated E2E disposable account was removed after the smoke test.

## Migration 0017 impact

Migration: `migrations/0017_phase5_channel_group_governance.sql`

Additive changes:
- Creates `channel_leadership` with Leader/Mini Leader role constraints and a two-Mini-Leader trigger.
- Creates `channel_settings` with member-ID visibility defaulting to HIDDEN.
- Adds `description` to existing `chat_metadata` using an additive column migration.
- Creates `group_admins`, `group_invite_links`, `membership_leave_audit`, and `security_audit_access`.
- Adds supporting indexes and the migration ledger entry.

Compatibility notes:
- Existing `channel_members.role` CHECK is not rebuilt or altered.
- Existing `chat_members` membership rows remain canonical.
- Existing Worker versions do not depend on the new tables; the new Worker routes require migration 0017 to be applied first.
- Apply the migration before deploying a Worker version that reads/writes these tables.
- Validate against a disposable SQLite database and a separately isolated Preview copy. Do not reset the existing Preview D1 or Durable Object data.
- The migration must be checked for duplicate column/table state before any manual re-application; D1 migrations are expected to run once through the migration ledger.

## Rollback procedure (Preview first)

1. Stop further Preview feature rollout and disable any release automation targeting the affected Preview Worker.
2. Record the currently deployed Preview Worker version ID, deployment ID, D1 migration ledger, and health response.
3. Re-deploy the last known-good Preview Worker version that predates the Phase 5 route changes.
4. Keep the additive 0017 schema in place during application rollback. The prior Worker does not require those tables, and retaining them avoids destructive data loss.
5. Verify Preview `/health`, authentication, chat list, message send/read, and channel post behavior against the rolled-back Worker.
6. Inspect Worker logs and D1 errors. Do not delete or reset the Preview Durable Object namespace.
7. If a schema rollback is later required, first create and verify a D1 backup/export and restore rehearsal. Only then prepare a separate reviewed migration; do not drop governance tables as an emergency first response.
8. Record the rollback commit, deployed Worker version, migration state, test evidence, and unresolved data effects.

## Backup and restore requirements before any Production GO

- Capture a consistent Production D1 backup/export and verify its integrity.
- Record the exact Production migration ledger and current Worker deployment/version.
- Restore the backup into a disposable D1 database and verify row counts and critical constraints.
- Rehearse rollback of the Worker to the recorded previous version.
- Confirm that the previous Worker remains compatible with the additive migration strategy.
- Document the expected recovery point and recovery time based on the rehearsal, not estimates.

## Production deployment gate

Production remains untouched until the user gives a separate, explicit final GO. After that GO, first verify backup/restore and rollback rehearsal evidence, then review the final migration impact, then deploy in a controlled sequence and verify health/auth/critical smoke tests. A CI PASS alone is not permission to deploy.
