import assert from "node:assert/strict";
import { searchPublicWeb, searchPublicWebMany, sanitizeResearchQuery } from "../public-research.js";

const privateCases = [
  "My email is student@example.com, find this online",
  "My API key: sk-123456789012345678901234",
  "My CNIC is 12345-1234567-1",
  "Bearer eyJabcdefghijk.abcdefghijk.abcdefghijk",
  "Bearer eyJabcdefghijk.abcdefghijk.abcdefghij-"
];
for (const query of privateCases) assert.equal(sanitizeResearchQuery(query).blocked, true);

// Without a supported search binding, broad live search must fail honestly and quickly.
const noSearchBinding = await searchPublicWeb("public research topic", { fetchImpl: async () => { throw new Error("test provider failure"); } });
assert.equal(noSearchBinding.results.length, 0);
assert.equal(noSearchBinding.searchProvider, "none");
assert.equal(noSearchBinding.providerAttempts[0].status, "binding_unavailable");

// Cloudflare structured search is primary and must avoid HTML scraping when it succeeds.
let structuredFallbackCalled = false;
const structured = await searchPublicWeb("What is Science?", {
  aiBinding: {
    websearch: async ({ gatewayId, query, provider, limit }) => {
      assert.equal(gatewayId, "default");
      assert.equal(query, "What is Science?");
      assert.equal(provider, "ceramic");
      assert.equal(limit, 8);
      return new Response(JSON.stringify({ items: [{
        title: "Science overview",
        url: "https://science.example.org/overview",
        description: "Science is a systematic way to study the natural world."
      }] }), { status: 200, headers: { "content-type": "application/json" } });
    }
  },
  fetchImpl: async () => { structuredFallbackCalled = true; throw new Error("fallback should not run"); }
});
assert.equal(structured.searchProvider, "Cloudflare Web Search (ceramic)");
assert.equal(structured.results.length, 1);
assert.equal(structured.results[0].sourceType, "public-web-search-snippet");
assert.equal(structuredFallbackCalled, false);

// Providers fail over sequentially within one shared budget to avoid duplicate charges.
const providerOrder = [];
const providerFallback = await searchPublicWeb("Pakistan", {
  aiBinding: {
    websearch: async ({ provider }) => {
      providerOrder.push(provider);
      if (provider === "ceramic") throw new Error("provider unavailable");
      return new Response(JSON.stringify({ items: [{
        title: "Pakistan facts",
        url: "https://example.pk/facts",
        description: "Pakistan is a country in South Asia."
      }] }), { status: 200, headers: { "content-type": "application/json" } });
    }
  },
  fetchImpl: async () => { throw new Error("HTML fallback should not run"); }
});
assert.deepEqual(providerOrder, ["ceramic", "exa"]);
assert.equal(providerFallback.searchProvider, "Cloudflare Web Search (exa)");
assert.equal(providerFallback.providerAttempts.find(item => item.provider === "ceramic").status, "unavailable");
assert.equal(providerFallback.providerAttempts.find(item => item.provider === "exa").status, "success");

const blocked = await searchPublicWeb("my password is secret123", {
  fetchImpl: async () => { throw new Error("must not make network request"); }
});
assert.equal(blocked.blockedForPrivacy, true);
assert.equal(blocked.results.length, 0);

const unavailableProvider = await searchPublicWeb("Pakistan", {
  aiBinding: {
    websearch: async () => new Response("unavailable", { status: 503 })
  },
  fetchImpl: async () => new Response("unavailable", { status: 503 })
});
assert.equal(unavailableProvider.results.length, 0);
assert.equal(unavailableProvider.searchProvider, "none");
assert.ok(unavailableProvider.providerAttempts.some(item => item.status === "unavailable"));

// Provider attempts share one bounded timeout window rather than serially stacking.
const timeoutStartedAt = Date.now();
const timedOutProviders = await searchPublicWeb("Pakistan", {
  timeoutMs: 1000,
  aiBinding: { websearch: async () => new Promise(() => {}) },
  fetchImpl: async () => new Promise(() => {})
});
assert.equal(timedOutProviders.results.length, 0);
assert.ok(timedOutProviders.providerAttempts.filter(item => item.status !== "not_configured").every(item => item.status === "timeout"));
assert.ok(timedOutProviders.providerAttempts.some(item => item.provider === "brave" && item.status === "not_configured"));
assert.ok(Date.now() - timeoutStartedAt < 2500);

const workerSource = await (await import("node:fs/promises")).readFile(new URL("../worker.js", import.meta.url), "utf8");
assert.ok(workerSource.includes('path==="/v1/app-builder/confirm" && method==="POST"'));
assert.ok(workerSource.includes("if(b.confirmed!==true || b.userConfirmed!==true)"));
assert.ok(workerSource.includes("executionStarted:false"));
assert.match(workerSource, /path===\"\/v1\/research\" && method===\"POST\"/);
assert.match(workerSource, /path===\"\/v1\/app-builder\/status\" && method===\"GET\"/);
assert.match(workerSource, /executionStarted:false/);
assert.match(workerSource, /app_builder_workflow_verified/);
assert.match(workerSource, /featureDefaults\[name\]===true/);
assert.match(workerSource, /web_research:true/);
assert.match(workerSource, /ziauddin_academic_research:false/);
assert.match(workerSource, /await requireFeature\("web_research"\)/);
assert.match(workerSource, /await requireFeature\("ziauddin_academic_research"\)/);
assert.match(workerSource, /aiBinding:env\.AI/);
assert.match(workerSource, /gatewayId:"default"/);
const adminUi = await (await import("node:fs/promises")).readFile(
  new URL("../app/src/main/java/com/shahzad/intelligentai/AdminControlCenter.kt", import.meta.url), "utf8"
);
assert.match(adminUi, /Web Research Engine \(Master\)/);
assert.match(adminUi, /Ziauddin Board Academic Research \(Master\)/);
const hybridSource = await (await import("node:fs/promises")).readFile(
  new URL("../app/src/main/java/com/shahzad/intelligentai/HybridResearchEngine.kt", import.meta.url), "utf8"
);
assert.match(hybridSource, /val verifiedSources = ResearchSourceIdentity\.uniqueByHost/);
assert.doesNotMatch(hybridSource, /quickSummaryMode/);
assert.doesNotMatch(hybridSource, /Quick Normal mode used safe search-provider summaries/);
assert.match(hybridSource, /Full-page research target not reached/);
assert.match(hybridSource, /online = verifiedSources/);
assert.match(hybridSource, /PublicHtmlSearch\.search/);
assert.match(hybridSource, /if \(!allowOnlineSearch\) return/);
assert.match(hybridSource, /if \(!adminDisabledResearch\)/);
assert.match(hybridSource, /PublicWebClient\.canSearchPublicly\(cleanQuestion\)/);
assert.match(hybridSource, /Live research was not requested for this message/);
assert.match(hybridSource, /answer normally using model knowledge and any relevant local-library content/);
const answerPipelineSource = await (await import("node:fs/promises")).readFile(
  new URL("../app/src/main/java/com/shahzad/intelligentai/AnswerPipeline.kt", import.meta.url), "utf8"
);
assert.match(answerPipelineSource, /Research selection is explicit and applies only to the current message/);
assert.match(answerPipelineSource, /do not start or require web research/);
assert.ok(!answerPipelineSource.includes("answer safe parts without exposing private input"));
const brainAnswerSource = await (await import("node:fs/promises")).readFile(
  new URL("../app/src/main/java/com/shahzad/intelligentai/BrainAnswerPipeline.kt", import.meta.url), "utf8"
);
const answerOfflineStart = brainAnswerSource.indexOf("fun answerOffline(");
const answerFromSourcesStart = brainAnswerSource.indexOf("fun answerFromSources(");
const parseSourceStart = brainAnswerSource.indexOf("private fun parseSource(");
assert.ok(answerOfflineStart > 0 && answerFromSourcesStart > answerOfflineStart && parseSourceStart > answerFromSourcesStart);
assert.ok(!brainAnswerSource.slice(brainAnswerSource.indexOf("fun answer("), answerOfflineStart).includes("offlineKnowledgeFallback"));
assert.ok(!brainAnswerSource.slice(answerFromSourcesStart, parseSourceStart).includes("offlineKnowledgeFallback"));
assert.match(brainAnswerSource, /Selected websites ke mutabiq/);
assert.match(brainAnswerSource, /source\.sourceType == "public-web-verified"/);
assert.match(brainAnswerSource, /PublicSourceRegistry\.contains\(uri\.host\)/);
const publicHtmlSource = await (await import("node:fs/promises")).readFile(
  new URL("../app/src/main/java/com/shahzad/intelligentai/PublicHtmlSearch.kt", import.meta.url), "utf8"
);
assert.ok(publicHtmlSource.includes("https://en.wikipedia.org/wiki/$slug"));
assert.ok(publicHtmlSource.includes("directArticleUrl(query)"));
assert.ok(publicHtmlSource.includes("fetchCandidatePages"));
assert.ok(publicHtmlSource.includes("robotsAllows(target, robotsCache)"));
assert.match(publicHtmlSource, /take\(5000\)/);
assert.match(publicHtmlSource, /hasReadableSentence/);
assert.match(publicHtmlSource, /callTimeoutSeconds = 3/);
assert.match(publicHtmlSource, /callTimeoutSeconds = 6/);
assert.ok(!publicHtmlSource.includes("html.duckduckgo.com"));
assert.ok(!publicHtmlSource.includes("www.bing.com/search"));
assert.ok(!publicHtmlSource.includes("w/api.php"));
const publicResearchSource = await (await import("node:fs/promises")).readFile(
  new URL("../public-research.js", import.meta.url), "utf8"
);
assert.ok(!publicResearchSource.includes("html.duckduckgo.com"));
assert.ok(!publicResearchSource.includes("www.bing.com/search"));
assert.match(publicResearchSource, /api\.openalex\.org/);
assert.match(publicResearchSource, /api\.crossref\.org/);
const evidenceVerifierSource = await (await import("node:fs/promises")).readFile(
  new URL("../app/src/main/java/com/shahzad/intelligentai/ResearchEvidenceVerifier.kt", import.meta.url), "utf8"
);
assert.match(evidenceVerifierSource, /corroboratingSourceCount/);
assert.match(brainAnswerSource, /ResearchEvidenceVerifier\.corroboratingSourceCount/);
assert.match(brainAnswerSource, /TrustedPublicSources\.rank/);
const researchPolicySource = await (await import("node:fs/promises")).readFile(
  new URL("../app/src/main/java/com/shahzad/intelligentai/AdvancedResearchPolicy.kt", import.meta.url), "utf8"
);
assert.match(researchPolicySource, /NORMAL_MAX_SOURCES = 12/);
assert.match(researchPolicySource, /ADVANCED_MAX_SOURCES = 24/);
assert.match(researchPolicySource, /PRO_MAX_SOURCES = 50/);
assert.match(researchPolicySource, /ADVANCED_PRO_MAX_SOURCES = 100/);
assert.match(researchPolicySource, /CUSTOM_MAX_SOURCES = 200/);
assert.match(researchPolicySource, /MAX_TOTAL_RESEARCH_SECONDS = 22L/);
assert.match(researchPolicySource, /shortSubject/);
assert.match(researchPolicySource, /socialOnly/);

const mainActivitySource = await (await import("node:fs/promises")).readFile(
  new URL("../app/src/main/java/com/shahzad/intelligentai/MainActivity.kt", import.meta.url), "utf8"
);
assert.ok(mainActivitySource.includes("allowOnlineSearch = runResearchForThisPrompt"));
assert.ok(mainActivitySource.includes("researchRequested = true"));
assert.ok(mainActivitySource.includes("AdvancedResearchPolicy.shouldRunResearch"));
assert.ok(mainActivitySource.includes('Text("Internet • " + if (internetModeEnabled) "ON" else "OFF")'));
assert.ok(mainActivitySource.includes('Text("AI • " + if (aiModeEnabled) "ON" else "OFF")'));
assert.ok(mainActivitySource.includes("internetModeEnabled || explicitResearchModeForThisPrompt"));
assert.ok(mainActivitySource.includes("strictResearchTargetForThisPrompt"));
assert.ok(mainActivitySource.includes("if (!aiModeEnabled)"));
assert.ok(mainActivitySource.includes('Text("Internet • " + if (internetModeEnabled) "ON" else "OFF")'));
assert.ok(mainActivitySource.includes('Text("AI • " + if (aiModeEnabled) "ON" else "OFF")'));
assert.ok(mainActivitySource.includes("internetModeEnabled || explicitResearchModeForThisPrompt"));
assert.ok(mainActivitySource.includes("strictResearchTargetForThisPrompt"));
assert.ok(mainActivitySource.includes("if (!aiModeEnabled)"));
assert.ok(!mainActivitySource.includes("research.onlineSources.isEmpty() &&"));
assert.ok(mainActivitySource.includes("preferRetrievedSources = runResearchForThisPrompt"));
assert.equal((mainActivitySource.match(/preferRetrievedSources = runResearchForThisPrompt/g) ?? []).length, 2);
assert.ok(!mainActivitySource.includes("preferRetrievedSources = runResearchForThisPrompt && research.onlineSources.isNotEmpty()"));
assert.ok(mainActivitySource.includes("Selected-site research could not be completed"));
assert.ok(mainActivitySource.includes("AdvancedResearchPolicy.effectiveMode(requestedResearchMode, submittedPrompt)"));
assert.ok(mainActivitySource.includes("researchTargetIncomplete"));
assert.ok(!mainActivitySource.includes("I will not provide a partial answer"));
assert.ok(mainActivitySource.includes("Only readable pages from your selected websites count as evidence."));
assert.ok(!mainActivitySource.includes("FALLBACK MODE"));
assert.ok(!mainActivitySource.includes("BrainAnswerPipeline.answerOffline"));
assert.ok(mainActivitySource.includes("Live research target completed"));
assert.ok(mainActivitySource.includes("Live research incomplete"));
assert.ok(mainActivitySource.includes("12 websites"));
assert.ok(mainActivitySource.includes("BrainAnswerPipeline.answerFromSources"));
assert.ok(!mainActivitySource.includes("This answer is based on the AI model's knowledge, not live web research."));
assert.ok(mainActivitySource.includes('contentDescription = "Add attachment or research option"'));
assert.ok(mainActivitySource.includes("Add files, photos, camera or research options"));
assert.ok(mainActivitySource.includes("research.onlineSources.isEmpty()"));
const voiceStart = mainActivitySource.indexOf("private fun AgentVoiceInput(");
const voiceEnd = mainActivitySource.indexOf("\n@Composable", voiceStart);
const agentVoiceInputSource = mainActivitySource.slice(voiceStart, voiceEnd);
assert.ok(!agentVoiceInputSource.includes('else "Boys Favorite"'));
assert.ok(!agentVoiceInputSource.includes("height(116.dp)"));
const hubScreenSource = await (await import("node:fs/promises")).readFile(
  new URL("../app/src/main/java/com/shahzad/intelligentai/EncryptedHubScreen.kt", import.meta.url), "utf8"
);
assert.match(hubScreenSource, /captureHubLoadFailure/);
assert.match(hubScreenSource, /Backend connected; partial sync issue/);
assert.match(hubScreenSource, /Arrangement\.spacedBy\(messageSpacingDp, Alignment\.Bottom\)/);
assert.match(hubScreenSource, /HubApi\.messagesWithRetry/);

assert.match(hybridSource, /connectedCandidates = online/);
assert.match(hybridSource, /additionalCandidates = connectedCandidates\.map/);
assert.ok(hybridSource.includes("PublicHtmlSearch.search"));
assert.ok(hybridSource.includes("source.excerpt.take(1200)"));
assert.ok(publicHtmlSource.includes("candidatesByHost") && publicHtmlSource.includes("invokeAll"));
assert.ok(publicHtmlSource.includes("directArticleUrl(query)"));
assert.ok(publicHtmlSource.includes("suppliedDeadlineNanos"));
assert.ok(!publicHtmlSource.includes("html.duckduckgo.com"));
assert.ok(!publicHtmlSource.includes("www.bing.com/search"));
assert.ok(!publicHtmlSource.includes("w/api.php"));
assert.match(publicHtmlSource, /MAX_TOTAL_RESEARCH_SECONDS/);
assert.match(publicHtmlSource, /timeoutMs\.coerceIn\(1_000,/);
assert.match(publicHtmlSource, /additionalCandidates/);
assert.match(publicHtmlSource, /candidatesByHost/);
assert.match(publicHtmlSource, /discoverInternalLinks/);
assert.match(publicHtmlSource, /discoverFeedAndSitemapCandidates/);
assert.match(publicHtmlSource, /parseInternalLinks/);
assert.match(publicHtmlSource, /parseDiscoveryDocument/);
assert.match(publicHtmlSource, /url.port != -1 && url.port != 443/);
assert.match(workerSource, /BRAVE_SEARCH_API_KEY/);
assert.match(workerSource, /TAVILY_API_KEY/);
assert.match(workerSource, /EXA_API_KEY/);
assert.match(publicHtmlSource, /firstNotNullOfOrNull/);
assert.match(hybridSource, /public-web-search-snippet/);
assert.match(hybridSource, /public-web-verified/);
assert.match(hybridSource, /Search snippets were not used as evidence/);
assert.match(hybridSource, /ResearchSourceIdentity\.uniqueByHost/);
assert.ok(mainActivitySource.includes('"Advanced Pro" -> "100 websites"'));
assert.ok(mainActivitySource.includes('"Custom" -> "200 websites"'));

const appBuilderSource = await (await import("node:fs/promises")).readFile(
  new URL("../app/src/main/java/com/shahzad/intelligentai/MainActivity.kt", import.meta.url), "utf8"
);
assert.match(appBuilderSource, /Confirm plan \(no build action\)/);
assert.match(appBuilderSource, /app_builder_approved_plan_/);
assert.match(appBuilderSource, /GitHub write/i);

const selfAwarenessSource = await (await import("node:fs/promises")).readFile(
  new URL("../app/src/main/java/com/shahzad/intelligentai/SelfAwarenessCenter.kt", import.meta.url), "utf8"
);
assert.match(workerSource, /self_awareness:false/);
assert.match(workerSource, /path==="\/v1\/self-awareness" && method==="GET"/);
assert.match(workerSource, /if\(b\.consent!==true\)/);
assert.match(workerSource, /self_awareness_consent_revoked/);
assert.match(workerSource, /path==="\/v1\/admin\/self-awareness\/policy" && method==="PATCH"/);
assert.match(workerSource, /disallowed fields are purged/);
assert.match(workerSource, /admin_self_awareness_profile_viewed/);
assert.match(adminUi, /User Self-Awareness \(Master\)/);
assert.match(adminUi, /SELF-AWARENESS POLICY ENGINE/);
assert.match(adminUi, /USER SELF-AWARENESS • CONSENT-BASED SUMMARY/);
assert.match(selfAwarenessSource, /explicit consent/);
assert.match(selfAwarenessSource, /Revoke consent & delete my summary/);
assert.match(selfAwarenessSource, /private chat/i);
assert.match(appBuilderSource, /Self Awareness/);

// OpenAlex can discover scholarly pages without a paid API key.
let openAlexUrl = "";
const openAlexFallback = await searchPublicWeb("solar energy", {
  fetchImpl: async (url, init) => {
    openAlexUrl = url;
    assert.equal(init.headers["User-Agent"], "ShahzadPremiumResearch/1.0 (public research)");
    return new Response(JSON.stringify({ results: [{
      title: "Solar energy systems",
      primary_location: { landing_page_url: "https://www.nature.com/articles/solar-systems" },
      publication_date: "2025-04-01",
      abstract_inverted_index: {
        Solar: [0], energy: [1], systems: [2], convert: [3], sunlight: [4], into: [5], electricity: [6]
      }
    }] }), { status: 200, headers: { "content-type": "application/json" } });
  }
});
assert.equal(openAlexFallback.searchProvider, "openalex");
assert.equal(openAlexFallback.results.length, 1);
assert.match(openAlexUrl, /^https:\/\/api\.openalex\.org\/works/);
assert.match(openAlexFallback.results[0].snippet, /sunlight into electricity/);

// Crossref is a second keyless scholarly discovery route.
let crossrefUrl = "";
const crossrefFallback = await searchPublicWeb("climate research", {
  fetchImpl: async url => {
    crossrefUrl = url;
    return new Response(JSON.stringify({ message: { items: [{
      title: ["Climate research methods"],
      link: [{ "content-type": "text/html", URL: "https://www.nature.com/articles/climate-methods" }],
      abstract: "<p>Climate research examines long-term changes in the Earth's climate.</p>",
      published: { "date-parts": [[2024, 6, 1]] }
    }] } }), { status: 200, headers: { "content-type": "application/json" } });
  }
});
assert.equal(crossrefFallback.searchProvider, "crossref");
assert.equal(crossrefFallback.results.length, 1);
assert.match(crossrefUrl, /^https:\/\/api\.crossref\.org\/works/);
assert.match(crossrefFallback.results[0].snippet, /long-term changes/);

// Independent search works without the Cloudflare AI websearch binding.
let braveRequest = null;
const braveFallback = await searchPublicWeb("Pakistan", {
  searchApiKeys: { brave: "test-brave-secret" },
  fetchImpl: async (url, init) => {
    braveRequest = { url, init };
    return new Response(JSON.stringify({ web: { results: [{
      title: "Pakistan official overview",
      url: "https://www.example.org/pakistan",
      description: "Pakistan is a country in South Asia with a rich history."
    }] } }), { status: 200, headers: { "content-type": "application/json" } });
  }
});
assert.equal(braveFallback.searchProvider, "brave");
assert.equal(braveFallback.results.length, 1);
assert.equal(braveFallback.results[0].sourceType, "public-web-search-snippet");
assert.match(braveRequest.url, /^https:\/\/api\.search\.brave\.com\//);
assert.equal(braveRequest.init.headers["X-Subscription-Token"], "test-brave-secret");
assert.ok(!JSON.stringify(braveFallback).includes("test-brave-secret"));

// Tavily adapter normalizes its own result shape and keeps credentials out of output.
let tavilyRequest = null;
const tavilyFallback = await searchPublicWeb("climate research", {
  searchApiKeys: { tavily: "test-tavily-secret" },
  fetchImpl: async (url, init) => {
    tavilyRequest = { url, init };
    return new Response(JSON.stringify({ results: [{
      title: "Climate research overview",
      url: "https://www.example.org/climate",
      content: "Climate research examines long-term patterns in the Earth's climate."
    }] }), { status: 200, headers: { "content-type": "application/json" } });
  }
});
assert.equal(tavilyFallback.searchProvider, "tavily");
assert.equal(tavilyFallback.results.length, 1);
assert.match(tavilyRequest.url, /^https:\/\/api\.tavily\.com\//);
assert.equal(JSON.parse(tavilyRequest.init.body).api_key, "test-tavily-secret");
assert.ok(!JSON.stringify(tavilyFallback).includes("test-tavily-secret"));

// If the Cloudflare binding exists but every configured provider fails,
 // the independent provider still receives its reserved share of the same deadline.
const crossProviderFallback = await searchPublicWeb("Pakistan research", {
  timeoutMs: 3000,
  aiBinding: { websearch: async () => new Response("unavailable", { status: 503 }) },
  searchApiKeys: { brave: "test-brave-secret" },
  fetchImpl: async () => new Response(JSON.stringify({ web: { results: [{
    title: "Pakistan research overview",
    url: "https://www.example.org/pakistan-research",
    description: "Pakistan research resources describe geography, history and public institutions."
  }] } }), { status: 200, headers: { "content-type": "application/json" } })
});
assert.equal(crossProviderFallback.searchProvider, "brave");
assert.equal(crossProviderFallback.results.length, 1);
assert.ok(crossProviderFallback.providerAttempts.some(item => item.provider === "ceramic" && item.status === "unavailable"));
assert.ok(crossProviderFallback.providerAttempts.some(item => item.provider === "brave" && item.status === "success"));

// An unconfigured provider is reported honestly, without attempting a network call.
const noExternalKeys = await searchPublicWeb("Pakistan", { fetchImpl: async () => {
  throw new Error("No configured key should mean no request");
} });
assert.ok(noExternalKeys.providerAttempts.some(item => item.provider === "brave" && item.status === "not_configured"));
assert.ok(noExternalKeys.providerAttempts.some(item => item.provider === "tavily" && item.status === "not_configured"));
assert.ok(noExternalKeys.providerAttempts.some(item => item.provider === "exa" && item.status === "not_configured"));

console.log(JSON.stringify({
  pass: true,
  privacyBlocked: privateCases.length + 1,
  sourceValidation: "static assertions completed",
  blockedUnsafeSources: 2,
  boundedResponseAndContentType: "PASS",
  appBuilderCapabilityGate: "PASS"
}));


// Multi-angle research shares one budget, deduplicates pages, and caps the query plan.
const multiAngleQueries = ["What is Science?", "Science key concepts and examples", "Science authoritative explanations"];
const multiAngle = await searchPublicWebMany(multiAngleQueries, {
  timeoutMs: 6500,
  aiBinding: {
    websearch: async ({ query, provider }) => {
      assert.equal(provider, "ceramic");
      return new Response(JSON.stringify({ items: [{
        title: "Science overview",
        url: "https://science.example.org/overview?from=" + encodeURIComponent(query),
        description: "Science is a systematic way to study the natural world."
      }, {
        title: "Science evidence",
        url: "https://evidence.example.org/science",
        description: "Scientific evidence is gathered through observation and testing."
      }] }), { status: 200, headers: { "content-type": "application/json" } });
    }
  }
});
assert.equal(multiAngle.results.length, 2);
assert.equal(multiAngle.searchProvider, "Cloudflare Web Search (ceramic)");
assert.ok(multiAngle.providerAttempts.length >= 2);
