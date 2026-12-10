# Shahzad premium — Comprehensive Bug-Fix & Implementation Checklist

**Target branch:** `fix/comprehensive-feature-reliability`  
**Baseline commit audited:** `372bd710c16a0020960ef43fa10909600a449799`  
**Rule:** Do not modify `main` or the production Worker as part of this work. Implement and verify on the target feature branch first.

This document is an implementation plan based on the code and test evidence reviewed at the baseline commit. A status of PARTIAL or NOT TESTED is not a claim that the feature is broken; it means the required end-to-end behavior has not yet been demonstrated.

## Status definitions

- **PASS** — behavior was demonstrated by a relevant test or runtime check.
- **FAIL** — a required behavior is missing or a test reproduces a defect.
- **PARTIAL** — some code or automated checks exist, but the complete user-facing behavior is not proven.
- **NOT TESTED** — there is not enough runtime evidence to make a claim.
- **BLOCKED** — verification requires unavailable credentials, a second account, device permission, or an external service.

## P0 — User-visible reliability and attachment handling

### 1. Camera capture
- **Baseline:** FAIL — gallery/file picker exists; direct in-app camera capture was not found in `app/src/main/java/com/shahzad/intelligentai/MainActivity.kt`.
- **Implement:** Add a camera capture action beside the existing image/gallery action. Prefer a URI-backed capture flow with a temporary output URI and correct lifecycle handling; use the existing app's storage/provider conventions if present. Do not expose private filesystem paths.
- **Files:** `app/src/main/java/com/shahzad/intelligentai/MainActivity.kt`; inspect `app/src/main/AndroidManifest.xml` and existing provider configuration before adding any manifest/provider entries.
- **Acceptance:** Camera action launches the system camera, successful capture appears as an attachment preview, cancellation leaves no stale attachment, retake replaces the old image, remove clears URI/bytes/MIME/preview state, rotation/process recreation does not crash, and permission denial is handled clearly.
- **Tests:** Add instrumentation coverage for launch/result/cancel/remove/retake and a manual real-device camera check. Do not require CAMERA permission if the chosen external camera contract does not need it.

### 2. Image and screenshot AI analysis
- **Baseline:** PARTIAL — image bytes are passed to `GeminiClient.ask` in provider-enabled paths; local algorithm mode and AUTO without a provider key explicitly cannot perform visual analysis.
- **Implement:** Centralize attachment validation and routing. Verify MIME type from content, byte-size limit, empty/corrupt image handling, image dimensions, provider capability, timeout, retry/fallback, and user-facing explanation when visual analysis is unavailable. Never claim an image was analyzed if it was only attached or its text metadata was read.
- **Files:** `MainActivity.kt`, `GeminiClient.kt`, relevant attachment/AI routing classes, and `GeminiClientTest.kt`.
- **Acceptance:** A real screenshot is sent as image bytes to a vision-capable configured provider; answer refers to visible content; unsupported provider/API-free mode returns an honest limitation; oversized/invalid files fail safely; no image data is silently dropped.
- **Tests:** Unit tests for MIME/size/validation/routing; instrumentation test for picker-to-preview-to-send; provider integration test only when a valid test key is available.

### 3. File attachments and document extraction
- **Baseline:** PARTIAL/PASS for code presence — OpenDocument selection and extraction paths exist for PDF/TXT/MD/DOCX, with a 15 MB limit noted in current code.
- **Implement/verify:** Test provider-opened URIs, revoked permissions, zero-byte files, unsupported formats, malformed PDF/DOCX, very large documents, Unicode/Urdu text, and repeated attachment replacement. Ensure streams close and work runs off the UI thread.
- **Files:** `MainActivity.kt`, attachment extraction helpers, `GeminiClient.kt`, relevant tests.
- **Acceptance:** Clear supported-format list, stable preview/name, safe failure message, no UI freeze, and no stale attachment sent after removal.

### 4. Chat modes and API-free behavior
- **Baseline:** PARTIAL — the existing emulator test proves only that Algorithm and Online AI mode selectors are visible/selectable. Local math/algorithm/research fallbacks exist, but this is not equivalent to full LLM reasoning.
- **Implement/verify:** Define a capability matrix for Online AI, AUTO, and Algorithm modes. Confirm API-free text answers, math solving, local tools, and public research work independently; confirm provider-only capabilities (vision, transcription, generative reasoning) are clearly labelled. Ensure simple general questions are not rejected by the smart router merely because intent is broad.
- **Files:** `ChatEngineModeSelector.kt`, `ApiKeyFreeFallbackPolicy.kt`, `LocalAlgorithmFallbackPolicy.kt`, `GeminiClient.kt`, `MainActivity.kt`; tests in `ApiKeyFreeFallbackPolicyTest.kt`, `LocalAlgorithmFallbackPolicyTest.kt`, `BrainAnswerPipelineApiFreeTest.kt`, `MathQuestionSolverTest.kt`, and `SmartToolRouterTest.kt`.
- **Acceptance:** No-provider mode answers supported basic questions and clearly identifies limits; no fake “unlimited” or “full AI” claim; provider errors do not masquerade as successful local answers; retry/fallback is bounded and does not duplicate messages.

## P1 — Voice, personalization, and language

### 5. Personal AI voice / text-to-speech
- **Baseline:** PARTIAL — Android TextToSpeech and per-message speech button code exist; automatic speaking and Roman Urdu pronunciation quality have not been verified.
- **Implement/verify:** Test initialization, language availability, unsupported-language fallback, pause/stop, repeated taps, navigation away, lifecycle cleanup, long messages, and accessibility. Decide explicitly whether auto-speak is a user setting; default it safely and persist the user's choice.
- **Files:** `MainActivity.kt`, voice-related classes (including `AdaptiveVoiceWallpaper.kt` only where relevant), and add focused voice tests.
- **Acceptance:** No overlapping speech, no speech after leaving the screen, visible state for speaking/stopped/unavailable, and no promise of Roman Urdu voice support unless the device TTS engine actually supports it.

### 6. Friendly response style and language preference
- **Baseline:** PARTIAL — response-style instructions and friendly wording exist, but live conversational quality is not verified.
- **Implement/verify:** Test respectful, clear responses across Roman Urdu, Urdu, and English; preserve user language preference; avoid repetitive praise, false certainty, or fabricated tool results. Keep factual answers and safety limits intact.
- **Files:** `MainActivity.kt`, `LanguageAndGrammarPolicy.kt`, `LanguageAndGrammarPolicyTest.kt`, prompt/response policy helpers.
- **Acceptance:** Language setting consistently affects new answers; errors are understandable; the assistant does not claim actions or integrations succeeded without evidence.

## P1 — Admin policies and account governance

### 7. Admin policy save, publish, and user delivery
- **Baseline:** PARTIAL — automated contract checks exist, but a real admin publishing a policy and a separate real user receiving/accepting it has not been demonstrated.
- **Implement/verify:** Trace the complete path: Admin edit → validation → authenticated save → persisted version → publish → user fetch/refresh → effective policy enforcement → consent/acknowledgement → audit event. Add server-side authorization checks; never trust a client-side admin flag alone.
- **Files:** `AdminControlCenter.kt`, `AdvanceChatPolicyScreen.kt`, `worker.js`, relevant migrations (including the existing admin/policy migration family), `scripts/verify-admin-config-deploy.mjs`, `scripts/verify-policy-consent-ui.mjs`, and add focused tests.
- **Acceptance:** Admin changes survive app restart; a second non-admin account receives the published version; unpublished drafts do not affect users; revoked/expired policies behave predictably; user consent is recorded; unauthorized users cannot publish or edit policy.
- **Blocked condition:** If a second test account or test environment is unavailable, report real delivery as BLOCKED/PARTIAL rather than PASS.

### 8. Admin configuration and tool access
- **Baseline:** PARTIAL — automated configuration/user-activation contract tests pass; real role-based runtime behavior needs end-to-end verification.
- **Implement/verify:** Test admin vs user permissions, tool enable/disable, per-user overrides, role changes, session expiry, logout/login, and stale cached configuration. Ensure disabled tools are blocked server-side as well as hidden in UI.
- **Files:** `AdminControlCenter.kt`, `worker.js`, tool registry/routing files, `scripts/verify-admin-agent-integrity.mjs`, `scripts/verify-admin-config-deploy.mjs`.
- **Acceptance:** UI and server enforcement agree; user cannot bypass policy by calling a route directly; changes propagate after refresh/re-auth as designed.

## P1 — Tool registry and real integrations

### 9. All registered tools (including the 104-tool registry)
- **Baseline:** PARTIAL — registry/routing integrity checks pass; this does not prove 104 live external integrations.
- **Implement/verify:** Generate a registry inventory with tool number/name, owning section, local/provider/server execution type, required key/permission, timeout, fallback, and test status. Check duplicates, gaps, unreachable routes, wrong section routing, missing handlers, and misleading UI labels.
- **Files:** tool registry/router source, `SmartToolRouterTest.kt`, `ToolRegistryCoverageTest.kt`, `worker.js`, and `scripts/verify-admin-agent-integrity.mjs`.
- **Acceptance:** Every registered tool has one documented execution path and at least one test appropriate to its type. Mark a tool “available” only if its real path is configured and verified; registry presence alone is not integration success.

### 10. Google Drive OAuth and file/message saving
- **Baseline:** OAuth diagnostics/isolation checks exist; a real Google account authorization and successful save/read round-trip is not established by those checks.
- **Implement/verify:** Test correct OAuth client type, redirect URI exact match, state/CSRF validation, expired/revoked refresh token, reconnect, scope minimization, account isolation, upload/download, duplicate handling, and error recovery. Do not log access/refresh tokens.
- **Files:** `worker.js`, Drive integration source, OAuth-related tests/scripts, relevant migration/config files.
- **Acceptance:** A test account can connect, upload a harmless test document, retrieve it, disconnect/reconnect, and confirm one user's files are not exposed to another. Mark BLOCKED if valid OAuth credentials are unavailable.

### 11. Public web research
- **Baseline:** Public research/privacy/source validation checks exist; live source freshness, source quality, and network-failure behavior require runtime testing.
- **Implement/verify:** Check source allowlist/robots rules, timeouts, redirects, SSRF protections, source attribution, stale pages, empty results, duplicate sources, and clear separation of sourced facts from model-generated explanation.
- **Files:** research engine and policy files, `AdvancedResearchPolicy.kt`, `PublicRobotsPolicy.kt`, `PublicResearchIntentTest.kt`, `worker.js`.
- **Acceptance:** Answers cite actual retrieved public sources where applicable; private/local network targets are blocked; no source is invented; offline/error state is explicit.

### 12. Media, audio, video, and translation
- **Baseline:** Some local media operations and provider-backed transcription paths exist; the complete media workflow is not proven end-to-end.
- **Implement/verify:** Test supported MIME types, 15 MB limits, audio API key missing/invalid, video URL validation, thumbnail extraction, audio extraction, transcription accuracy/error messaging, translation language selection, saved output access, and cleanup of temporary files.
- **Files:** `MainActivity.kt`, `MediaToolEngine.kt`, media tests, `GeminiClient.kt`.
- **Acceptance:** Each media tool has explicit input/output/size/key requirements and is tested independently; no fake success message when processing fails.

## P2 — Full app UI, navigation, accessibility, and lifecycle

### 13. Whole-app screen coverage
- **Baseline:** NOT TESTED — latest emulator report contains one instrumentation test for chat mode selection only.
- **Implement:** Add a screen/navigation inventory and instrumentation tests for cold start, login/signup, policy gate, Home, Chat, Personal AI, Admin, Admin AI, Settings, Library/Drive Library, Hub/community, tool sections, attachment preview, dialogs, and logout. Cover both Admin and normal User roles.
- **Files:** `app/src/androidTest/java/com/shahzad/intelligentai/ChatEngineModeSelectorInstrumentedTest.kt`; add focused test classes under `app/src/androidTest/java/com/shahzad/intelligentai/`; UI entry points primarily in `MainActivity.kt` and dedicated screen composables.
- **Acceptance:** Every primary destination opens, back navigation returns to the correct parent, no blank/crashed screen, and role-gated screens cannot be opened by a normal user.

### 14. UI layout, themes, and accessibility
- **Implement/verify:** Dark/light theme, small screen (including 360dp width), large text/font scaling, keyboard resize, scrolling, touch target size, contrast, content descriptions, loading/empty/error states, and long translations. Check dialogs and bottom navigation for clipping.
- **Files:** `MainActivity.kt`, dedicated screen composables, theme/resources, instrumentation tests.
- **Acceptance:** No clipped controls or unreadable text on supported device sizes; accessibility labels exist for icon-only actions; all buttons show disabled/loading state when appropriate.

### 15. Lifecycle, state, and offline/retry handling
- **Implement/verify:** Rotate/recreate activity during picker, upload, speech, network request, and navigation; background/foreground app; process death; duplicate taps; slow/no network; airplane mode; expired session; retry/backoff; cancellation.
- **Files:** `MainActivity.kt`, repositories/engines, `GeminiClient.kt`, session/network tests.
- **Acceptance:** No duplicate send, stale result written to the wrong screen, lost attachment state without explanation, infinite spinner, or unbounded retry loop.

## P2 — Security, privacy, and backend consistency

### 16. API keys, tokens, and local secure storage
- **Implement/verify:** Confirm secrets are stored only through the secure vault, never printed in logs, analytics, crash reports, UI diagnostics, or test artifacts. Verify masking, replacement, clear/remove, invalid-key status, and per-provider separation. Avoid committing real secrets.
- **Files:** `SecureVault.kt` (locate exact path in repository), `MainActivity.kt`, `GeminiClient.kt`, `worker.js`, security tests.
- **Acceptance:** UI shows only Active / Not Set / Error-style truthful states; secret values never reappear in plain text; clearing a key actually removes it.

### 17. Worker authorization, privacy, and data isolation
- **Baseline:** Automated security/SSRF/egress and policy contracts exist; runtime authorization and tenant isolation still need targeted end-to-end coverage.
- **Implement/verify:** Test missing/expired/forged token, user A vs user B, user vs admin, direct route calls bypassing UI, rate/quota limits, request size limits, CORS, and sensitive-data logging. Ensure server-side role checks and least privilege.
- **Files:** `worker.js`, migrations, `scripts/verify-preview-egress-policy.mjs`, security/authorization tests.
- **Acceptance:** Unauthorized requests fail closed; data never crosses accounts; secrets and private content are not written to logs.

### 18. Database and migration integrity
- **Implement/verify:** Apply migrations from a clean database and an existing database; test rollback/forward compatibility, duplicate migration protection, foreign keys/indexes, and D1-vs-SQLite behavior.
- **Files:** `migrations/`, migration verification scripts, `worker.js`.
- **Acceptance:** Fresh and upgraded test databases reach the same expected schema; no migration silently skipped or destructive without an explicit migration plan.

## P2 — Build, release, and warning cleanup

### 19. Android build and artifact integrity
- **Baseline:** Previous Android CI and emulator workflows passed, and an APK artifact was produced; current baseline commit must be rebuilt after changes.
- **Implement/verify:** Run unit tests, lint/static checks if configured, Android debug/release build, emulator boot/instrumentation, APK packaging, and artifact upload. Verify APK package ID and app label remain correct.
- **Files:** `.github/workflows/android-apk.yml`, `.github/workflows/android-ci.yml`, `.github/workflows/android-emulator-ui.yml`, `.github/workflows/android-worker-ci.yml`, Gradle files.
- **Acceptance:** All required jobs pass on the feature branch; APK artifact exists, is non-empty, and installs/launches in emulator; record exact run ID and commit SHA.

### 20. CI warnings and dependency health
- **Baseline:** Workflow action versions were modernized in the baseline commit; removal of all Node/Kotlin/Gradle warnings has not been verified from fresh logs.
- **Implement/verify:** Inspect fresh logs, distinguish actionable deprecations from upstream transitive dependency warnings, update only compatible dependencies/actions, and avoid broad risky upgrades.
- **Acceptance:** Each warning is either resolved or documented with owner/upstream cause; do not report “all warnings fixed” without log evidence.

## Required test matrix before marking the work complete

- **Unit:** attachment validation, API-free capability policy, AI routing/fallback, language policy, voice state, media helpers, tool registry, policy versioning/consent, authorization rules.
- **Instrumentation:** app launch, role-based navigation, camera/gallery attachment flow, chat mode selection, message send/error/retry, voice controls, Admin policy screens, Settings, Library, and screen-size/accessibility checks.
- **Worker/integration:** admin publish → separate user fetch/acknowledge; user isolation; Google Drive OAuth and file round-trip; provider image analysis; public research source retrieval; media/transcription path. Use test accounts and test credentials only.
- **Release:** Android build + emulator run + APK install/launch + artifact verification.

## Final reporting rules

For every item, record: **status, exact commit, test command/workflow, run URL, evidence, remaining limitation, and whether credentials/external accounts were available**.

Do not:
- mark registry presence as a working integration;
- mark a contract test as a real two-account end-to-end test;
- mark a build pass as proof that every screen works;
- claim image/audio/video analysis in API-free mode unless it was actually demonstrated;
- claim voice quality or automatic speech without device testing;
- merge to `main` or change the production Worker without explicit approval.

## Suggested implementation order

1. Camera and attachment state correctness.
2. Screenshot/image routing and API-free capability messaging.
3. Whole-app navigation/UI instrumentation coverage.
4. Voice lifecycle and language behavior.
5. Admin policy real two-account flow and server-side authorization.
6. Tool-by-tool integration inventory and high-priority integrations.
7. Google Drive, public research, and media end-to-end tests.
8. Security/privacy, migrations, offline/retry, and accessibility regression.
9. Fresh CI/emulator/release verification and artifact inspection.
