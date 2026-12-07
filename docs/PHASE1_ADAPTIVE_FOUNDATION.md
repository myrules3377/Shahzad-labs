# Phase 1 — Adaptive foundation

## Scope
This phase adds an additive D1 schema foundation only. It does not change authentication, chat message delivery, Google Drive OAuth, Secret Room, existing Admin routes, or APK workflows.

## Migration ordering and safety
- The repository already contains `0014_secret_room_scheduling.sql`.
- Live D1 was initially observed with migrations through `0013`. The pre-existing `0014` was inspected: `vip_rooms.starts_at` and its index were absent, and the migration ledger entry was absent.
- The exact additive `0014_secret_room_scheduling.sql` change was then applied to live D1 and read-back verified: `starts_at` column, `idx_vip_rooms_start_expiry` index, and ledger entry are now present. Existing five Secret Rooms were preserved; the default start timestamp makes existing rooms immediately active.
- This phase adds `0015_adaptive_quota_foundation.sql`; it must not be applied ahead of `0014`.
- Apply future migrations only after checking each migration's ledger entry and actual schema. Never blindly replay an earlier migration.
- `0015` uses `CREATE TABLE IF NOT EXISTS`, indexes, and one migration-ledger insert. It does not alter or drop legacy tables.

## Data model
- `adaptive_daily_users`: unique, non-blocked active-user denominator per Pakistan-local day. Worker must derive `day_key` in `Asia/Karachi` and record only authenticated successful logins.
- `adaptive_user_usage`: daily per-user AI requests/tokens and web requests.
- `adaptive_provider_registry`: dynamic provider definitions. `encrypted_api_key` contains ciphertext only; encryption must use the existing Worker-only secret/encryption helper. Never return keys to clients or log them.
- `adaptive_provider_usage` and `adaptive_provider_health`: provider capacity, health, errors and cooldown metadata.
- `adaptive_quota_snapshots`: daily calculated capacity and per-user limit.
- `adaptive_answer_cache_metadata`: D1 metadata only; answer payloads belong in KV with bounded TTL.
- `adaptive_algorithm_events` and `adaptive_request_metrics`: privacy-minimized decision and aggregate performance telemetry.
- `chat_sync_jobs` and `chat_backup_metadata`: background encrypted Google Drive backup queue and verified file metadata. Do not store plaintext chat content in D1.
- `user_security_settings` and `security_events`: per-user review setting and safety decision records. Store policy codes, risk, action, message fingerprint and limited safe context only; do not persist harmful request instructions as a plaintext surveillance archive.

## Safety and concurrency invariants
- The safety filter is always enforced server-side and cannot be disabled by an Admin. Admin review mode changes event visibility/review workflow only; it never bypasses refusal policy.
- Admin access to E2EE chat remains limited by the existing client-side encryption contract. This schema does not create a server-side decryption bypass.
- Quota reservation and release must be atomic in the Durable Object coordinator; D1 remains the durable reporting ledger.
- One logical user request consumes at most one user AI quota reservation. Provider retries are counted separately against provider capacity.
- If no provider is enabled/available, route to web mode regardless of the minimum quota formula.
- Google Drive sync stores encrypted client-side message batches. Users must be informed that authorized Admins can access backed-up records only to the extent the existing encryption/key-sharing design permits.
- Background sync is opportunistic (WorkManager constraints); exact midnight/idle execution cannot be guaranteed by Android.

## Validation checklist
1. Parse migration with SQLite and execute against a disposable database with prerequisite `users` and `d1_migrations` tables.
2. Verify every table/index and foreign key.
3. Verify migration is idempotent by applying twice.
4. Scan staged files for credential-like literals and accidental tokens.
5. Run Worker syntax checks and existing Android CI/APK workflows.
6. Do not deploy Worker bindings, create KV/DO resources, or apply production D1 migrations until a later phase explicitly implements and verifies their consumers.
