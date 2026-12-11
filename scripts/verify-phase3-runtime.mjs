import assert from "node:assert/strict";
import { searchPublicWeb, sanitizeResearchQuery } from "../public-research.js";

const privateCases = [
  "My email is student@example.com, find this online",
  "My API key: sk-123456789012345678901234",
  "My CNIC is 12345-1234567-1"
];
for (const query of privateCases) assert.equal(sanitizeResearchQuery(query).blocked, true);

const sample = `
<div class="result">
  <a class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.org%2Farticle">Example Research Page</a>
  <a class="result__snippet">A useful public summary with facts and context.</a>
</div>
<div class="result">
  <a class="result__a" href="https://docs.example.net/guide">Documentation Guide</a>
  <a class="result__snippet">A second useful public summary.</a>
</div>
<div class="result">
  <a class="result__a" href="http://insecure.example.net/page">Insecure result must be rejected</a>
  <a class="result__snippet">This source uses plain HTTP.</a>
</div>
<div class="result">
  <a class="result__a" href="https://127.0.0.1/private">Private IP must be rejected</a>
  <a class="result__snippet">This source is not public.</a>
</div>`;

let calledUrl = "";
const result = await searchPublicWeb("public research topic", {
  fetchImpl: async (url, init) => {
    calledUrl = url;
    assert.equal(new URL(url).hostname, "html.duckduckgo.com");
    assert.equal(init.redirect, "error");
    return new Response(sample, { status: 200, headers: { "content-type": "text/html; charset=utf-8" } });
  }
});
assert.equal(new URL(calledUrl).searchParams.get("q"), "public research topic");
assert.equal(result.results.length, 2);
assert.equal(result.results[0].url, "https://example.org/article");
assert.equal(result.results[0].title, "Example Research Page");
assert.match(result.results[0].snippet, /useful public summary/);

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

// Cloudflare providers are attempted concurrently so one unavailable provider
// cannot serially consume the Android client's whole research timeout.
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
assert.deepEqual(providerOrder.sort(), ["ceramic", "exa", "linkup"]);
assert.equal(providerFallback.searchProvider, "Cloudflare Web Search (exa)");
assert.equal(providerFallback.providerAttempts.find(item => item.provider === "ceramic").status, "unavailable");

// If structured providers and DuckDuckGo fail, Bing RSS is the independent fallback.
const bingFallback = await searchPublicWeb("Pakistan", {
  fetchImpl: async url => {
    if (new URL(url).hostname === "html.duckduckgo.com") throw new Error("DDG unavailable");
    assert.equal(new URL(url).hostname, "www.bing.com");
    return new Response(
      "<rss><channel><item><title>Pakistan profile</title><link>https://example.pk/profile</link><description>Pakistan profile and country facts.</description></item></channel></rss>",
      { status: 200, headers: { "content-type": "application/rss+xml" } }
    );
  }
});
assert.equal(bingFallback.searchProvider, "Bing RSS");
assert.equal(bingFallback.results.length, 1);
assert.equal(bingFallback.results[0].url, "https://example.pk/profile");

const blocked = await searchPublicWeb("my password is secret123", {
  fetchImpl: async () => { throw new Error("must not make network request"); }
});
assert.equal(blocked.blockedForPrivacy, true);
assert.equal(blocked.results.length, 0);

const oversized = await searchPublicWeb("test", {
  fetchImpl: async () => new Response("too long", {
    status: 200, headers: { "content-type": "text/html", "content-length": "8" }
  }),
  maxBytes: 4
});
assert.equal(oversized.results.length, 0);
assert.equal(oversized.providerAttempts.find(item => item.provider === "duckduckgo-html").status, "response_too_large");

const unsupportedType = await searchPublicWeb("test", {
  fetchImpl: async () => new Response("{}", {
    status: 200, headers: { "content-type": "application/json" }
  })
});
assert.equal(unsupportedType.results.length, 0);
assert.equal(unsupportedType.providerAttempts.find(item => item.provider === "duckduckgo-html").status, "unsupported_content_type");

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
assert.match(publicHtmlSource, /www\.bing\.com\/search\?format=rss/);
assert.match(publicHtmlSource, /www\.bing\.com\/search\?format=rss/);
assert.match(publicHtmlSource, /overview key facts/);
assert.ok(publicHtmlSource.includes("selectedEvidenceDomains"));
assert.ok(publicHtmlSource.includes("preferredDomains.take(4)"));
assert.ok(publicHtmlSource.includes("PublicSourceRegistry.contains(target.host)"));
assert.match(publicHtmlSource, /take\(5000\)/);
assert.match(publicHtmlSource, /hasReadableSentence/);
assert.match(publicHtmlSource, /callTimeoutSeconds = 3/);
assert.match(publicHtmlSource, /discoveryBudgetNanos/);
assert.match(publicHtmlSource, /callTimeoutSeconds = 3/);
assert.match(publicHtmlSource, /callTimeoutSeconds = 6/);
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
assert.ok(publicHtmlSource.includes("searchQueries.take(bingQueryLimit)"));
assert.ok(publicHtmlSource.includes("val discoveryQueryLimit = if (candidates.isNotEmpty()) 6 else if (boundedTimeoutMs <= 12_000) 4 else 14"));
assert.ok(publicHtmlSource.includes("bingQueryLimit = if (sourceLimit <= AdvancedResearchPolicy.NORMAL_MAX_SOURCES) 1 else 2"));
assert.match(publicHtmlSource, /MAX_TOTAL_RESEARCH_SECONDS/);
assert.match(publicHtmlSource, /timeoutMs\.coerceIn\(1_000,/);
assert.match(publicHtmlSource, /additionalCandidates/);
assert.match(publicHtmlSource, /candidatesByHost/);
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

console.log(JSON.stringify({
  pass: true,
  privacyBlocked: privateCases.length + 1,
  validSources: result.results.length,
  blockedUnsafeSources: 2,
  boundedResponseAndContentType: "PASS",
  appBuilderCapabilityGate: "PASS"
}));
