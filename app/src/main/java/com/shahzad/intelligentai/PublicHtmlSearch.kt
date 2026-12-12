package com.shahzad.intelligentai

import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.net.UnknownHostException
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.net.URLDecoder

internal data class PublicSearchCandidate(val url: String, val title: String, val snippet: String)

data class PublicPage(
    val title: String,
    val url: String,
    val snippet: String,
    val extract: String
)

/** Selected-domain-only HTML research: HTTPS/public IP checks, bounded downloads, relevance checks and robots.txt compliance. */
object PublicHtmlSearch {
    private data class PageResponse(val status: Int, val body: String, val contentType: String, val finalUrl: URL)

    /**
     * Multi-angle direct-page research. Every query shares one wall-clock budget;
     * results are deduplicated by host and only fully fetched pages are returned.
     */
    fun searchMany(
        rawQueries: List<String>,
        maxResults: Int = AdvancedResearchPolicy.NORMAL_MAX_SOURCES,
        timeoutMs: Int = 22_000
    ): List<PublicPage> {
        val queries = rawQueries.map { it.replace(Regex("\\s+"), " ").trim().take(200) }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(java.util.Locale.ROOT) }
            .take(2)
        if (queries.isEmpty()) return emptyList()
        val limit = maxResults.coerceIn(1, AdvancedResearchPolicy.CUSTOM_MAX_SOURCES)
        val boundedBudget = timeoutMs.coerceIn(1_000, (AdvancedResearchPolicy.MAX_TOTAL_RESEARCH_SECONDS * 1_000L).toInt())
        val deadline = System.nanoTime() + boundedBudget * 1_000_000L
        val byHost = linkedMapOf<String, PublicPage>()
        for ((queryIndex, query) in queries.withIndex()) {
            if (byHost.size >= limit) break
            val remainingMs = ((deadline - System.nanoTime()) / 1_000_000L).toInt()
            if (remainingMs < 1_000) break
            // Reserve a fair share of the remaining budget for each untried query angle.
            val queriesLeft = queries.size - queryIndex
            // Give a short subject's direct article lookup enough time before splitting
            // the remaining budget across broader query angles.
            val queryBudgetMs = if (queryIndex == 0 && directArticleUrl(query) != null) {
                minOf(remainingMs, 12_000)
            } else {
                (remainingMs / queriesLeft).coerceAtLeast(1_000)
            }
            val pages = search(
                query,
                maxResults = limit - byHost.size,
                timeoutMs = queryBudgetMs,
                seedOffset = queryIndex * 50,
                relevanceQuery = ResearchQueryPlanner.plan(rawQueries.firstOrNull().orEmpty()).originalQuestion
            )
            pages.forEach { page ->
                val host = ResearchSourceIdentity.hostKey(page.url) ?: return@forEach
                byHost.putIfAbsent(host, page)
            }
        }
        return byHost.values.take(limit)
    }

    fun search(
        rawQuery: String,
        maxResults: Int = 5,
        additionalCandidates: List<PublicPage> = emptyList(),
        timeoutMs: Int = 22_000,
        seedOffset: Int = 0,
        relevanceQuery: String = rawQuery
    ): List<PublicPage> {
        val query = rawQuery.replace(Regex("\\s+"), " ").trim().take(200)
        if (query.isBlank()) return emptyList()
        // Every research tier shares the user's hard 22-second response budget.
        val sourceLimit = maxResults.coerceIn(1, AdvancedResearchPolicy.CUSTOM_MAX_SOURCES)
        val boundedTimeoutMs = timeoutMs.coerceIn(1_000, (AdvancedResearchPolicy.MAX_TOTAL_RESEARCH_SECONDS * 1_000L).toInt())
        val deadlineNanos = System.nanoTime() + boundedTimeoutMs * 1_000_000L
        val searchCandidates = linkedMapOf<String, Pair<String, String>>()

        // Search results are prioritized over generic homepages. They are discovery leads only;
        // each destination is independently fetched and verified before it becomes evidence.
        val searchDiscoveryDeadline = minOf(deadlineNanos, System.nanoTime() + 5_000_000_000L)
        discoverSearchCandidates(query, searchDiscoveryDeadline).forEach { candidate ->
            searchCandidates.putIfAbsent(candidate.url, candidate.title to candidate.snippet)
        }
        val retrievedCandidatePages = mutableListOf<PublicPage>()
        if (searchCandidates.isNotEmpty()) {
            val searchPageDeadline = minOf(deadlineNanos, System.nanoTime() + 7_000_000_000L)
            retrievedCandidatePages += fetchCandidatePages(
                searchCandidates, relevanceQuery, sourceLimit, searchPageDeadline
            )
        }

        // A direct Wikipedia article is a bounded fallback when public search has no usable page.
        val directSubjectPages = mutableListOf<PublicPage>()
        if (retrievedCandidatePages.isEmpty()) {
            val directSubjectCandidates = linkedMapOf<String, Pair<String, String>>()
            directArticleUrl(query)
                ?.takeIf { PublicSourceRegistry.contains(it.host) }
                ?.let { directSubjectCandidates[it.toString()] = query to "" }
            if (directSubjectCandidates.isNotEmpty()) {
                directSubjectPages += fetchCandidatePages(
                    directSubjectCandidates,
                    relevanceQuery,
                    sourceLimit,
                    deadlineNanos
                )
            }
        }

        // Keep the curated homepage crawl as a fallback/supplement, not the primary discovery route.
        val candidates = linkedMapOf<String, Pair<String, String>>()
        TrustedPublicSources.relevantDomains(query, offset = seedOffset, limit = 50).forEach { domain ->
            if (candidates.size >= 50) return@forEach
            if (!PublicSourceRegistry.contains(domain)) return@forEach
            val homepage = "https://$domain/"
            candidates.putIfAbsent(homepage, TrustedPublicSources.find(homepage)?.description.orEmpty() to "")
        }
        additionalCandidates.forEach { candidate ->
            val target = runCatching { URL(candidate.url) }.getOrNull() ?: return@forEach
            if (target.protocol == "https" && target.port in setOf(-1, 443) &&
                runCatching { target.toURI().userInfo == null }.getOrDefault(false) &&
                PublicSourceRegistry.contains(target.host) && isPublicHost(target.host) && candidate.title.isNotBlank()) {
                candidates.putIfAbsent(target.toString(), candidate.title to candidate.snippet)
            }
        }
        if (candidates.isNotEmpty() && retrievedCandidatePages.size + directSubjectPages.size < sourceLimit &&
            System.nanoTime() < deadlineNanos) {
            val discoveryDeadlineNanos = minOf(deadlineNanos, System.nanoTime() + 2_000_000_000L)
            discoverInternalLinks(candidates, query, discoveryDeadlineNanos)
            discoverFeedAndSitemapCandidates(candidates, query, discoveryDeadlineNanos)
            val remainingSources = (sourceLimit - retrievedCandidatePages.size - directSubjectPages.size).coerceAtLeast(1)
            val suppliedDeadlineNanos = minOf(deadlineNanos, System.nanoTime() + 7_000_000_000L)
            retrievedCandidatePages += fetchCandidatePages(
                candidates, relevanceQuery, remainingSources, suppliedDeadlineNanos
            )
        }

        // Merge directly resolved topic pages and independently fetched candidate pages.
        // Keep one successfully read page per canonical host.
        return mergeUniquePages(directSubjectPages + retrievedCandidatePages, sourceLimit)
    }

    /** Parse DuckDuckGo HTML results. Search results are discovery leads, never trusted evidence. */
    internal fun parseSearchResults(html: String, baseUrl: URL): List<PublicSearchCandidate> {
        val document = runCatching { Jsoup.parse(html, baseUrl.toString()) }.getOrNull()
            ?: return emptyList()
        return document.select("a.result__a").mapNotNull { anchor ->
            val rawHref = anchor.absUrl("href").ifBlank { anchor.attr("href") }
            val resolved = unwrapSearchRedirect(rawHref) ?: return@mapNotNull null
            val target = runCatching { URL(resolved) }.getOrNull() ?: return@mapNotNull null
            if (target.protocol != "https" || target.port !in setOf(-1, 443) ||
                !runCatching { target.toURI().userInfo == null }.getOrDefault(false) ||
                !PublicSourceRegistry.contains(target.host)) return@mapNotNull null
            val title = anchor.text().replace(Regex("\\s+"), " ").trim().take(180)
            if (title.isBlank()) return@mapNotNull null
            val resultContainer = anchor.parents().firstOrNull { it.hasClass("result") }
            val snippet = resultContainer?.selectFirst(".result__snippet")?.text()
                ?.replace(Regex("\\s+"), " ")?.trim()?.take(500).orEmpty()
            PublicSearchCandidate(target.toString(), title, snippet)
        }.distinctBy { ResearchSourceIdentity.hostKey(it.url) }
            .take(30)
    }

    private fun unwrapSearchRedirect(raw: String): String? {
        val parsed = runCatching { java.net.URI(raw) }.getOrNull() ?: return null
        if (parsed.host?.equals("duckduckgo.com", true) == true ||
            parsed.host?.equals("www.duckduckgo.com", true) == true) {
            val value = parsed.rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("uddg=") }
                ?.substringAfter("uddg=") ?: return null
            return runCatching { URLDecoder.decode(value, "UTF-8") }.getOrNull()
        }
        return raw
    }

    /** Parse Bing's public RSS search response. Results remain untrusted discovery leads. */
    internal fun parseBingRssResults(xml: String, baseUrl: URL): List<PublicSearchCandidate> {
        val document = runCatching { Jsoup.parse(xml, baseUrl.toString(), Parser.xmlParser()) }.getOrNull()
            ?: return emptyList()
        return document.select("item").mapNotNull { item ->
            val rawUrl = item.selectFirst("link")?.text()?.trim().orEmpty()
            val target = runCatching { URL(rawUrl) }.getOrNull() ?: return@mapNotNull null
            if (target.protocol != "https" || target.port !in setOf(-1, 443) ||
                !runCatching { target.toURI().userInfo == null }.getOrDefault(false) ||
                !PublicSourceRegistry.contains(target.host)) return@mapNotNull null
            val title = item.selectFirst("title")?.text()?.replace(Regex("\\s+"), " ")?.trim()?.take(180).orEmpty()
            if (title.isBlank()) return@mapNotNull null
            val snippet = item.selectFirst("description")?.text()
                ?.replace(Regex("\\s+"), " ")?.trim()?.take(500).orEmpty()
            PublicSearchCandidate(target.toString(), title, snippet)
        }.distinctBy { ResearchSourceIdentity.hostKey(it.url) }
            .take(30)
    }

    private fun discoverSearchCandidates(query: String, deadlineNanos: Long): List<PublicSearchCandidate> {
        if (System.nanoTime() >= deadlineNanos) return emptyList()
        val searchUrl = runCatching {
            URL("https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(query, "UTF-8"))
        }.getOrNull() ?: return emptyList()
        if (robotsAllows(searchUrl, mutableMapOf())) {
            val response = fetch(searchUrl, 1_000_000, callTimeoutSeconds = 2)
            if (response != null && response.status in 200..299 && response.contentType.contains("text/html", true)) {
                val results = parseSearchResults(response.body, response.finalUrl)
                    .filter { System.nanoTime() < deadlineNanos }
                if (results.isNotEmpty()) return results
            }
        }

        // If the HTML search page is challenged or empty, try Bing's public RSS results.
        if (System.nanoTime() >= deadlineNanos) return emptyList()
        val bingUrl = runCatching {
            URL("https://www.bing.com/search?format=rss&q=" + URLEncoder.encode(query, "UTF-8"))
        }.getOrNull() ?: return emptyList()
        if (!robotsAllows(bingUrl, mutableMapOf(), callTimeoutSeconds = 1)) return emptyList()
        val bingResponse = fetch(bingUrl, 1_000_000, callTimeoutSeconds = 2) ?: return emptyList()
        if (bingResponse.status !in 200..299 ||
            !(bingResponse.contentType.contains("xml", true) || bingResponse.contentType.contains("rss", true))) {
            return emptyList()
        }
        return parseBingRssResults(bingResponse.body, bingResponse.finalUrl)
            .filter { System.nanoTime() < deadlineNanos }
    }

    /**
     * Follow a small number of same-host article links from candidate pages.
     * These links are discovery leads only and are independently fetched later.
     */
    private fun discoverInternalLinks(
        candidates: MutableMap<String, Pair<String, String>>,
        query: String,
        deadlineNanos: Long
    ) {
        val seedUrls = candidates.keys.mapNotNull { runCatching { URL(it) }.getOrNull() }
            .distinctBy { it.host.lowercase(java.util.Locale.ROOT) }
            .take(3)
        for (seed in seedUrls) {
            if (System.nanoTime() >= deadlineNanos || candidates.size >= 240) return
            if (!robotsAllows(seed, mutableMapOf())) continue
            val response = fetch(seed, 300_000, callTimeoutSeconds = 2) ?: continue
            if (response.status !in 200..299 || !response.contentType.contains("text/html", true)) continue
            for (link in parseInternalLinks(response.body, response.finalUrl)) {
                if (candidates.size >= 240) break
                val host = link.host.lowercase(java.util.Locale.ROOT)
                if (!PublicSourceRegistry.contains(host) || !isPublicHost(host) ||
                    !robotsAllows(link, mutableMapOf())) continue
                val title = link.path.substringAfterLast('/').ifBlank { host }
                    .replace(Regex("[-_]+"), " ").take(120)
                candidates.putIfAbsent(link.toString(), title to query)
            }
        }
    }

    internal fun parseInternalLinks(html: String, baseUrl: URL): List<URL> {
        val document = runCatching { Jsoup.parse(html, baseUrl.toString()) }.getOrNull()
            ?: return emptyList()
        val excludedPath = Regex("(?i)/(login|logout|signin|signup|account|cart|checkout)(/|$)")
        return document.select("a[href]")
            .mapNotNull { element ->
                val raw = element.attr("href").trim()
                if (raw.isBlank() || raw.startsWith("mailto:", true) ||
                    raw.startsWith("javascript:", true) || raw.startsWith("tel:", true)) null
                else runCatching { URL(baseUrl, raw).let { resolved -> if (resolved.toURI().userInfo != null) null else URL(resolved.protocol, resolved.host, resolved.port, resolved.file) } }.getOrNull()
            }
            .filter {
                it.protocol == "https" && it.host.equals(baseUrl.host, true) &&
                    (it.port == -1 || it.port == 443) &&
                    !excludedPath.containsMatchIn(it.path) &&
                    !Regex("(?i)\\.(pdf|zip|rar|7z|jpg|jpeg|png|gif|webp|mp4|mp3|css|js)$").containsMatchIn(it.path)
            }
            .distinctBy { it.toString() }
            .take(20)
    }

    /**
     * Discover a bounded set of same-host pages from robots-declared/conventional
     * sitemaps and RSS/Atom feeds. No discovered URL is trusted until page retrieval.
     */
    private fun discoverFeedAndSitemapCandidates(
        candidates: MutableMap<String, Pair<String, String>>,
        query: String,
        deadlineNanos: Long
    ) {
        val seedUrls = candidates.keys.mapNotNull { runCatching { URL(it) }.getOrNull() }
            .distinctBy { it.host.lowercase(java.util.Locale.ROOT) }
            .take(4)
        for (seed in seedUrls) {
            if (System.nanoTime() >= deadlineNanos || candidates.size >= 240) return
            val root = URL(seed.protocol, seed.host, seed.port, "/")
            val robotsUrl = URL(seed.protocol, seed.host, seed.port, "/robots.txt")
            val robots = fetch(robotsUrl, 100_000, callTimeoutSeconds = 3)
            val declared = robots?.takeIf { it.status in 200..299 }?.body.orEmpty()
                .lineSequence()
                .mapNotNull { line ->
                    val value = line.substringBefore("#").trim()
                    if (value.startsWith("sitemap:", true)) value.substringAfter(':').trim() else null
                }
            val possibleDocuments = (declared + sequenceOf(
                URL(root, "/sitemap.xml").toString(),
                URL(root, "/sitemap_index.xml").toString(),
                URL(root, "/feed").toString(),
                URL(root, "/rss.xml").toString(),
                URL(root, "/atom.xml").toString()
            )).distinct().take(8)
            for (rawDocument in possibleDocuments) {
                if (System.nanoTime() >= deadlineNanos || candidates.size >= 240) return
                val documentUrl = runCatching { URL(rawDocument) }.getOrNull() ?: continue
                if (documentUrl.protocol != "https" || !runCatching { documentUrl.toURI().userInfo == null }.getOrDefault(false) ||
                    (documentUrl.port != -1 && documentUrl.port != 443) ||
                    !documentUrl.host.equals(seed.host, true) ||
                    !PublicSourceRegistry.contains(documentUrl.host) ||
                    !robotsAllows(documentUrl, mutableMapOf())) continue
                val response = fetch(documentUrl, 250_000, callTimeoutSeconds = 3) ?: continue
                if (response.status !in 200..299 ||
                    !(response.contentType.contains("xml", true) ||
                        response.contentType.contains("rss", true) ||
                        response.contentType.contains("atom", true) ||
                        response.body.trimStart().startsWith("<?xml", true))) continue
                for (discovered in parseDiscoveryDocument(response.body, response.finalUrl)) {
                    if (candidates.size >= 240) break
                    val host = discovered.host.lowercase(java.util.Locale.ROOT)
                    if (host != seed.host.lowercase(java.util.Locale.ROOT) ||
                        !PublicSourceRegistry.contains(host) || !isPublicHost(host) ||
                        !robotsAllows(discovered, mutableMapOf())) continue
                    val title = discovered.path.substringAfterLast('/').ifBlank { host }
                        .replace(Regex("[-_]+"), " ").take(120)
                    candidates.putIfAbsent(discovered.toString(), title to query)
                }
            }
        }
    }

    internal fun parseDiscoveryDocument(xml: String, baseUrl: URL): List<URL> {
        val document = runCatching { Jsoup.parse(xml, baseUrl.toString(), Parser.xmlParser()) }.getOrNull()
            ?: return emptyList()
        return document.select("loc, item > link, entry > link, link[href]")
            .mapNotNull { element ->
                val raw = element.attr("href").ifBlank { element.text().trim() }
                if (raw.isBlank()) null else runCatching { URL(baseUrl, raw) }.getOrNull()
            }
            .filter { it.protocol == "https" && it.host.equals(baseUrl.host, true) && runCatching { it.toURI().userInfo == null }.getOrDefault(false) && (it.port == -1 || it.port == 443) }
            .distinctBy { it.toString() }
            .take(60)
    }

    internal fun directArticleUrl(rawQuery: String): URL? {
        val topic = InternetAssistant.cleanQuery(rawQuery)
            .replace(Regex("\\s+"), " ")
            .trim()
        if (topic.isBlank() || topic.length > 100 || topic.split(Regex("\\s+")).size > 4) return null
        val slug = URLEncoder.encode(topic.replace(Regex("\\s+"), "_"), "UTF-8")
        return runCatching { URL("https://en.wikipedia.org/wiki/$slug") }.getOrNull()
    }

    /** Robots rules match the URL path, not its query string. */
    internal fun robotsPath(target: URL): String = target.path.ifBlank { "/" }

    private fun fetchCandidatePages(
        candidates: Map<String, Pair<String, String>>,
        query: String,
        sourceLimit: Int,
        deadlineNanos: Long
    ): List<PublicPage> {
        if (candidates.isEmpty() || System.nanoTime() >= deadlineNanos) return emptyList()
        val results = mutableListOf<PublicPage>()
        // Group candidates by canonical host, but retain all candidate URLs for each host.
        // If its first result is stale/blocked/unreadable, try another URL on that same host
        // before moving on. A host is counted only once, after one page is actually read.
        val candidatesByHost = linkedMapOf<String, MutableList<Triple<URL, String, String>>>()
        candidates.entries.sortedWith(
            compareByDescending<Map.Entry<String, Pair<String, String>>> { TrustedPublicSources.rank(it.key) }
                .thenBy { PublicSourceRegistry.searchPriority(it.key) }
        ).forEach { entry ->
            val target = runCatching { URL(entry.key) }.getOrNull() ?: return@forEach
            val host = target.host.lowercase(java.util.Locale.ROOT).removePrefix("www.").trimEnd('.')
            if (host.isNotBlank()) {
                candidatesByHost.getOrPut(host) { mutableListOf() }
                    .add(Triple(target, entry.value.first, entry.value.second))
            }
        }
        val uniqueCandidates = candidatesByHost.values.toList()
        // Bounded parallel batches let larger tiers progress quickly without hammering one host.
        val executor = Executors.newFixedThreadPool(12)
        try {
            val batchSize = 12
            for (batch in uniqueCandidates.chunked(batchSize)) {
                if (results.size >= sourceLimit || System.nanoTime() >= deadlineNanos) break
                val tasks = batch.map { hostCandidates ->
                    Callable {
                        hostCandidates.firstNotNullOfOrNull { candidate ->
                            fetchRelevantPage(candidate.first, candidate.second, candidate.third, query)
                        }
                    }
                }
                val remainingNanos = (deadlineNanos - System.nanoTime()).coerceAtLeast(1L)
                val futures = executor.invokeAll(tasks, remainingNanos, TimeUnit.NANOSECONDS)
                for (future in futures) {
                    if (results.size >= sourceLimit) break
                    if (!future.isCancelled) runCatching { future.get() }.getOrNull()?.let(results::add)
                }
            }
        } finally {
            executor.shutdownNow()
        }
        return results
    }

    private fun fetchRelevantPage(target: URL, title: String, snippet: String, query: String): PublicPage? {
        val robotsCache = mutableMapOf<String, String?>()
        if (!robotsAllows(target, robotsCache)) return null
        val page = fetch(target, 600_000, callTimeoutSeconds = 6) ?: return null
        if (page.status !in 200..299 || !page.contentType.contains("text/html", true)) return null
        // Redirects remain same-host only; re-check the final path against robots rules.
        if (!robotsAllows(page.finalUrl, robotsCache)) return null
        val html = Jsoup.parse(page.body, page.finalUrl.toString())
        html.select("script,style,nav,footer,header,form,iframe,noscript,svg").remove()
        val pageTitle = html.title().replace(Regex("\\s+"), " ").trim().ifBlank { title }.take(180)
        val extract = html.selectFirst("main")?.text()?.takeIf { it.isNotBlank() }
            ?: html.selectFirst("article")?.text()?.takeIf { it.isNotBlank() }
            ?: html.body()?.text().orEmpty()
        val cleaned = extract.replace(Regex("\\s+"), " ").trim().take(5000)
        val hasReadableSentence = cleaned.split(Regex("(?<=[.!?])\\s+"))
            .any { sentence ->
                sentence.trim().length >= 25 && sentence.count { it.isLetter() } >= 18
            }
        if (cleaned.length < 30 || !hasReadableSentence ||
            !Regex("[.!?](\\s|$)").containsMatchIn(cleaned) ||
            !isRelevantPage(query, pageTitle, snippet, cleaned)) return null
        val publishedOrUpdated = sequenceOf(
            html.selectFirst("meta[property=article:published_time]")?.attr("content"),
            html.selectFirst("meta[property=article:modified_time]")?.attr("content"),
            html.selectFirst("meta[name=date]")?.attr("content"),
            html.selectFirst("meta[name=pubdate]")?.attr("content"),
            html.selectFirst("time[datetime]")?.attr("datetime")
        ).firstOrNull { !it.isNullOrBlank() }?.trim()
        val datedExtract = if (publishedOrUpdated.isNullOrBlank()) cleaned
            else "Page published/updated date (site metadata; not independently verified): $publishedOrUpdated. $cleaned"
        return PublicPage(pageTitle, page.finalUrl.toString(), snippet, datedExtract)
    }

    /** Merge independently retrieved pages while retaining only one result per real host. */
    internal fun mergeUniquePages(pages: List<PublicPage>, limit: Int): List<PublicPage> {
        val byHost = linkedMapOf<String, PublicPage>()
        pages.forEach { page ->
            val host = ResearchSourceIdentity.hostKey(page.url) ?: return@forEach
            byHost.putIfAbsent(host, page)
        }
        return byHost.values.take(limit.coerceAtLeast(1))
    }

    internal fun isRelevantPage(query: String, title: String, snippet: String, extract: String): Boolean {
        val stop = setOf(
            "what", "when", "where", "which", "who", "why", "how", "does", "mean",
            "meant", "about", "explain", "define", "please", "tell", "give", "with",
            "from", "into", "that", "this", "the", "and", "for", "kya", "kaise",
            "kahan", "kyun", "batao", "samjhao", "hai", "hain", "aur", "mein", "ka", "ki", "ke"
        )
        val terms = Regex("[a-z0-9]{3,}").findAll(query.lowercase())
            .map { it.value }.filterNot { it in stop }.toSet()
        if (terms.isEmpty()) return true
        // Search snippets help rank discovery, but they must never make an unrelated
        // destination page count as evidence. The fetched page itself must match the topic.
        val pageText = "$title $extract".lowercase()
        val pageMatches = terms.count { pageText.contains(it) }
        val snippetMatches = terms.count { snippet.lowercase().contains(it) }
        val required = if (terms.size <= 2) 1 else (terms.size + 1) / 2
        return pageMatches >= required || (pageMatches > 0 && snippetMatches >= required)
    }

    private fun robotsAllows(target: URL, cache: MutableMap<String, String?>, callTimeoutSeconds: Int = 3): Boolean {
        val cacheKey = "${target.host.lowercase()}:${target.port}"
        val rules = if (cache.containsKey(cacheKey)) cache[cacheKey] else {
            val robotsUrl = URL(target.protocol, target.host, target.port, "/robots.txt")
            val response = fetch(robotsUrl, 100_000, callTimeoutSeconds = callTimeoutSeconds)
            val text = when {
                response == null -> null
                response.status == 404 || response.status == 410 -> ""
                response.status in 200..299 -> response.body
                else -> null
            }
            cache[cacheKey] = text
            text
        } ?: return false // Fail closed when robots policy cannot be checked.
        if (rules.isEmpty()) return true
        return PublicRobotsPolicy.allows(rules, robotsPath(target))
    }

    private fun fetch(url: URL, maxBytes: Int, redirects: Int = 0, callTimeoutSeconds: Int = 8): PageResponse? {
        if (redirects > 4 || url.protocol != "https" || (url.port != -1 && url.port != 443)) return null
        val pinnedAddresses = resolvePublicAddresses(url.host) ?: return null
        val client = OkHttpClient.Builder()
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    if (!hostname.equals(url.host, true)) throw UnknownHostException("Unexpected redirect host.")
                    return pinnedAddresses
                }
            })
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(callTimeoutSeconds.toLong().coerceIn(1L, 8L), TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "ShahzadPremiumResearchBot/1.0 (+respect robots.txt)")
            .header("Accept", "text/html,text/plain,application/json,application/rss+xml,application/xml,text/xml")
            .get()
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (response.code in setOf(301, 302, 303, 307, 308)) {
                    val location = response.header("Location") ?: return null
                    val next = URL(url, location)
                    if (next.protocol != "https" || !next.host.equals(url.host, true) ||
                        next.port !in setOf(-1, 443) ||
                        !runCatching { next.toURI().userInfo == null }.getOrDefault(false)) return null
                    return fetch(next, maxBytes, redirects + 1, callTimeoutSeconds)
                }
                val body = response.body
                val type = body?.contentType()?.toString().orEmpty()
                if (response.code !in 200..299) return PageResponse(response.code, "", type, url)
                if (!type.contains("text/html", true) && !type.contains("text/plain", true) &&
                    !type.contains("application/json", true) && !type.contains("application/rss+xml", true) &&
                    !type.contains("application/xml", true) && !type.contains("text/xml", true)) return null
                val stream = body?.byteStream() ?: return null
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                stream.use {
                    while (total < maxBytes) {
                        val count = it.read(buffer, 0, minOf(buffer.size, maxBytes - total))
                        if (count <= 0) break
                        output.write(buffer, 0, count)
                        total += count
                    }
                }
                PageResponse(response.code, output.toString("UTF-8"), type, url)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun resolvePublicAddresses(host: String): List<InetAddress>? {
        val addresses = runCatching { InetAddress.getAllByName(host).toList() }.getOrNull() ?: return null
        if (addresses.isEmpty() || addresses.any { !isPublicAddress(it) }) return null
        return addresses
    }

    private fun isPublicHost(host: String): Boolean = resolvePublicAddresses(host) != null

    private fun isPublicAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress) return false
        val bytes = address.address
        if (bytes.size == 4) {
            val a = bytes[0].toInt() and 0xff
            val b = bytes[1].toInt() and 0xff
            val c = bytes[2].toInt() and 0xff
            return !(a == 0 || a == 10 || a == 127 || a >= 224 ||
                (a == 100 && b in 64..127) || (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) || (a == 192 && (b == 0 || b == 168)) ||
                (a == 192 && b == 88 && c == 99) ||
                (a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100))) ||
                (a == 203 && b == 0 && c == 113))
        }
        val first = bytes[0].toInt() and 0xff
        val second = bytes[1].toInt() and 0xff
        val third = bytes[2].toInt() and 0xff
        val fourth = bytes[3].toInt() and 0xff
        return (first and 0xe0) == 0x20 &&
            !(first == 0x20 && second == 0x02) &&
            !(first == 0x20 && second == 0x01 &&
                ((third == 0x0d && fourth == 0xb8) || (third == 0x00 && fourth == 0x00) ||
                    (third == 0x00 && fourth in 0x10..0x1f)))
    }
}
