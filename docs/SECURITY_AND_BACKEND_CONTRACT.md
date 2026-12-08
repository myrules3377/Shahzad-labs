# Shahzad premium — Cloudflare security and backend contract

## Active architecture

The Android client uses one shared HTTPS backend: the Cloudflare Worker in `worker.js`, with Cloudflare D1 bound as `DB`. Google Drive is accessed only through the Worker OAuth integration for private file storage. No Render service, Node.js server, or PostgreSQL backend is part of the active architecture.

## Authentication and authorization

- User sessions are signed by the Worker using `JWT_SECRET`.
- Administrator setup is protected by the one-time `ADMIN_SETUP_TOKEN`; the Admin Code is separately hashed in D1.
- Administrator identity is a distinct server-issued role and subject. Admin sessions cannot send chat messages or act as a user.
- User chat actions require authenticated membership in the relevant chat.

## Encrypted message compatibility

- Existing message envelopes without a version marker are interpreted as legacy version 1.
- The Worker preserves encrypted envelope contents and records a version marker for newly submitted or edited messages.
- Supported version markers are 1 and 2; this is version metadata compatibility, not a cryptographic algorithm upgrade.
- The platform's client-side encryption means Admin inspection endpoints can inspect metadata and ciphertext references only. They cannot decrypt user messages or attachments.

## Safety archive and audit

- User message deletion is a soft-delete and writes an archive record with a three-year expiry.
- Admin user-activity and archive inspection requests create D1 `audit_events` records.
- The scheduled Worker handler purges eligible archive records after expiry. A Cloudflare Cron Trigger must be configured for this handler to run.
- The migration `migrations/0002_safety_archive.sql` must be applied to the production D1 database before deploying the updated Worker.
- Attachment rows are not reliably linked to a specific message by the existing schema. Their exact per-message three-year purge is therefore not yet automated; do not claim complete attachment retention enforcement.

## App Issue reporting

- The `app_issue` feature flag is available in Admin configuration.
- Android displays the issue form when enabled.
- The Worker enforces the flag on `POST /v1/feedback` requests with category `app_issue`.

## Deployment and verification limits

- GitHub Actions validates Worker syntax and builds the Android app; it does not deploy Cloudflare resources.
- Rooted or modified devices may bypass some local security protections.
- Read-only Admin inspection does not override E2EE. User consent or user-reported content is required for plaintext moderation.
