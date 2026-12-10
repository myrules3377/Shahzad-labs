package com.shahzad.intelligentai

import java.net.URL

/**
 * Curated directory of 50 public, established sources.
 * These are discovery priorities, not a claim that every site was visited for each question.
 */
internal data class TrustedPublicSource(
    val domain: String,
    val category: String,
    val description: String,
    val homepage: String
)

internal object TrustedPublicSources {
    val all: List<TrustedPublicSource> = listOf(
        TrustedPublicSource("pakistan.gov.pk", "Pakistan • Government", "Government of Pakistan", "https://pakistan.gov.pk/"),
        TrustedPublicSource("na.gov.pk", "Pakistan • Government", "National Assembly of Pakistan", "https://na.gov.pk/"),
        TrustedPublicSource("senate.gov.pk", "Pakistan • Government", "Senate of Pakistan", "https://senate.gov.pk/"),
        TrustedPublicSource("ec.gov.pk", "Pakistan • Government", "Election Commission of Pakistan", "https://ec.gov.pk/"),
        TrustedPublicSource("pakistancode.gov.pk", "Pakistan • Law", "Pakistan Code and legislation", "https://pakistancode.gov.pk/"),
        TrustedPublicSource("pbs.gov.pk", "Pakistan • Statistics", "Pakistan Bureau of Statistics", "https://www.pbs.gov.pk/"),
        TrustedPublicSource("sbp.org.pk", "Pakistan • Economy", "State Bank of Pakistan", "https://www.sbp.org.pk/"),
        TrustedPublicSource("finance.gov.pk", "Pakistan • Economy", "Ministry of Finance", "https://www.finance.gov.pk/"),
        TrustedPublicSource("hec.gov.pk", "Pakistan • Education", "Higher Education Commission", "https://www.hec.gov.pk/"),
        TrustedPublicSource("fpsc.gov.pk", "Pakistan • Public service", "Federal Public Service Commission", "https://www.fpsc.gov.pk/"),
        TrustedPublicSource("un.org", "International • Government", "United Nations", "https://www.un.org/"),
        TrustedPublicSource("unesco.org", "International • Education", "UNESCO", "https://www.unesco.org/"),
        TrustedPublicSource("who.int", "International • Health", "World Health Organization", "https://www.who.int/"),
        TrustedPublicSource("unicef.org", "International • Children", "UNICEF", "https://www.unicef.org/"),
        TrustedPublicSource("undp.org", "International • Development", "United Nations Development Programme", "https://www.undp.org/"),
        TrustedPublicSource("worldbank.org", "International • Economy", "World Bank", "https://www.worldbank.org/"),
        TrustedPublicSource("imf.org", "International • Economy", "International Monetary Fund", "https://www.imf.org/"),
        TrustedPublicSource("oecd.org", "International • Research", "OECD", "https://www.oecd.org/"),
        TrustedPublicSource("europa.eu", "International • Government", "European Union", "https://european-union.europa.eu/"),
        TrustedPublicSource("coe.int", "International • Education", "Council of Europe", "https://www.coe.int/"),
        TrustedPublicSource("idea.int", "International • Democracy", "International IDEA", "https://www.idea.int/"),
        TrustedPublicSource("icj-cij.org", "International • Law", "International Court of Justice", "https://www.icj-cij.org/"),
        TrustedPublicSource("gov.uk", "United Kingdom • Government", "UK Government", "https://www.gov.uk/"),
        TrustedPublicSource("parliament.uk", "United Kingdom • Government", "UK Parliament", "https://www.parliament.uk/"),
        TrustedPublicSource("nationalarchives.gov.uk", "United Kingdom • History", "The National Archives", "https://www.nationalarchives.gov.uk/"),
        TrustedPublicSource("loc.gov", "United States • Library", "Library of Congress", "https://www.loc.gov/"),
        TrustedPublicSource("archives.gov", "United States • History", "US National Archives", "https://www.archives.gov/"),
        TrustedPublicSource("congress.gov", "United States • Law", "US Congress legislation", "https://www.congress.gov/"),
        TrustedPublicSource("govinfo.gov", "United States • Government", "US Government Publishing Office", "https://www.govinfo.gov/"),
        TrustedPublicSource("data.gov", "United States • Data", "US open government data", "https://data.gov/"),
        TrustedPublicSource("cdc.gov", "Health • Public health", "US Centers for Disease Control and Prevention", "https://www.cdc.gov/"),
        TrustedPublicSource("nih.gov", "Health • Research", "US National Institutes of Health", "https://www.nih.gov/"),
        TrustedPublicSource("medlineplus.gov", "Health • Education", "MedlinePlus health information", "https://medlineplus.gov/"),
        TrustedPublicSource("fda.gov", "Health • Regulation", "US Food and Drug Administration", "https://www.fda.gov/"),
        TrustedPublicSource("pubmed.ncbi.nlm.nih.gov", "Health • Research", "PubMed biomedical literature", "https://pubmed.ncbi.nlm.nih.gov/"),
        TrustedPublicSource("nasa.gov", "Science • Space", "NASA", "https://www.nasa.gov/"),
        TrustedPublicSource("noaa.gov", "Science • Climate", "National Oceanic and Atmospheric Administration", "https://www.noaa.gov/"),
        TrustedPublicSource("nist.gov", "Science • Standards", "National Institute of Standards and Technology", "https://www.nist.gov/"),
        TrustedPublicSource("cisa.gov", "Cybersecurity • Government", "Cybersecurity and Infrastructure Security Agency", "https://www.cisa.gov/"),
        TrustedPublicSource("owasp.org", "Cybersecurity • Standards", "OWASP security guidance", "https://owasp.org/"),
        TrustedPublicSource("ietf.org", "Technology • Standards", "Internet Engineering Task Force", "https://www.ietf.org/"),
        TrustedPublicSource("w3.org", "Technology • Standards", "World Wide Web Consortium", "https://www.w3.org/"),
        TrustedPublicSource("openstax.org", "Education • Textbooks", "OpenStax open textbooks", "https://openstax.org/"),
        TrustedPublicSource("khanacademy.org", "Education • Learning", "Khan Academy", "https://www.khanacademy.org/"),
        TrustedPublicSource("britannica.com", "Reference • Encyclopedia", "Encyclopaedia Britannica", "https://www.britannica.com/"),
        TrustedPublicSource("plato.stanford.edu", "Research • Philosophy", "Stanford Encyclopedia of Philosophy", "https://plato.stanford.edu/"),
        TrustedPublicSource("iep.utm.edu", "Research • Philosophy", "Internet Encyclopedia of Philosophy", "https://iep.utm.edu/"),
        TrustedPublicSource("arxiv.org", "Research • Papers", "arXiv research preprints", "https://arxiv.org/"),
        TrustedPublicSource("crossref.org", "Research • Publications", "Crossref scholarly metadata", "https://www.crossref.org/"),
        TrustedPublicSource("openalex.org", "Research • Publications", "OpenAlex scholarly index", "https://openalex.org/")
    )

    init {
        require(all.size == 50) { "Trusted public source directory must contain exactly 50 entries." }
        require(all.map { it.domain }.distinct().size == 50) { "Trusted public source domains must be unique." }
    }

    fun find(url: String): TrustedPublicSource? {
        val host = runCatching { URL(url).host.lowercase() }.getOrNull() ?: return null
        return all.firstOrNull { host == it.domain || host.endsWith(".${it.domain}") }
    }

    /** Curated sources sort ahead of general public-web results; no source is falsely marked checked. */
    fun rank(url: String): Int = if (find(url) != null) 1 else 0

    fun label(url: String): String = if (find(url) != null) "Curated public source" else "Public web result"
}
