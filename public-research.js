import { buildStudentSearchQuery } from "./student-source-catalog.js";

const MAX_QUERY_LENGTH = 500;

export function sanitizeResearchQuery(raw) {
  const query = String(raw || "").replace(/\s+/g, " ").trim().slice(0, MAX_QUERY_LENGTH);
  if (!query) return { query: "", blocked: false };
  const sensitive = [
    /[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}/i,
    /\b(password|passcode|pin|api[_ -]?key|access[_ -]?token|refresh[_ -]?token|client[_ -]?secret|private[_ -]?key|authorization)\b\s*(?:is|=|:|：)\s*\S+/i,
    /\b(my\s+)?(phone(?:\s+number)?|mobile(?:\s+number)?|home\s+address|email(?:\s+address)?|cnic|national\s+id|passport(?:\s+number)?)\b\s*(?:is|=|:|：)\s*[^\n,;]{3,}/i,
    /\b(cnic|national\s+id|passport|account\s+number|card\s+number)\b\s*(?:is|=|:|#)?\s*[A-Z0-9-]{6,}/i,
    /\b(?:gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|AIza[0-9A-Za-z_-]{25,}|sk-[A-Za-z0-9_-]{20,})/,
    /\beyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}/
  ];
  return { query, blocked: sensitive.some(pattern => pattern.test(query)) };
}

function decodeEntities(value) {
  return String(value || "")
    .replace(/&amp;/gi, "&").replace(/&quot;/gi, '"').replace(/&#39;|&apos;/gi, "'")
    .replace(/&lt;/gi, "<").replace(/&gt;/gi, ">")
    .replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Number(n)))
    .replace(/&#x([0-9a-f]+);/gi, (_, n) => String.fromCodePoint(parseInt(n, 16)));
}

function cleanText(value, limit) {
  return decodeEntities(String(value || "").replace(/<[^>]*>/g, " "))
    .replace(/\s+/g, " ").trim().slice(0, limit);
}

function safeSourceUrl(raw) {
  try {
    const url = new URL(raw);
    const host = url.hostname.toLowerCase().replace(/^\[|\]$/g, "");
    if (url.protocol !== "https:" || url.username || url.password || url.port && url.port !== "443" ||
        host === "localhost" || host.endsWith(".localhost") || host.endsWith(".local") ||
        host.endsWith(".internal") || host.endsWith(".test") || host.endsWith(".invalid") ||
        host.endsWith(".example") || host.endsWith(".lan") || host.endsWith(".home") ||
        host.includes(":") || /^\d+(?:\.\d+){0,3}$/.test(host) ||
        !host.includes(".") || host.startsWith(".") || host.endsWith(".")) return null;
    url.hash = "";
    return url.toString();
  } catch {
    return null;
  }
}

function reconstructOpenAlexAbstract(index) {
  if (!index || typeof index !== "object") return "";
  const words = [];
  for (const [word, positions] of Object.entries(index)) {
    if (!Array.isArray(positions)) continue;
    for (const position of positions) {
      if (Number.isSafeInteger(position) && position >= 0 && position < 20000) words[position] = word;
    }
  }
  return words.filter(Boolean).join(" ").slice(0, 4000);
}

function structuredResults(items, maxResults) {
  if (!Array.isArray(items)) return [];
  const seen = new Set();
  return items.slice(0, Math.min(10, maxResults)).map(item => {
    const url = safeSourceUrl(item?.url || "");
    const title = cleanText(item?.title || "", 180);
    const snippet = cleanText(item?.description || item?.snippet || "", 1600);
    if (!url || !title || !snippet) return null;
    const key = new URL(url).origin + new URL(url).pathname;
    if (seen.has(key)) return null;
    seen.add(key);
    return {
      title, url, snippet, extract: "",
      publishedAt: item?.lastModified || item?.publishedAt || null,
      sourceType: "public-web-search-snippet"
    };
  }).filter(Boolean);
}

async function bounded(promise, timeoutMs) {
  let timer;
  try {
    return await Promise.race([
      promise,
      new Promise((_, reject) => {
        timer = setTimeout(() => reject(new Error("RESEARCH_PROVIDER_TIMEOUT")), timeoutMs);
      })
    ]);
  } finally {
    clearTimeout(timer);
  }
}

export async function searchPublicWeb(rawQuery, options = {}) {
  const safe = sanitizeResearchQuery(rawQuery);
  if (!safe.query) throw new Error("RESEARCH_QUERY_REQUIRED");
  if (safe.blocked) return {
    results: [], blockedForPrivacy: true, searchProvider: "none",
    providerAttempts: [], fetchedAt: new Date().toISOString()
  };

  const researchPlan = buildStudentSearchQuery(safe.query);
  const maxResults = Math.min(8, Math.max(1, Number(options.maxResults) || 8));
  const timeoutMs = Math.min(12000, Math.max(1000, Number(options.timeoutMs) || 9000));
  const providerAttempts = [];
  const overallDeadline = Date.now() + timeoutMs;
  const cloudflareDeadline = Date.now() + Math.max(250, Math.floor(timeoutMs * 0.5));
  const aiBinding = options.aiBinding;
  const providers = Array.isArray(options.providers) ? options.providers : ["ceramic", "exa", "linkup"];

  // Use bounded sequential failover: once one provider succeeds, stop immediately.
  // Parallel calls could charge several providers for the same user question.
  if (aiBinding && typeof aiBinding.websearch === "function") {
    const providerDeadline = cloudflareDeadline;
    for (let index = 0; index < providers.length; index++) {
      const provider = providers[index];
      const remainingMs = providerDeadline - Date.now();
      if (remainingMs <= 0) break;
      const providersLeft = providers.length - index;
      const providerWindowMs = Math.max(250, Math.min(2200, Math.floor(remainingMs / providersLeft)));
      try {
        const response = await bounded(
          aiBinding.websearch({
            gatewayId: String(options.gatewayId || "default"),
            query: researchPlan.query,
            provider,
            limit: maxResults
          }),
          providerWindowMs
        );
        if (!response || response.ok === false) throw new Error("RESEARCH_PROVIDER_UNAVAILABLE");
        const payload = await response.json();
        const results = structuredResults(payload?.items, maxResults);
        providerAttempts.push({ provider, status: results.length ? "success" : "empty" });
        if (results.length) return {
          results, blockedForPrivacy: false,
          searchProvider: "Cloudflare Web Search (" + provider + ")",
          researchCategory: researchPlan.category,
          trustedSourceDomains: researchPlan.domains,
          providerAttempts,
          fallbackUsed: false,
          fetchedAt: new Date().toISOString()
        };
      } catch (error) {
        const message = String(error?.message || "");
        const status = message === "RESEARCH_PROVIDER_TIMEOUT" ? "timeout" :
          /unsupported_runtime/i.test(message) ? "unsupported_runtime" : "unavailable";
        providerAttempts.push({ provider, status });
      }
    }
  } else {
    providerAttempts.push({ provider: "cloudflare-web-search", status: "binding_unavailable" });
  }


  // Independent, explicitly configured search APIs are a fallback when the
  // Cloudflare Web Search binding is unavailable or has no usable results.
  // API keys are Worker secrets and are never returned to Android or logged.
  const externalKeys = options.searchApiKeys || {};
  const fetchImpl = options.fetchImpl || fetch;
  const externalProviders = [
    { name: "openalex", public: true },
    { name: "crossref", public: true },
    { name: "brave", key: externalKeys.brave },
    { name: "tavily", key: externalKeys.tavily },
    { name: "exa", key: externalKeys.exa }
  ];
  const externalDeadline = overallDeadline;
  for (let index = 0; index < externalProviders.length; index++) {
    const provider = externalProviders[index];
    if (!provider.public && !provider.key) {
      providerAttempts.push({ provider: provider.name, status: "not_configured" });
      continue;
    }
    const remainingMs = externalDeadline - Date.now();
    if (remainingMs <= 0) break;
    const windowMs = Math.max(250, Math.min(2200, Math.floor(remainingMs / (externalProviders.length - index))));
    try {
      const encodedQuery = encodeURIComponent(researchPlan.query);
      const endpoint = provider.name === "openalex"
        ? "https://api.openalex.org/works?search=" + encodedQuery + "&per-page=" + maxResults + "&select=title,publication_date,primary_location,abstract_inverted_index"
        : provider.name === "crossref"
          ? "https://api.crossref.org/works?query.bibliographic=" + encodedQuery + "&rows=" + maxResults + "&select=title,URL,abstract,published,link"
          : provider.name === "brave"
            ? "https://api.search.brave.com/res/v1/web/search?q=" + encodedQuery + "&count=" + maxResults
            : provider.name === "tavily" ? "https://api.tavily.com/search" : "https://api.exa.ai/search";
      const request = provider.name === "openalex" || provider.name === "crossref"
        ? { method: "GET", headers: { "Accept": "application/json", "User-Agent": "ShahzadPremiumResearch/1.0 (public research)" } }
        : provider.name === "brave"
          ? { method: "GET", headers: { "Accept": "application/json", "X-Subscription-Token": provider.key } }
          : provider.name === "tavily"
            ? { method: "POST", headers: { "Content-Type": "application/json", "Accept": "application/json" },
                body: JSON.stringify({ api_key: provider.key, query: researchPlan.query, max_results: maxResults, search_depth: "basic", include_answer: false, include_raw_content: false }) }
            : { method: "POST", headers: { "Content-Type": "application/json", "Accept": "application/json", "x-api-key": provider.key },
                body: JSON.stringify({ query: researchPlan.query, numResults: maxResults, contents: { text: false } }) };
      const response = await bounded(fetchImpl(endpoint, request), windowMs);
      if (!response || !response.ok) throw new Error("SEARCH_PROVIDER_HTTP_" + (response?.status || "UNKNOWN"));
      const payload = await response.json();
      const rawItems = provider.name === "openalex" ? payload?.results
        : provider.name === "crossref" ? payload?.message?.items
        : provider.name === "brave" ? payload?.web?.results : payload?.results;
      const normalized = (Array.isArray(rawItems) ? rawItems : []).map(item => ({
        title: Array.isArray(item?.title) ? item.title[0] : item?.title || "",
        url: provider.name === "openalex"
          ? item?.primary_location?.landing_page_url || ""
          : provider.name === "crossref"
            ? item?.link?.find(link => String(link?.["content-type"] || "").includes("text/html"))?.URL || ""
            : item?.url || item?.link || "",
        description: provider.name === "openalex"
          ? reconstructOpenAlexAbstract(item?.abstract_inverted_index)
          : item?.description || item?.content || item?.snippet || item?.abstract || item?.text || "",
        publishedAt: item?.publication_date || item?.published?.["date-parts"]?.[0]?.join("-") ||
          item?.page_age || item?.published_date || item?.publishedDate || item?.date || null
      }));
      const results = structuredResults(normalized, maxResults);
      providerAttempts.push({ provider: provider.name, status: results.length ? "success" : "empty" });
      if (results.length) return {
        results, blockedForPrivacy: false, searchProvider: provider.name,
        researchCategory: researchPlan.category, trustedSourceDomains: researchPlan.domains,
        providerAttempts, fallbackUsed: true, fetchedAt: new Date().toISOString()
      };
    } catch (error) {
      const message = String(error?.message || "");
      providerAttempts.push({ provider: provider.name, status: message === "RESEARCH_PROVIDER_TIMEOUT" ? "timeout" : "unavailable" });
    }
  }

  // No HTML scraping fallbacks: the public search endpoints previously used here
  // are not supported crawler APIs and may be disallowed by their robots.txt policies.
  // A supported provider must return discovery URLs; Android verifies each real page.
  return {
    results: [], blockedForPrivacy: false, searchProvider: "none",
    researchCategory: researchPlan.category,
    trustedSourceDomains: researchPlan.domains,
    providerAttempts, fallbackUsed: false,
    fetchedAt: new Date().toISOString(),
    warning: "No supported live search provider returned results. Configure a supported provider to enable broad web research."
  };
}


/**
 * Execute a bounded multi-angle research plan with one shared time budget.
 * Provider calls remain sequential to avoid duplicate concurrent charges.
 */
export async function searchPublicWebMany(rawQueries, options = {}) {
  const queries = [...new Set((Array.isArray(rawQueries) ? rawQueries : [rawQueries])
    .map(value => String(value || "").replace(/\\s+/g, " ").trim().slice(0, MAX_QUERY_LENGTH))
    .filter(Boolean))].slice(0, 4);
  if (!queries.length) throw new Error("RESEARCH_QUERY_REQUIRED");

  const maxResults = Math.min(8, Math.max(1, Number(options.maxResults) || 8));
  const totalTimeoutMs = Math.min(12000, Math.max(1000, Number(options.timeoutMs) || 6500));
  const deadline = Date.now() + totalTimeoutMs;
  const results = [];
  const seen = new Set();
  const providerAttempts = [];
  const providersUsed = [];
  const categories = [];
  let warning = "";

  for (const query of queries) {
    if (results.length >= maxResults) break;
    const remainingMs = deadline - Date.now();
    if (remainingMs < 1000) break;
    const response = await searchPublicWeb(query, {
      ...options,
      maxResults: Math.max(1, maxResults - results.length),
      timeoutMs: Math.min(2200, remainingMs)
    });
    if (response.blockedForPrivacy) {
      return {
        results: [], blockedForPrivacy: true, searchProvider: "none",
        providerAttempts, fetchedAt: new Date().toISOString()
      };
    }
    if (response.searchProvider && response.searchProvider !== "none") providersUsed.push(response.searchProvider);
    if (response.researchCategory) categories.push(response.researchCategory);
    if (response.warning) warning = response.warning;
    for (const attempt of response.providerAttempts || []) {
      providerAttempts.push({ ...attempt, queryIndex: queries.indexOf(query) + 1 });
    }
    for (const item of response.results || []) {
      const safeUrl = safeSourceUrl(item?.url || "");
      if (!safeUrl) continue;
      const parsed = new URL(safeUrl);
      const key = parsed.origin + parsed.pathname;
      if (seen.has(key)) continue;
      seen.add(key);
      results.push({ ...item, url: safeUrl });
      if (results.length >= maxResults) break;
    }
  }

  return {
    results,
    blockedForPrivacy: false,
    searchProvider: [...new Set(providersUsed)].join(" + ") || "none",
    researchCategories: [...new Set(categories)],
    providerAttempts,
    fallbackUsed: false,
    fetchedAt: new Date().toISOString(),
    ...(warning && !results.length ? { warning } : {})
  };
}
