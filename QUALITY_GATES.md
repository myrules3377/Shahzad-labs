# Shahzad premium — Zero-Tolerance Quality Gates

These rules are mandatory for every feature, bug fix, release candidate, and APK delivery.

## 1. No status-only claims
- A green CI step is not proof that a user-visible feature works.
- Report a feature as complete only when its real behavior has been exercised and the expected result has been inspected.
- Separate implementation, automated-test, emulator/UI, integration, and release-artifact evidence. Never combine repeated executions of the same check into multiple achievements.
- Never label an untested, skipped, mocked, placeholder, prompt-only, or partially wired capability as implemented.

## 2. Root-cause-first remediation
- For every failure, regression, performance issue, or incomplete feature, identify and record the underlying root cause before changing code.
- Fix the root cause, not merely the symptom or test assertion.
- Add a regression test that would fail before the fix and pass after it.
- Re-run the relevant focused test, then the full affected test suite and integration/emulator checks.
- If a root cause cannot be established, mark the item BLOCKED with the missing evidence; do not claim completion.

## 3. Completion standard
A feature is COMPLETE only when all applicable conditions are met:
1. Production implementation is connected to the actual UI and runtime path.
2. Expected success behavior is verified with a real test or controlled integration test.
3. Failure, offline, empty, permission-denied, and retry behavior are verified where applicable.
4. Security, privacy, input validation, and authorization checks are verified.
5. Regression tests are added and pass.
6. No placeholder, fake success, fabricated output, or misleading status remains.
7. The result is documented with evidence and known limitations.

If any applicable condition is missing, the feature remains INCOMPLETE and work continues.

## 4. Fast-app performance requirement
- Treat startup, first usable screen, chat interaction, navigation, and section/tool loading as performance-critical paths.
- Measure cold/warm startup, screen transition, chat first-response latency, main-thread stalls, memory use, and network-dependent delays on a documented device/emulator profile.
- Establish and maintain explicit budgets; compare against a recorded baseline and investigate every regression.
- Keep expensive work off the main thread, load section-specific tools lazily, avoid duplicate requests/work, and use bounded retries with backoff.
- Do not claim the app is fast without measurements. Report measured values, test environment, and any unmet budget.

## 5. Release / APK gate
Do not call a build release-ready or provide its APK as the completed deliverable until:
- Android build and unit tests succeed;
- required instrumentation/emulator tests succeed;
- security and integration checks succeed;
- performance checks have recorded results and no unresolved critical regression;
- APK/ZIP artifact upload succeeds;
- the exact artifact is downloaded or otherwise inspected and its package/build identity is verified.

A running workflow is not a completed build. An empty artifact list means no downloadable artifact has been verified.

## 6. Honest reporting format
For each feature report:
- **Status:** COMPLETE / INCOMPLETE / BLOCKED
- **Root cause:** actual cause, or explicitly "not established"
- **Implementation:** exact code path/change
- **Verification:** test name and observed result
- **Performance:** measured result and environment, where applicable
- **Remaining work:** concrete unresolved items

Never report "PASS" by itself as proof of feature completion. Never count the same check twice. Never hide a failed, skipped, unavailable, or unverified condition.

## 7. Scope and safety
- Work only on the authorized feature branch unless explicitly instructed otherwise.
- Do not change production services, secrets, or deployment settings without explicit authorization.
- Preserve existing security controls; never weaken SSRF, host allowlists, robots checks, authentication, authorization, or secret handling to make a test pass.
