# Shahzad premium — Public Web Research Requirements

Last updated: 2026-12-11
Repository: `myrules3377/Shahzad-labs`
Working branch: `feature/phase2-independent-research`

## User requirements

1. Internet mode must use live public website content. Never silently substitute model memory or offline knowledge.
2. Discover websites relevant to the exact question; do not rely only on a fixed topic-to-domain map.
3. Search providers and directories are discovery mechanisms only. A result snippet or directory listing is not evidence.
4. Open candidate pages and count a website only after HTTPS/public-host checks, robots policy, successful bounded retrieval, readable content, relevance validation and unique-host deduplication.
5. A short but genuinely relevant sentence may count when it is actually retrieved from the page.
6. Count unique website hosts, not URLs. If one URL fails, try other candidates on that host before discarding it.
7. Best-effort unique-host targets by selected mode:
   - Normal: 12
   - Advanced: 24
   - Pro: 50
   - Advanced Pro: 100
   - Custom: 200
8. Targets are goals, not guarantees. Report the actual verified count and why a target was missed.
9. Preserve source URLs, dates when available, and disagreements. Never invent sources or source counts.
10. Do not change the app's existing colours, theme, or visual identity as part of research-engine work.

## Current implementation

### Discovery providers

- Cloudflare Web Search binding remains a supported provider when available.
- Keyless scholarly discovery adapters are available for OpenAlex and Crossref.
- Independent configured general-web adapters are available for Brave Search, Tavily and Exa.
- Worker secrets are read server-side only:
  - `BRAVE_SEARCH_API_KEY`
  - `TAVILY_API_KEY`
  - `EXA_API_KEY`
- No provider key is returned to Android, included in search results, or written to logs.
- Provider calls are sequential and time-bounded to reduce duplicate charges. The primary Cloudflare binding and independent providers share one request deadline.
- If no provider is configured or all providers fail, the API returns an honest no-results status; it does not scrape unsupported search-result pages.

### Page retrieval and discovery

- Worker search results are discovery leads only.
- Android's `PublicHtmlSearch` retrieves and verifies candidate pages.
- HTTPS-only retrieval, public-IP DNS pinning, same-host redirects, response-size limits, timeouts, content-type checks, robots.txt rules and relevance checks are enforced.
- Candidate URLs are grouped by host; each host can count only once.
- Robots-declared sitemaps and conventional sitemap/RSS/Atom endpoints are supplementary discovery sources. Discovered links are still subject to host, robots, retrieval and relevance checks.
- Sitemap/feed entries are never counted as evidence by themselves.
- JavaScript-heavy pages may not expose readable content to the HTML reader. No access controls, paywalls, login gates or robots policies are bypassed.

### Research planning and synthesis

- The Android query planner creates a bounded multi-angle plan (maximum four queries).
- Worker aggregation uses one shared bounded budget, deduplicates result URLs and caps provider output.
- Android verifies actual page content before counting sources.
- Final synthesis cites retrieved source URLs and does not treat search snippets as evidence.
- Source ordering prioritizes curated public sources and question relevance. A conservative text-overlap check reports whether selected statements have similar wording in another independent source; this is not presented as proof of truth.
- Source ranking uses the curated trusted-source ranking and registered-host eligibility; registration alone is not an endorsement or proof of authority.

## Operational limits and honest status

- Current Android public-page retrieval deadline is 22 seconds per research request.
- The mode targets above may not be reachable within that budget, especially for Pro/Advanced Pro/Custom, slow sites, robots restrictions or unavailable providers.
- The app must display the actual verified count and must not mark a partial target as complete.
- Independent providers require their respective Worker secrets to be configured by the repository/Cloudflare operator. If a secret is absent, that provider is reported as not configured.
- No live provider key, provider billing account, or end-user device/network condition can be verified by source-code CI alone.

## Verification required before Phase 2 can be called complete

- Provider adapter tests (configured, missing key, timeout, HTTP failure, malformed/empty response and normalized results).
- RSS/Atom/sitemap parsing tests and robots-policy enforcement.
- Android unit tests for query planning, source identity, robots rules, candidate discovery and source-count reporting.
- Worker security tests for URL validation, redirects, response bounds, secret redaction and privacy blocking.
- End-to-end research quality checks with representative factual, comparison, current-events and Roman Urdu queries.
- CI build, Android unit tests and emulator tests on the exact final commit.
- Manual verification with real configured provider credentials and a representative device/network before production rollout.

## Deployment boundary

This branch is a development/verification branch. Do not merge it into `main`, deploy it to production, or change live Worker secrets without explicit owner authorization.
