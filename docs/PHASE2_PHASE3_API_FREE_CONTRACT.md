# Phase 2 + Phase 3: API-free research contract

## Scope

The independent public-research and local answer fallback must not depend on a paid search provider, managed research endpoint, search API, or third-party translation API.

The normal optional AI-provider feature elsewhere in the app is a separate capability. This contract covers the research and API-off fallback path; it does not silently claim that the entire app can generate LLM-quality responses without a model.

## Phase 2 — public-page research

1. Plan up to four bounded query angles locally.
2. Select discovery seed domains from the expanded allowlist: user-supplied hosts plus the curated 500+ public-source directory.
3. Open only ordinary public HTTPS pages on the explicit PublicSourceRegistry allowlist.
4. Respect each host's robots policy and fail closed when robots policy cannot be checked.
5. Reject private, loopback, link-local, reserved, non-HTTPS, credential-bearing, or non-standard-port targets.
6. Treat homepages, internal links, RSS/Atom feeds, and sitemap entries as discovery leads only.
7. Count a source only after readable page content is fetched and relevance is established from the page title/body, not a search-result snippet.
8. Deduplicate by host and share one bounded wall-clock budget across query angles.
9. Never bypass login, access controls, bot blocks, or site restrictions. The direct crawler uses up to 50 relevant seed hosts per query angle, rotated across the curated directory.

## Phase 3 — local evidence answer engine

1. Screen user input for sensitive information before public retrieval.
2. Use only public-web-verified source records from registered HTTPS hosts.
3. Rank evidence with deterministic local lexical signals.
4. Cross-check wording across distinct hosts. This is a corroboration signal, not proof of truth.
5. Cite only pages that were actually retrieved.
6. If evidence is absent or insufficient, say research is incomplete instead of inventing an answer.
7. Do not claim semantic LLM reasoning, guaranteed truth, or unlimited access.

## Explicitly disabled in this path

- Managed research requests from HybridResearchEngine.
- Search-provider endpoints and paid search keys.
- MyMemory translation endpoint from the API-off fallback.
- Search-result snippets as final evidence.

## Operational limits

Direct websites can block or rate-limit crawlers, become unavailable, disallow crawling, or serve content that cannot be parsed. JavaScript-only pages may not be readable. The current app retrieval budget and source targets remain bounded; requested source counts are targets, not guarantees.

## Verification

The script scripts/verify-api-free-research.mjs checks the key source-level contracts. Android unit tests and the Android 15 instrumentation workflow must also pass before this work is considered build-verified.
