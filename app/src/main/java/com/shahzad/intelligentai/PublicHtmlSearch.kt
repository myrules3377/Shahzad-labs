package com.shahzad.intelligentai

import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.net.URLDecoder
import java.net.UnknownHostException
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

data class PublicPage(
    val title: String,
    val url: String,
    val snippet: String,
    val extract: String
)

/** Best-effort public HTML research: HTTPS only, public IPs only, bounded downloads, robots.txt respected. */
object PublicHtmlSearch {
    private data class PageResponse(val status: Int, val body: String, val contentType: String, val finalUrl: URL)

    fun search(rawQuery: String, maxResults: Int = 5, additionalCandidates: List<PublicPage> = emptyList()): List<PublicPage> {
        val query = rawQuery.replace(Regex("\\s+"), " ").trim().take(200)
        if (query.isBlank()) return emptyList()
        // One bounded end-to-end deadline covers provider discovery and page retrieval.
        // Failed hosts are skipped and the candidate queue continues to the next website.
        val deadlineNanos = System.nanoTime() + AdvancedResearchPolicy.MAX_TOTAL_RESEARCH_SECONDS * 1_000_000_000L
        val candidates = linkedMapOf<String, Pair<String, String>>()
        // Connected search services may return search-result snippets only. Treat them strictly
        // as discovery leads: every candidate is opened and validated below before it can count.
        additionalCandidates.forEach { candidate ->
            val target = runCatching { URL(candidate.url) }.getOrNull() ?: return@forEach
            if (target.protocol == "https:" && isPublicHost(target.host) && candidate.title.isNotBlank()) {
                candidates.putIfAbsent(target.toString(), candidate.title to candidate.snippet)
            }
        }
        // Run a broad public search plus a domain-scoped search against the most relevant
        // curated primary sources. The directory is a discovery guide, not a claim that
        // every listed website was crawled for this question.
        val preferredDomains = TrustedPublicSources.relevantDomains(query)
        // Build question-specific discovery queries for every topic, including very short
        // questions such as "Pakistan" or "photosynthesis". These are search angles, not
        // a fixed website list: each query is derived from the user's actual subject.
        val topicAngles = listOf(
            "overview definition background",
            "key facts and important information",
            "history origin and development",
            "types categories and classification",
            "features structure and components",
            "how it works process and stages",
            "causes factors and reasons",
            "effects impact and consequences",
            "uses applications and real examples",
            "benefits limitations and challenges",
            "statistics data and official reports",
            "academic research and studies",
            "expert explanation and analysis",
            "education learning and textbook explanation",
            "current developments and recent information",
            "international and global perspective",
            "government official information",
            "society culture and people",
            "economy geography and demographics",
            "frequently asked questions and answers"
        )
        // Directory and scholarly-index discovery hubs expose many topic-specific
        // links. Search inside them for the current question, then independently open
        // and validate each discovered destination; a directory listing is not itself
        // counted as a researched source unless its own page contains relevant evidence.
        val discoveryDirectories = listOf(
            "curlie.org",
            "core.ac.uk",
            "doaj.org",
            "doabooks.org",
            "opendoar.org",
            "base-search.net",
            "openalex.org",
            "oercommons.org",
            "merlot.org",
            "pressbooks.directory",
            "re3data.org",
            "zenodo.org",
            "figshare.com",
            "osf.io"
        )
        val searchQueries = buildList {
            add(query)
            // Preserve the original high-value query shapes alongside the expanded planner.
            add("$query overview examples key facts")
            add("$query types causes effects applications")
            topicAngles.forEach { angle -> add("$query $angle") }
            // Domain searches prioritize likely primary sources, but never restrict discovery
            // to the curated directory; general search results remain eligible.
            preferredDomains.forEach { domain -> add("$query site:$domain") }
            discoveryDirectories.forEach { domain -> add("$query site:$domain") }
            add("$query official sources")
            add("$query research report")
            add("$query examples and applications")
            add("$query independent sources")
            add("$query data statistics")
        }.distinct().take(80)
        searchQueries.forEach { searchQuery ->
            if (System.nanoTime() >= deadlineNanos) return@forEach
            val searchUrl = URL("https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(searchQuery, "UTF-8"))
            val search = fetch(searchUrl, 500_000)
            if (search != null && search.status in 200..299) {
                val document = Jsoup.parse(search.body, search.finalUrl.toString())
                document.select(".result").forEach { result ->
                    val anchor = result.selectFirst("a.result__a") ?: return@forEach
                    val title = anchor.text().trim()
                    val href = anchor.absUrl("href").ifBlank { anchor.attr("href") }
                    val snippet = result.selectFirst(".result__snippet")?.text()?.trim().orEmpty()
                    if (title.isBlank() || href.isBlank()) return@forEach
                    val target = unwrapSearchRedirect(href) ?: return@forEach
                    if (target.protocol != "https:" || !isPublicHost(target.host)) return@forEach
                    candidates.putIfAbsent(target.toString(), title to snippet)
                }
            }
        }

        // Retry discovery through Bing with several query angles; failures do not
        // stop later queries or the Wikipedia fallback.
        // Bing gets a wider fallback batch so failed pages can be replaced by more candidates.
        searchQueries.take(48).forEach { searchQuery ->
            if (System.nanoTime() >= deadlineNanos) return@forEach
            val bingUrl = URL(
                "https://www.bing.com/search?format=rss&count=50&q=" + URLEncoder.encode(searchQuery, "UTF-8")
            )
            val bing = fetch(bingUrl, 500_000)
            if (bing != null && bing.status in 200..299) {
                runCatching {
                    val feed = Jsoup.parse(bing.body, "", Parser.xmlParser())
                    feed.select("item").forEach { item ->
                        val title = item.selectFirst("title")?.text()?.trim().orEmpty()
                        val href = item.selectFirst("link")?.text()?.trim().orEmpty()
                        val snippet = item.selectFirst("description")?.text()?.trim().orEmpty()
                        if (title.isBlank() || href.isBlank()) return@forEach
                        val target = runCatching { URL(href) }.getOrNull() ?: return@forEach
                        if (target.protocol == "https:" && isPublicHost(target.host)) {
                            candidates.putIfAbsent(target.toString(), title to snippet)
                        }
                    }
                }
            }
        }

        // HTML fallback for the case where the primary search provider returns no candidates.
        // A structured Wikipedia API fallback is also queried below, regardless of this result.
        if (candidates.isEmpty()) {
            val wikiUrl = URL("https://en.wikipedia.org/w/index.php?search=" + URLEncoder.encode(query, "UTF-8"))
            val wiki = fetch(wikiUrl, 500_000)
            if (wiki != null && wiki.status in 200..299) {
                val wikiDocument = Jsoup.parse(wiki.body, wiki.finalUrl.toString())
                wikiDocument.select(".mw-search-result-heading a, .mw-search-result a").forEach { anchor ->
                    val title = anchor.text().trim()
                    val href = anchor.absUrl("href")
                    val snippet = anchor.parent()?.parent()?.selectFirst(".searchresult")?.text().orEmpty()
                    if (title.isBlank() || href.isBlank()) return@forEach
                    val target = runCatching { URL(href) }.getOrNull() ?: return@forEach
                    if (target.protocol != "https:" || !target.host.equals("en.wikipedia.org", true) ||
                        !isPublicHost(target.host)) return@forEach
                    candidates.putIfAbsent(target.toString(), title to snippet)
                }
            }
        }
        // Always add an independent Wikipedia API candidate set, even when DuckDuckGo
        // returned links. Search-result links can be blocked, stale, or unreadable; a
        // second provider must still be tried after those pages fail to open.
        val wikiApiUrl = URL(
            "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=" +
                URLEncoder.encode(query, "UTF-8") +
                "&format=json&utf8=1&srlimit=50"
        )
        if (robotsAllows(wikiApiUrl, mutableMapOf())) {
            val wikiApi = fetch(wikiApiUrl, 500_000)
            if (wikiApi != null && wikiApi.status in 200..299) {
                runCatching {
                    val searchItems = org.json.JSONObject(wikiApi.body)
                        .optJSONObject("query")?.optJSONArray("search")
                    if (searchItems != null) {
                        for (index in 0 until searchItems.length()) {
                            val item = searchItems.optJSONObject(index) ?: continue
                            val title = item.optString("title").trim()
                            if (title.isBlank()) continue
                            val slug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
                            val target = URL("https://en.wikipedia.org/wiki/$slug")
                            val snippet = Jsoup.parse(item.optString("snippet")).text()
                            if (isPublicHost(target.host)) {
                                candidates.putIfAbsent(target.toString(), title to snippet)
                            }
                        }
                    }
                }
            }
        }
        if (candidates.isEmpty()) return emptyList()

        val results = mutableListOf<PublicPage>()
        val sourceLimit = maxResults.coerceIn(1, AdvancedResearchPolicy.CUSTOM_MAX_SOURCES)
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
        val page = fetch(target, 600_000) ?: return null
        if (page.status !in 200..299 || !page.contentType.contains("text/html", true)) return null
        // Redirects remain same-host only; re-check the final path against robots rules.
        if (!robotsAllows(page.finalUrl, robotsCache)) return null
        val html = Jsoup.parse(page.body, page.finalUrl.toString())
        html.select("script,style,nav,footer,header,form,iframe,noscript,svg").remove()
        val extract = html.selectFirst("main")?.text()?.takeIf { it.isNotBlank() }
            ?: html.selectFirst("article")?.text()?.takeIf { it.isNotBlank() }
            ?: html.body()?.text().orEmpty()
        val cleaned = extract.replace(Regex("\\s+"), " ").trim().take(5000)
        if (cleaned.length < 30 || !isRelevantPage(query, title, snippet, cleaned)) return null
        val publishedOrUpdated = sequenceOf(
            html.selectFirst("meta[property=article:published_time]")?.attr("content"),
            html.selectFirst("meta[property=article:modified_time]")?.attr("content"),
            html.selectFirst("meta[name=date]")?.attr("content"),
            html.selectFirst("meta[name=pubdate]")?.attr("content"),
            html.selectFirst("time[datetime]")?.attr("datetime")
        ).firstOrNull { !it.isNullOrBlank() }?.trim()
        val datedExtract = if (publishedOrUpdated.isNullOrBlank()) cleaned
            else "Page published/updated date (site metadata; not independently verified): $publishedOrUpdated. $cleaned"
        return PublicPage(title, page.finalUrl.toString(), snippet, datedExtract)
    }

    private fun isRelevantPage(query: String, title: String, snippet: String, extract: String): Boolean {
        val stop = setOf(
            "what", "when", "where", "which", "who", "why", "how", "does", "mean",
            "meant", "about", "explain", "define", "please", "tell", "give", "with",
            "from", "into", "that", "this", "the", "and", "for", "kya", "kaise",
            "kahan", "kyun", "batao", "samjhao", "hai", "hain", "aur", "mein", "ka", "ki", "ke"
        )
        val terms = Regex("[a-z0-9]{3,}").findAll(query.lowercase())
            .map { it.value }.filterNot { it in stop }.toSet()
        if (terms.isEmpty()) return true
        val text = "$title $snippet $extract".lowercase()
        val matches = terms.count { text.contains(it) }
        val required = if (terms.size <= 2) 1 else (terms.size + 1) / 2
        return matches >= required
    }

    private fun unwrapSearchRedirect(raw: String): URL? = runCatching {
        val parsed = URL(raw)
        if (parsed.host.endsWith("duckduckgo.com", true)) {
            val query = parsed.query.orEmpty().split("&").mapNotNull { part ->
                val pair = part.split("=", limit = 2)
                if (pair.size != 2) null else pair[0] to pair[1]
            }.toMap()
            val target = query["uddg"]?.let { URLDecoder.decode(it, "UTF-8") } ?: return null
            URL(target)
        } else parsed
    }.getOrNull()

    private fun robotsAllows(target: URL, cache: MutableMap<String, String?>): Boolean {
        val cacheKey = "${target.host.lowercase()}:${target.port}"
        val rules = if (cache.containsKey(cacheKey)) cache[cacheKey] else {
            val robotsUrl = URL(target.protocol, target.host, target.port, "/robots.txt")
            val response = fetch(robotsUrl, 100_000)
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
        return PublicRobotsPolicy.allows(rules, target.file.ifBlank { "/" })
    }

    private fun fetch(url: URL, maxBytes: Int, redirects: Int = 0): PageResponse? {
        if (redirects > 4 || url.protocol != "https:") return null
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
            .callTimeout(8, TimeUnit.SECONDS)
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
                    if (next.protocol != "https:" || !next.host.equals(url.host, true)) return null
                    return fetch(next, maxBytes, redirects + 1)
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
