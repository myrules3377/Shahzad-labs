# Phase 8 — Release Readiness, Migration Impact & Rollback

Date: 2026-12-08
Branch: `feature/phase2-preview-gates`
Environment: isolated Preview only
Production disposition: **NO-GO**. No merge to `main`, Production Worker deployment, Production D1 migration, or Production data write is authorized.

## Current gate ledger

| Gate | Current evidence | Status |
|---|---|---|
| Android build and unit tests | GitHub Actions for the latest branch head still running at the time of this document | Pending |
| Worker syntax and source tests | Latest completed CI runs before current changes passed; re-run required for current head | Pending |
| Migration compatibility | Disposable SQLite checks cover migrations 0015–0017; latest migration edit requires a fresh CI pass | Pending |
| Security/privacy audit | Phase 7 source checks and retired-label scan added; current run pending | Pending |
| Authenticated smoke tests | Earlier Phase 3 Preview auth E2E passed; new Phase 5 routes are not yet deployed to Preview or runtime-tested | Partial |
| Preview health | Previously verified for the existing Preview deployment; current branch changes not deployed | Stale |
| Rollback instructions | This document | Prepared, not rehearsed |
| Backup/restore strategy | Not verified; no restore rehearsal evidence | Blocked |
| 5,000-VU performance certification | Owner waived unstarted load tests under revised Phase 4 scope | Not certified |

Any critical pending or failed gate means NO-GO.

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
