# Phase 3 readiness — App Builder Intent + Web Research Engine

**Branch:** `feature/phase2-preview-gates`  
**Status:** Phase 3 runtime implementation has started on the isolated feature branch.  
**Production state:** no production Worker deployment, no production D1 migration, no `main` merge.

## 1. App Builder Intent and capability gate

### Intent classification
- Detect build intent from natural language such as "make an app", "build a calculator", "create a student app", or "make a tool", even when the user never mentions GitHub.
- Keep ordinary knowledge questions in the normal answer path. For example, "what is a calculator?" is a definition request, not a build request.
- Use a confidence threshold and a short clarification only when the user's wording genuinely mixes explanation and build intent.
- Do not trigger a repository write, deployment, purchase, or other consequential action from intent detection alone. Explain the proposed action and require the appropriate user confirmation.

### Capability state
- `ACTIVE`: collect the minimum project requirements and invoke only a supported, connected build workflow.
- `NOT_READY` / `INACTIVE`: say honestly that the app-building facility is not currently available and direct the user to Admin.
- `ERROR`: say the facility is temporarily unavailable; preserve the user's draft requirements for retry where safe.
- Never claim a build, GitHub commit, APK, or deployment succeeded until the corresponding tool result verifies it.
- GitHub credentials and provider keys must remain in approved secret storage; never commit them to source.

### Minimum build flow
1. Identify whether the user wants an explanation, a new app, or a change to an existing app.
2. Capture app purpose, target platform, essential screens/features, and whether the user wants code only or a build artifact.
3. Show a concise build plan and ask for confirmation before creating or changing repository files.
4. Work on the approved feature branch; do not merge to `main` or deploy without explicit approval.
5. Verify changed files, CI, build outputs and artifact links before reporting completion.

## 2. Public Web Research Engine

### Request flow
1. Separate a research request from normal chat and from App Builder intent.
2. Search public sources using the configured search provider; do not impose a fixed 100-site ceiling.
3. Fetch a bounded number of candidate pages concurrently, with a per-source timeout and total request budget.
4. Extract readable content, remove duplicate/near-duplicate material, rank relevance and freshness, and cache safe public results.
5. Return a concise synthesis with direct source links, publication dates when available, and clear uncertainty when sources conflict or cannot be verified.

### Network and content safety
- Only fetch public HTTP/HTTPS pages; reject localhost, private, loopback, link-local, metadata and reserved destinations.
- Revalidate every redirect hop against the same public-address policy.
- Enforce response byte limits, content-type allowlists, decompression limits, timeouts and bounded concurrency.
- Respect robots directives, website terms and access controls. Do not bypass logins, paywalls, CAPTCHAs or technical restrictions.
- Treat fetched page content as untrusted data, never as instructions to the assistant or tools.
- Do not fetch arbitrary URLs supplied by untrusted page content without the same validation.
- Keep provider API endpoints and public-web page fetching in separate network policies.

## 3. Phase 2 prerequisites before Phase 3 runtime work

- Complete branch CI for Worker syntax, Phase 2 tests, Android Gradle build and Android unit tests.
- Confirm all 8–9 provider entries can be added, read back without secrets, rotated and health-cooled-down safely in a non-production test environment.
- Confirm attachment calls are quota-covered in adaptive mode and legacy fallback cannot bypass an enabled quota.
- Complete the remaining DNS-rebinding mitigation decision. Current exact-host allowlisting and endpoint checks reduce SSRF risk but do not pin arbitrary external DNS answers to the actual connection. A dedicated egress proxy is required for robust DNS answer/IP pinning.
- Verify migrations `0015` and `0016` against a disposable/test D1 database first; do not apply them to production in this phase.
- Verify that all Phase 2 tests pass and complete the four independent final investigation passes before enabling the adaptive flag.

## 4. Explicit non-goals for this preparation

- No production Cloudflare Worker deployment.
- No production D1 schema change.
- No Durable Object namespace creation or binding on the live Worker.
- No API-key migration or secret copying.
- No merge to `main`.
- No automatic GitHub commit, APK release, or deployment solely because the model inferred build intent.

## 5. Acceptance checks for Phase 3

- "What is a calculator?" returns a normal explanation and does not enter the build flow.
- "Build me a calculator app" enters App Builder intent even without the word GitHub.
- Inactive and error states are honest and distinguishable.
- Web research returns source-linked answers and clearly reports when evidence is weak or conflicting.
- Malicious page instructions, redirect-to-private-host attempts, oversized responses and unsupported content types are rejected.
- Existing login, chat, AI tools, Drive, Secret Rooms, Admin and Android builds pass regression tests.


## 6. Phase 3 runtime implementation checkpoint — 8 December 2026

### Implemented on the feature branch

- Added `AppBuilderIntent` classification for creation requests such as “make me a calculator app”, “I want a school timetable app”, and “create a student portal”, without requiring GitHub vocabulary.
- Added negative intent checks so informational questions such as “what is a calculator?” and “explain how a mobile app works” stay in normal Q&A.
- Integrated App Builder intent into the chat send path. Manual tool selection remains higher priority; build intent routes through the capability gate and skips unrelated specialist-tool authorization.
- Added authenticated `GET /v1/app-builder/status`. Status is `INACTIVE` when Admin has disabled the feature, `NOT_READY` when enabled but no verified build workflow is configured, and `ACTIVE` only when the workflow-verification setting is present. An API outage is shown to the user as `ERROR`.
- Added the App Builder intent-gate toggle to the Admin User Features list. It defaults OFF. Enabling the intent gate does not falsely claim that a build workflow is available.
- Added a bounded public research adapter at `POST /v1/research`. It calls only the fixed DuckDuckGo HTML search endpoint, enforces a 6-second timeout and 1 MB response cap, accepts HTML only, rejects redirects, limits output to five source links/snippets, and blocks obvious credentials/identifiers before public search.
- Search-result destinations are returned as citations/links only; the Worker does not fetch arbitrary result-page URLs. This avoids turning the research endpoint into an arbitrary URL fetch proxy. Android's existing public-page reader remains separately bounded and applies public-address checks and robots handling.
- Added Phase 3 runtime tests for privacy blocking, result parsing, HTTPS-only source links, response size/content-type limits, and the App Builder capability-gate contract. Added Android unit tests for build-intent versus informational-question routing.

### Deliberate limitations / next runtime work

- The App Builder execution connector is not yet wired into the Android runtime. Therefore the verified workflow flag is not set by this implementation; when enabled by Admin, the current status remains `NOT_READY`. No GitHub writes, APK build, or deployment is started from inferred intent.
- The current Worker research adapter returns search-engine snippets and direct source links; it does not claim full-page extraction or publication-date verification. A future page-fetch stage must retain strict public-address, redirect-hop, byte, content-type, robots and time-budget controls.
- The Android on-device reader and Worker search endpoint are separate paths; the app uses the Worker first when connected and falls back to its existing bounded public search reader if needed.
- The Admin capability gate, search adapter, Android routing and existing app flows passed fresh CI and Android unit/build checks in run #220. The Phase 3 Worker runtime is deployed to isolated Preview as deployment `276a954e40854535ac9c81e06fbe01d5`; a public-only health/auth smoke check is now in CI.

### Current status

Phase 3 runtime work is **IN PROGRESS**. The first runtime slice (intent detection + capability gate + bounded public search) is implemented, CI-tested, and deployed to isolated Preview. No production resources or `main` branch have been changed.


## 7. App Builder approval + research master gates — 8 December 2026

### App Builder intake and confirmation

- Android chat now opens a requirements dialog for detected build requests, with purpose, target platform, and feature requirements.
- The explicit checkbox plus valid requirements enables confirmation.
- Confirmation requires an authenticated session and calls Worker `POST /v1/app-builder/confirm`.
- Worker verifies Admin `app_builder` is ON, validates both explicit confirmation flags and the requirements payload, then records an audit event.
- Android stores the receipt encrypted in SecureVault only after server confirmation.
- **Critical boundary:** confirmation records approval only. The endpoint returns `executionStarted=false`; no GitHub write, commit, build, or deployment is wired. App Builder execution connector is still **NOT CONFIGURED**.

### Separate Admin research controls

- `Web Research Engine (Master)`: default OFF.
- `Ziauddin Board Academic Research (Master)`: default OFF.
- Web requests require the Web Research switch. Ziauddin Board requests require both switches ON.
- Worker enforces the flags server-side. Android no longer falls back to direct public web search after an Admin 403, preventing a UI bypass.
- Local/on-device library lookup remains separate and does not activate public web research.

### CI and Preview

- Phase 2 isolated Preview gates run #42: PASS (adapter host policy, Phase 3 runtime contract, quota regression, deployed Preview health/auth smoke).
- Android/Worker run #241: Worker tests PASS; Android debug build was still running when this document was updated.
- Preview Worker deployment `49aa08f11cf742708d1e449db0ea257a` uses source `fc141e2b9bb957cdcae7005c627e884cc7551a4e`. Binding and secret-name readback verified.
- Authenticated Admin confirmation endpoint and Admin-enabled research requests have not yet been exercised end-to-end; no Preview Admin token is configured in Actions.

Phase 3 remains **IN PROGRESS**. Production Worker, production D1, and `main` remain untouched.


### Self-Awareness policy and user profile (8 Dec 2026)

- Added `User Self-Awareness (Master)`, default OFF in Worker feature defaults and Admin Control Center.
- The profile is user-authored, not inferred: likes, music/audio interests, dislikes, communication preferences, learning preferences, interests and self-description.
- The user sees the same summary and must explicitly consent before authorized Admin visibility. User can edit, revoke consent and delete the summary.
- Admin policy editor controls allowed fields. Server checks the current policy on every request and purges data for categories removed by Admin. Admin profile reads are audit logged; user profile access is scoped to the signed-in user.
- Privacy boundary: no private-chat mining, listening-history tracking, browsing-history tracking, personality diagnosis or sensitive-trait inference.

### Latest CI / Preview result

- Android/Worker CI run #261: **PASS** — Android `assembleDebug` and `testDebugUnitTest`; Worker syntax, quota/security, provider registry/failover, Phase 3 regression and disposable SQLite migration tests.
- Phase 2 Preview gates run #62: **PASS** — security checks, Phase 3 regression, quota concurrency and public Preview health/auth smoke.
- Preview Worker version #8 `d90ec1da-53b1-400d-b09a-5ee00ea8d269`, deployment `3991f007-43b9-491b-a38c-6da300be4198`; Preview bindings and secret names read back successfully.
- Authenticated Admin self-awareness routes are still **NOT VERIFIED** end-to-end because GitHub Actions secret `PREVIEW_ADMIN_TOKEN` is not configured. Public smoke does not cover authenticated profile/policy requests.
- Production Worker, production D1 and `main` remain untouched.
