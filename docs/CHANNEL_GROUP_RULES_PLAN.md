# Channel & Group Rules — Final Product Planning Specification

Status: **FINALIZED FOR PLANNING ONLY.** This document records the approved product rules. It does not implement application code, database schema, API routes, UI, permissions, or production configuration.

## 1. Channel ownership and leadership

- The first user who creates a channel is its **Creator/Owner**.
- The Creator/Owner may appoint either **2 Leaders or 4 Leaders**. Exactly 3 Leaders is not an allowed configuration.
- Every Leader manages **2 Mini Leaders**.
- Therefore, a channel has either:
  - 2 Leaders and 4 Mini Leaders; or
  - 4 Leaders and 8 Mini Leaders.
- The hierarchy is:

  `Creator/Owner → 2 or 4 Leaders → 2 Mini Leaders per Leader`

- Each Leader is responsible for managing their own two Mini Leaders. The Creator/Owner remains the channel's top-level owner.
- Detailed permissions for appointing, replacing, removing, or transferring these roles must be specified and server-enforced during a later implementation design. UI hiding alone is never authorization.

## 2. Channel member ID visibility

Internal membership records and visible member-list presentation are separate.

### Creator/Owner's own channel

- **No member ID is displayed to anyone** in the Creator/Owner's own channel.
- This includes ordinary members, Leaders, Mini Leaders, and the Creator/Owner/admin themselves.
- Whenever a user joins, their ID is automatically saved in the channel's internal membership record.
- Hidden in the UI does not mean missing from the internal record. The record remains available only to authorized internal functions under the app's privacy and security controls.

### Channels created by other Owners

- Other channel Owners have an explicit **show/hide member IDs** choice for their own channel.
- The choice controls display only. It must not delete, suppress, or rewrite the internal membership records.
- The visibility setting is per-channel and must be persisted.
- The implementation must make the visibility state clear to the Owner and apply it consistently to the channel's member-list UI.

## 3. Groups and Group Admin

- **Group member IDs are displayed** in the group's member list.
- A Group has its own separate **Group Admin** role, with familiar WhatsApp-style separation between admins and ordinary members.
- A Group may have **one or multiple Group Admins**.
- Group Admin status is managed at the Group level. Channel Creator/Owner, Leader, or Mini Leader status does not automatically grant Group Admin rights.
- Group Admin rights do not automatically grant channel leadership or channel ownership.
- Group Admin appointment, removal, and exact moderation powers must be defined as Group-level permissions and enforced by the server when this feature is implemented.

## 4. Member leaving and security/audit records

- When a member leaves a channel or group, their **active membership** is removed, so they no longer appear as an active member and no longer retain active member permissions.
- A limited security/audit record may be retained for legitimate security, abuse investigation, and operational accountability.
- The retained record must be minimized: keep only the fields and duration necessary for the stated purpose, restrict access to authorized roles, and record/admin-audit access where appropriate.
- Audit retention must not be used as a way to keep the person as an active member or continue ordinary membership tracking after they leave.
- The exact retention period, permitted fields, deletion schedule, and access policy must be settled in the implementation/security design before coding.

## 5. Implementation and safety boundaries

- This is a **documentation-only planning update**. No application code, database schema, migrations, API routes, UI, role enforcement, or production settings are changed by this document.
- The rules above are the approved product behavior to use as the basis for a future implementation plan.
- Before implementation, write a separate permission matrix covering who can appoint/remove/replace Leaders, Mini Leaders, and Group Admins; ownership transfer; ID visibility changes; and audit access.
- All future work remains on `feature/phase2-preview-gates` unless separately authorized.
- Do not merge/copy to `main`, deploy the live production Worker `restless-star-1b06`, or write to production D1 `sp_dp` without explicit permission.
