package com.rippl

import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.loadExtractor
import org.json.JSONObject
import java.net.URLEncoder

class CineHDProvider : MainAPI() {
    override var mainUrl = "https://cinehd.biz"
    override var name = "CineHD"
    override val hasMainPage = true
    override var lang = "en"
    override val supportedTypes = setOf(
        TvType.Movie,
        TvType.TvSeries
    )

    private val domainsUrl =
        "https://raw.githubusercontent.com/himanshu5757jangid-debug/rippl-extensions/builds/domains.json"
    private var domainSynced = false

    private suspend fun syncDomain() {
        if (domainSynced) return
        domainSynced = true
        runCatching {
            val raw = app.get(domainsUrl).text
            val latest = JSONObject(raw).optString("cinehd").trim().trimEnd('/')
            if (latest.startsWith("http")) mainUrl = latest
        }
    }

    private fun resolveUrl(raw: String?): String? {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return null
        if (clean.startsWith("http://") || clean.startsWith("https://")) return clean
        val base = mainUrl.trimEnd('/')
        return when {
            clean.startsWith("//") -> "https:$clean"
            clean.startsWith("/") -> "$base$clean"
            else -> "$base/$clean"
        }
    }

    override val mainPage: List<MainPageData> = mainPageOf(
        "" to "Trending",
        "movies/" to "Movies",
        "tv-series/" to "TV Series"
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? {
        syncDomain()
        val path = request.data.trim('/')
        val url = if (page <= 1) {
            if (path.isEmpty()) mainUrl else "$mainUrl/$path/"
        } else {
            if (path.isEmpty()) "$mainUrl/page/$page/" else "$mainUrl/$path/page/$page/"
        }

        val doc = runCatching { app.get(url).document }.getOrNull() ?: return null
        val items = doc.select("article, .item, .movie-item").mapNotNull { el ->
            val linkEl = el.selectFirst("a[href]") ?: return@mapNotNull null
            val href = resolveUrl(linkEl.attr("href")) ?: return@mapNotNull null
            val title = el.selectFirst("h2, h3, .title")?.text()?.trim()
                ?.ifBlank { linkEl.attr("title").trim() }
                ?: linkEl.attr("title").trim()
            if (title.isBlank()) return@mapNotNull null

            val img = el.selectFirst("img")
            val poster = resolveUrl(
                img?.attr("data-src")?.ifBlank {
                    img.attr("data-lazy-src").ifBlank { img.attr("src") }
                }
            )

            newMovieSearchResponse(title, href, TvType.Movie, fix = false) {
                this.posterUrl = poster
            }
        }.distinctBy { it.url }

        return HomePageResponse(
            items = listOf(HomePageList(request.name.ifBlank { "Trending" }, items)),
            hasNext = items.isNotEmpty()
        )
    }

    override suspend fun search(query: String): List<SearchResponse> {
        syncDomain()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val doc = runCatching { app.get("$mainUrl/?s=$encoded").document }.getOrNull()
            ?: return emptyList()

        return doc.select("article, .item, .movie-item").mapNotNull { el ->
            val linkEl = el.selectFirst("a[href]") ?: return@mapNotNull null
            val href = resolveUrl(linkEl.attr("href")) ?: return@mapNotNull null
            val title = el.selectFirst("h2, h3, .title")?.text()?.trim()
                ?.ifBlank { linkEl.attr("title").trim() }
                ?: linkEl.attr("title").trim()
            if (title.isBlank()) return@mapNotNull null

            val img = el.selectFirst("img")
            val poster = resolveUrl(
                img?.attr("data-src")?.ifBlank {
                    img.attr("data-lazy-src").ifBlank { img.attr("src") }
                }
            )

            newMovieSearchResponse(title, href, TvType.Movie, fix = false) {
                this.posterUrl = poster
            }
        }.distinctBy { it.url }
    }

    override suspend fun load(url: String): LoadResponse? {
        syncDomain()
        val doc = runCatching { app.get(url).document }.getOrNull() ?: return null
        val title = doc.selectFirst("h1, .title")?.text()?.trim() ?: return null
        val poster = resolveUrl(doc.selectFirst("img")?.attr("src"))
        val plot = doc.selectFirst(".description, .entry-content p")?.text()?.trim()

        return newMovieLoadResponse(title, url, TvType.Movie, url) {
            this.posterUrl = poster
            this.plot = plot
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val doc = runCatching { app.get(data).document }.getOrNull() ?: return false
        val candidates = (
            doc.select("a[href]").mapNotNull { resolveUrl(it.attr("href")) } +
                doc.select("iframe[src]").mapNotNull { resolveUrl(it.attr("src")) }
            ).distinct()

        var found = false
        val pixelDrain = CineHDPixelDrainExtractor()
        for (link in candidates.take(15)) {
            val lower = link.lowercase()
            if (lower.contains("pixeldrain")) {
                pixelDrain.getUrl(link, data, subtitleCallback, callback)
                found = true
            } else if (lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains(".mkv")) {
                callback.invoke(
                    ExtractorLink(
                        source = name,
                        name = "$name Direct",
                        url = link,
                        referer = data,
                        quality = Qualities.P1080.value,
                        type = if (lower.contains(".m3u8")) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
                    )
                )
                found = true
            } else if (
                lower.contains("hubcloud") ||
                lower.contains("streamwish") ||
                lower.contains("vidhide") ||
                lower.contains("filemoon") ||
                lower.contains("gdflix") ||
                lower.contains("vcloud")
            ) {
                if (loadExtractor(link, data, subtitleCallback, callback)) {
                    found = true
                }
            }
        }
        return found
    }
}
