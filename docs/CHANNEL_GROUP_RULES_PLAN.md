# Channel & Group Rules — Product Planning Notes

Status: planning only. No application code, database schema, API, permissions, or production configuration is changed by this note.

## 1. Channel ownership and leadership

- The first user who creates a channel is its Creator/Owner.
- The Creator/Owner may appoint either **2 Leaders or 4 Leaders**. A configuration of 3 Leaders is not permitted.
- Each Leader may appoint **2 Mini Leaders**.
- The intended hierarchy is:

  `Creator/Owner → 2 or 4 Leaders → 2 Mini Leaders per Leader`

- The product must define whether the Owner can replace/remove Leaders and whether a Leader can replace/remove their two Mini Leaders before implementation.
- Role permissions must be explicit and server-enforced; UI hiding alone is not authorization.

## 2. Channel member ID visibility

Separate internal identity/membership records from what the channel UI displays.

### Creator/Owner's own channel
- Member IDs are hidden from the channel's visible member list for everyone, including the Owner, according to the requested default rule.
- When a new user joins, their ID is automatically recorded in the channel's internal membership data.
- “Automatically included” means the membership record is created; it does **not** mean the ID is displayed.

### Channels created by other Owners
- Each Owner can choose whether member IDs are displayed in their channel.
- The visibility choice controls presentation only; it must not delete or alter internal membership IDs.
- The setting should be explicit, persisted per channel, and have a safe default that does not expose IDs until selected.

## 3. Groups

- Group member IDs are visible in the group member list.
- Each group has a distinct **Group Admin** role, separate from Channel Creator/Owner, Channel Leader, and Mini Leader roles.
- Group Admin responsibilities and permissions should be defined independently, using familiar group-management behavior (e.g. WhatsApp-style admin/member separation).
- Channel roles must not automatically grant Group Admin privileges, and vice versa.

## 4. Decisions required before implementation

1. Confirm whether the Creator/Owner's own channel hides IDs from all viewers, including its Creator/Owner, or only from ordinary members.
2. Confirm whether the 2 Mini Leaders are per Leader (thus 4 or 8 total when there are 2 or 4 Leaders).
3. Define who can appoint/remove Leaders and Mini Leaders, transfer channel ownership, and change ID visibility.
4. Define whether Group Admin can be one person or multiple admins, and who can appoint them.
5. Define member privacy, consent, audit events, and behavior when a member leaves or is removed.

## 5. Implementation boundary

- Planning note only; do not implement routes, database migrations, UI, or role enforcement until the decisions above are confirmed.
- Keep all future work on `feature/phase2-preview-gates` until separately authorized.
- Do not merge/copy to `main`, deploy the production Worker `restless-star-1b06`, or write to production D1 `sp_dp` without explicit permission.
