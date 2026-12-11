# Shahzad premium — Web Research Requirements & Project Handoff

Last updated: 2026-12-11
Repository: `myrules3377/Shahzad-labs`
Branch: `fix/comprehensive-feature-reliability`

This file is the durable project handoff for the web-research requirements discussed in chat. Continue from this document if a conversation reaches its message limit. It does not replace persistent storage of the app's user chat messages.

## User requirements

1. Internet research must use live public website content. Do not silently substitute model memory or offline knowledge in Internet mode.
2. Understand each user's actual question and dynamically discover websites relevant to that exact topic. Do not rely only on a fixed topic-to-domain mapping.
3. Search engines and directories/resource hubs may be used to discover candidate websites. Initial discovery hubs to evaluate include:
   - Curlie
   - CORE
   - DOAJ
   - DOAB
   - OpenDOAR
   - BASE
   - OpenAlex
   - OER Commons
   - MERLOT
   - Pressbooks Directory
   - re3data
   - Zenodo
   - Figshare
   - Open Science Framework
4. A directory listing is a discovery lead, not proof that its linked website is useful. Open each candidate website independently and retrieve its actual page content.
5. If a website fails, is blocked by its robots policy, is inaccessible, is duplicate, or has no relevant readable information, skip it and try other candidates. Never count failed or irrelevant websites.
6. A unique website may count when its successfully retrieved page contains even one concise, genuinely relevant sentence. Include that evidence in the final synthesis with a source citation. Do not require a long article just to count a useful source.
7. Count unique websites/hosts, not multiple URLs from the same host.
8. Selected mode target:
   - Normal: 12 websites
   - Advanced: 24 websites
   - Pro: 50 websites
   - Advanced Pro: 100 websites
   - Custom: 200 websites
9. Keep discovering and replacing failed candidates while the bounded research session has time and candidate sources available. Do not stop early just because the question is simple.
10. Do not promise guaranteed completion: networks, search-provider limits, robots policies, rate limits, and the bounded research deadline can prevent reaching a target. If the target is not reached, show the real count and reason. Never fabricate source counts.
11. Final answer must synthesize retrieved website evidence into a useful question-specific summary, consolidate repeated facts, preserve disagreements/date context, and cite each supported claim using the actual retrieved sources.
12. The app's existing colours, theme, and visual identity must not be changed as part of this work.

## Current implementation notes

- `PublicHtmlSearch.kt` builds question-specific search angles, searches DuckDuckGo and Bing, and uses Wikipedia fallbacks.
- Directory/resource-hub domain searches have been added for the list above. Search results must still be opened and checked as independent pages.
- Minimum extracted page text was reduced from 80 to 30 characters so a short but relevant single-sentence page can be retained.
- `HybridResearchEngine.kt` reports whether the selected source target was reached.
- `MainActivity.kt` has a guard to avoid presenting an incomplete Internet-mode research result as a completed answer.
- `BrainAnswerPipeline.kt` creates a source-linked research summary from retrieved evidence.
- Research has a bounded maximum session time of 30 minutes. This is a safety/resource limit, not a guarantee that every tier can always be completed.

## Additional audit fixes in this revision

- The connected Worker /v1/research endpoint currently returns DuckDuckGo search-result snippets; those are now discovery leads only and are not counted as researched websites.
- Every connected result is passed into the direct reader as a candidate URL. It counts only after HTTPS/public-host checks, robots.txt permission, successful HTML retrieval, readable page extraction, and relevance validation.
- Candidate URLs are grouped by normalized host. If one result URL on a host fails, other candidate URLs for that same host are tried before the host is discarded. A host can still count only once.
- Final source identity is case-insensitive, strips a leading www., requires HTTPS, and counts one source per unique host.
- This does not guarantee every mode target can be reached; the existing 30-minute deadline and external site/provider availability still apply.

## Verification still required

- Add/update automated tests for directory discovery queries.
- Test short one-sentence evidence pages and ensure they are included and cited.
- Test replacement behavior when a candidate is unreachable, robots-disallowed, duplicate, irrelevant, or unreadable.
- Test all five mode targets and ensure the selected mode is passed from the UI to the research engine.
- Test that actual counts are shown and no incomplete target is falsely labelled complete.
- Run Android unit tests, build, and emulator verification after the latest commits.
- Verify actual APK artifact only after CI succeeds.

## Important distinction

This document permanently stores the project requirements and handoff in the Git repository. If the user meant that the app's actual chat messages should be permanently stored in the app/database, that is a separate feature and needs an explicit retention/sync design; do not assume this document implements chat-history storage.
