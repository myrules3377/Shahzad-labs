# Phase 3 readiness — App Builder Intent + Web Research Engine

**Branch:** `feature/adaptive-quota-foundation`  
**Status:** design and integration preparation only; Phase 3 runtime implementation has not started.  
**Production state:** no Worker deployment, no production D1 migration, no `main` merge.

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
