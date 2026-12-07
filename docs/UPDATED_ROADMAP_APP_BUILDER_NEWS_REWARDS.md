# Shahzad premium — Consolidated roadmap and new feature requirements

This document extends the seven-phase delivery plan on `feature/adaptive-quota-foundation`. It is planning/acceptance criteria, not a claim that the features are already implemented or live. Existing login, chat, media, Secret Room, Google Drive connection, Admin panel, and GitHub APK build remain protected regression-critical features.

## New Feature A — App / Calculator Builder Intent and capability-aware response

### Required behavior
- Detect a user's intent to create an app, calculator, utility, or similar software product even when the user never says "GitHub", "repository", "APK", or "build".
- Use intent classification plus conversation context; do not rely on a single keyword. Examples include "make me a calculator", "I want a school timetable app", "create an expense tracker", and "build an app for my shop".
- After detecting build intent, consult a server-side/Admin-controlled capability state:
  - `ACTIVE`: explain that Shahzad bhai has made an app-building facility available to users; gather the minimum project requirements and start the supported build workflow.
  - `NOT_READY` or `INACTIVE`: be transparent that app creation is not currently available because the feature is not ready/active, and advise the user to contact Admin. Do not pretend that a build was started.
  - `ERROR`: say the feature is temporarily unavailable and offer the Admin contact route.
- Do not require the user to mention GitHub. GitHub is an implementation detail and may be selected by the router after intent detection.
- Do not claim APK generation, deployment, or repository access unless the relevant integration is configured and its result is verified.
- General informational questions about apps or calculators should still receive a normal answer; do not force every mention of an app into a build workflow.

### Acceptance checks
1. App/calculator creation intent detected without any GitHub vocabulary.
2. ACTIVE state invokes only enabled build capabilities.
3. NOT_READY/INACTIVE and ERROR states return honest, clear messages and never fabricate success.
4. Ordinary questions such as "what is a calculator?" remain ordinary Q&A.
5. Existing general chat and SmartToolRouter fallback remain functional.

## New Feature B — Official App News channel

### Required behavior
- Add a dedicated in-app channel named exactly `App News`.
- Only authenticated Admin IDs with the explicit announcement permission may publish, edit, pin, or retract official announcements.
- Regular users can read announcements; subscription/notification preferences should be user-controlled.
- Each post stores a stable ID, author Admin ID, created/updated timestamps, content, optional attachment metadata, publication state, and audit event.
- Protect the channel against impersonation: show an official verified label only when the author is an authorized Admin.
- Support announcement history, pagination, unread state, and optional push notifications; do not make push notifications mandatory.
- Sanitize rendered text/links and validate uploaded media. Do not permit executable attachments.
- Keep App News distinct from private chats and Secret Rooms.

### Acceptance checks
1. Non-admin users cannot publish or modify App News.
2. Admin publish/edit/pin/retract actions are audited.
3. Users can mute notifications without losing access to the channel.
4. Existing chat, media, and Secret Room permissions are unchanged.

## New Feature C — 50 verified users × one hour reward and 24-hour spotlight

### Qualification rule
- A referring user qualifies after 50 distinct, legitimate users attributable to their referral have each accumulated at least 60 minutes of eligible foreground app use.
- Count only authenticated, distinct accounts and verified eligible sessions. Exclude background time, duplicate accounts/devices where reliably detectable, automated activity, suspicious bursts, and invalid referrals.
- Use privacy-minimized anti-abuse signals and a review/appeal path. Do not collect invasive device fingerprints.
- Show the referring user's progress and qualification status privately in the app.

### Group announcement and spotlight
- Before publishing, obtain the winner's explicit consent to share their display name and profile picture in the designated group. If consent is not granted, do not publish their identity/photo; offer a private reward confirmation instead.
- The 24-hour profile-picture spotlight is optional and must be shown only to users who opt in to seeing community spotlights. Provide a hide/mute control.
- Spotlight duration is exactly 24 hours from activation, then it expires automatically.
- The winner can withdraw spotlight consent; removal should take effect promptly. Keep only the minimum reward audit record required for fraud prevention and policy compliance.
- Do not pressure users to invite others, keep the app open, or use it continuously. Participation is voluntary and must not block ordinary app access.
- Clearly disclose eligibility rules, progress calculation, exclusions, and reward status. Do not promise a reward before verification is complete.

### Acceptance checks
1. 49 qualifying referrals does not qualify; 50 distinct qualifying referrals does.
2. Each referred user must independently meet the 60-minute eligible-use threshold.
3. Backgrounded time, duplicate accounts, and suspicious/automated sessions do not count.
4. Name/DP group post is blocked until winner consent is recorded.
5. Users who opt out of spotlight never see the picture; opted-in spotlight expires after 24 hours.
6. Revoked consent hides the identity/spotlight without deleting unrelated account data.

## Seven-phase delivery plan (updated)

### Phase 1 — Database and architecture foundation
- Adaptive quota schema, provider registry, usage metrics, sync metadata, security-event foundations.
- Preserve migration order and additive-only schema changes.
- Status: foundation files committed; migration 0015 is not yet applied to production.

### Phase 2 — Durable Object quota coordinator and Dynamic API Router
- Atomic user/provider reservations, Pakistan-local day accounting, equal-share quotas, category hard caps (Main AI 30, Summarize 16, Other tools 20), reversible per-user quota-cap ON/OFF.
- Dynamic Gemini, Groq, OpenAI-compatible, and custom provider adapters, bounded timeout/failover, encrypted API keys.
- Status: implementation foundation committed; Cloudflare binding, integration, deployment and full validation remain.

### Phase 3 — Intent routing, App Builder capability gate, and public web answer engine
- Add App/Calculator Builder intent detection even without GitHub keywords.
- Add capability states ACTIVE / NOT_READY / INACTIVE / ERROR and honest response behavior.
- Integrate app-build workflow only when configured; preserve ordinary Q&A fallback.
- Add public web search/fetch, safe source extraction, ranking, deduplication, source links, SSRF and redirect defenses, bounded timeouts and fetch budgets.
- Test ambiguous prompts and ensure general chat is not misrouted.

### Phase 4 — Local-first chat and encrypted Google Drive backup
- Keep encrypted local chat as primary storage.
- Opportunistic WorkManager sync under suitable network/battery/charging conditions and low-load windows; exact wall-clock scheduling is not guaranteed.
- Encrypt batches and attach user ID/display name metadata; maintain Pending/Syncing/Synced/Failed states.
- Respect user notice, access controls, retention and deletion policy.

### Phase 5 — Admin, users, records, App News, Security Review and rewards
- Admin user list and dedicated per-user detail section; account status, usage, quota controls, audit history and permitted record actions.
- Reversible special-user quota-cap toggle and configured category allowance.
- Official App News channel with Admin-only publishing permissions, history and user notification preferences.
- Security Review Mode for authorized, safety-preserving review of flagged metadata and legally appropriate records; it cannot disable safety controls or create unrestricted plaintext access to encrypted chats.
- Referral reward ledger, 50 × 60-minute qualification verification, anti-abuse checks, winner consent, group announcement and 24-hour opt-in spotlight.
- Apply data minimization, privacy notice, retention/deletion rules and applicable legal process.

### Phase 6 — Android UI and end-to-end integration
- Distinct sections per feature/module; clear horizontal headings and large, readable colorful cards.
- Clicking any User ID opens that user's dedicated Admin section.
- Add App News, App Builder status/messages, referral progress, consent settings and optional spotlight controls.
- Keep existing login, chat, media, Secret Room, Drive connection, Admin panel and GitHub APK build behavior intact.
- Section-wise loading to protect normal chat responsiveness.

### Phase 7 — Security, reliability, performance and release verification
- Four independent investigation passes, with fixes and retests for every discovered issue.
- Quota concurrency, provider failover, secret scanning, SSRF, Admin authorization, App News permissions, backup recovery, referral abuse, consent revocation and 24-hour expiry tests.
- Full regression of all existing features, fresh Worker/Android CI runs, release artifact verification.
- No release-ready claim until all required checks and fresh builds pass.

## Optional Phase 8 — Controlled rollout and observability
Add only if needed for staged rollout, feature flags, monitoring dashboards, quota tuning, referral/reward dispute handling, or safe rollback. This phase must not replace Phase 7 release gates.

## Global invariants
- Work only on the feature branch until explicitly approved; never merge to `main` without approval.
- Never commit API keys, OAuth secrets, refresh tokens, signing keys, or other credentials.
- Never store plaintext provider secrets in D1; never expose them to Android clients.
- Existing login, chat, media, Secret Room, Drive OAuth, Admin panel, and APK workflows are protected by regression tests.
- A planned feature is not an active feature until implementation, configuration, tests, and deployment are verified.
- Admin powers are permission-scoped and audited. Security Review Mode never disables platform safety.
- Personal identity/photo sharing and community spotlight require explicit user consent and opt-out.
