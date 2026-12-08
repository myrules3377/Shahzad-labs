# Phase 5 — Server Permission Matrix and Data Design

Status: implementation design derived from the approved Phase 3–8 requirements.
Branch: `feature/phase2-preview-gates`
Environment: Preview only. No Production Worker/D1 operations.

## 1. Channel role matrix

| Action | Owner | Leader | Mini Leader | Member |
|---|---:|---:|---:|---:|
| Appoint/replace/remove Leaders | Yes | No | No | No |
| Transfer channel ownership | Yes | No | No | No |
| Appoint/remove own Mini Leaders | Yes | Own two only | No | No |
| Manage another Leader's Mini Leaders | Yes | No | No | No |
| Remove any Leader/Mini Leader | Yes | No | No | No |
| Read/publish channel posts | Per membership and feature policy | Per membership and feature policy | Per membership and feature policy | Per membership and feature policy |
| Change member-ID visibility in another Owner's channel | Own channel only | No | No | No |
| Read internal IDs in creator's own channel | No normal API access | No | No | No |

Owner authority is always highest. The Owner can remove any Leader or Mini Leader. A Leader can only appoint, replace, or remove Mini Leaders assigned to that Leader. All mutations must be checked by Worker code using current database state, not JWT role claims or UI state alone.

## 2. Leadership invariants

- A channel's persisted active Leader count must be exactly 2 or 4. Three is never a valid committed final state.
- Replacing a Leader must be atomic: deactivate/remove the old assignment and assign the replacement in one database batch/transaction.
- Removing one of four Leaders must be paired with a replacement or an explicit reduction to two in the same operation.
- Each Leader can have zero, one, or two Mini Leaders while replacement is pending; the maximum is two.
- A Mini Leader assignment belongs to exactly one Leader and one channel.
- Ownership transfer must atomically set the new Owner and demote the former Owner to ordinary Member.
- Concurrent role changes must use conditional updates/unique constraints so two Admin requests cannot create duplicate assignments or an invalid count.

## 3. Group role matrix

| Action | Group Admin | Ordinary member |
|---|---:|---:|
| Add/remove group members | Yes | No |
| Appoint/remove other Group Admins | Yes | No |
| Edit group name/photo/details | Yes | No |
| Moderate/delete group messages | Yes | No |
| Manage invite link | Yes | No |
| View group member IDs | Yes | Yes |
| Leave group | Yes | Yes |

The group creator is inserted as the first Group Admin when the group is created. Group Admin status is independent of all channel roles.

## 4. Member-ID response policy

- Channel member-list responses for the creator's own channel must omit all member IDs and user identifiers, including for the Owner and Admin callers.
- The same restriction applies to ordinary Owner/Admin APIs, exports, search results, analytics, and chat/community aggregate responses where those records identify channel membership.
- Only a dedicated backend security/audit operation may resolve the internal IDs for a documented security/abuse/leave investigation. It must authorize a narrowly scoped service/admin capability, record actor, purpose, target channel, timestamp, and request ID, and must not be exposed through ordinary UI APIs.
- In channels owned by other users, IDs are hidden by default. The channel Owner may toggle a per-channel display preference. This preference affects only the response/UI projection, never the underlying membership table.
- Group member IDs remain visible to all group members and Group Admins.

## 5. Leave and retention lifecycle

1. Authenticate the member and confirm active membership.
2. Remove active membership and associated role assignments immediately and atomically.
3. Insert a minimized leave audit record containing only internal user reference, channel/group reference, leave timestamp, and event type.
4. Restrict audit reads to the dedicated security/audit capability and record every read.
5. Delete leave audit records automatically after 90 days.
6. Do not retain message content, credentials, or unrelated profile fields in leave audit records.

## 6. Additive schema proposal

Do not alter the existing `channel_members.role` CHECK constraint in place. Use normalized additive tables so existing installations remain compatible:

- `channel_leadership`: channel, user, role (LEADER/MINI_LEADER), optional parent Leader, active state, timestamps; unique active role assignment per user/channel.
- `channel_settings`: channel-level member-ID visibility setting, default HIDDEN.
- `group_admins`: chat/group ID, user ID, appointed-by, timestamps; unique pair.
- `membership_leave_audit`: minimal user reference, channel/group reference, scope, event timestamp; expiry index for 90-day cleanup.
- `security_audit_access`: actor, purpose, channel/group, request ID, timestamp for restricted membership-ID access.
- Supporting indexes and foreign keys must match the repository's actual initial schema and cascade behavior before migration is authored.

The existing `channel_members` table remains the canonical active channel membership record. The existing `chat_members` table remains the canonical active group membership record. A leave removes the active row; the separate audit record is not an active membership.

## 7. Current-code risks identified for implementation

- `GET /v1/channels/:id/members` currently returns `userId` and `publicKey` to any channel member without owner-specific privacy projection.
- `GET /v1/chats` currently returns `memberIds` for every chat, so the group/channel response contract must be reviewed and split by chat type and visibility policy.
- Existing `channel_members.role` accepts only OWNER, ADMIN, SUBSCRIBER; leadership roles must not be inserted into that column.
- Existing group creation inserts creator and invitees into `chat_members`, but does not create a separate Group Admin record. Creator-first-admin behavior must be added atomically.
- Existing channel post publishing checks legacy OWNER/ADMIN membership roles; leadership roles do not automatically imply publishing rights unless separately approved.

## 8. Required tests before Phase 5 can pass

- Owner-only Leader appointment/removal/replacement and ownership transfer.
- Leader can manage only their own Mini Leaders; cannot affect another Leader's assignments.
- Exact 2-or-4 Leader invariant under concurrent requests; no persisted 3-Leader state.
- Mini Leader maximum two; temporary one allowed.
- Creator's channel IDs never appear in normal API responses, including Owner/Admin, exports, and aggregate chat responses.
- Other Owner channel IDs hidden by default and visible only after that Owner toggles.
- Group IDs visible to every group member; creator is first Group Admin.
- Group Admin powers and ordinary-member denials for each action.
- Leave immediately revokes membership and permissions; audit row contains only allowed fields; expiry cleanup deletes after 90 days.
- Unauthorized direct Worker requests are denied even if UI controls are manually invoked.
- Migration tested against disposable SQLite fixtures and isolated Preview clone only.


## Implementation record — Preview branch

Implemented on `feature/phase2-preview-gates`:

- Migration `0017_phase5_channel_group_governance.sql` adds leadership assignments, member-ID visibility, Group Admins, expiring/revocable invite tokens, minimized leave audit, and restricted audit-access logging schema.
- Existing `channel_members.role` CHECK was left unchanged.
- Worker channel routes enforce Owner-only Leader roster changes, exactly 2 or 4 saved Leaders, Leader-owned Mini Leader management, a maximum of two Mini Leaders per Leader, and Owner transfer with former Owner demotion.
- Worker group routes enforce Group Admin-only member/admin/detail/invite/message moderation operations. The group creator is inserted as the first Group Admin in the same D1 batch as group creation.
- Channel member IDs and channel-post author IDs are hidden from the channel Owner and hidden by default for other members. Owner visibility preference is per-channel. A separate recipient-key endpoint returns public keys without member IDs; the Android client wraps encrypted post keys by public-key fingerprint.
- Channel and group leave operations immediately remove active membership and create minimal 90-day audit rows. The Preview Worker has a daily 03:00 UTC scheduled cleanup for expired leave-audit rows.
- Android chat UI exposes role labels and management controls; group invite tokens can be created, revoked, and accepted in the app.
- Transient send failures remain Pending until the server confirms delivery; explicit non-transient server failures are shown as Failed.

Preview deployment evidence:
- Migration 0017 applied to the isolated Preview D1 and recorded in `d1_migrations`.
- Preview Worker version 10 deployed at 100% traffic, source commit `b0cb7c213530f30144ad3748aa4819b57def4bb3`.
- CI run #400 passed Worker source checks, disposable SQLite migration checks, Android build/unit tests, retired-label audit, Phase 7 source checks, and authenticated Preview smoke tests.

Still required before Phase 5 can be called complete:
- Dedicated authenticated runtime matrix for Leader/Mini Leader hierarchy, concurrency around the 2-or-4 roster invariant, Group Admin authorization, channel privacy, invite revocation races, and leave-audit behavior.
- Verify restricted security-audit access and 90-day cleanup in runtime.
- Verify group message moderation and group detail/invite flows with disposable synthetic accounts.
- Any runtime tests must use synthetic Preview accounts only and clean them up; do not use real student accounts or Production data.

Static/SQLite PASS is not a substitute for the pending authenticated runtime matrix.
