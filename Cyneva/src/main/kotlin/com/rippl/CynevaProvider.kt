package com.rippl

import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.metaproviders.TmdbProvider
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.getQualityFromName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class CynevaProvider : TmdbProvider() {
    override var mainUrl = "https://cyneva.space"
    override var name = "Cyneva"
    override var lang = "hi"
    override val supportedTypes = setOf(
        TvType.Movie,
        TvType.TvSeries,
        TvType.Anime
    )

    private var apiBaseUrl = "https://api.cyneva.space"
    private val domainsUrl =
        "https://raw.githubusercontent.com/himanshu5757jangid-debug/rippl-extensions/builds/domains.json"
    private var domainSynced = false

    @Volatile
    private var workingTvPatternIdx: Int = 0

    private val sseHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private suspend fun syncDomain() {
        if (domainSynced) return
        domainSynced = true
        runCatching {
            val raw = app.get(domainsUrl, timeout = 6).text
            val obj = JSONObject(raw)
            val site = obj.optString("cyneva").trim().trimEnd('/')
            val api = obj.optString("cyneva_api").trim().trimEnd('/')
            if (site.startsWith("http")) mainUrl = site
            if (api.startsWith("http")) apiBaseUrl = api
        }
    }

    private fun resolveApiUrl(raw: String?): String? {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return null
        if (clean.startsWith("http://") || clean.startsWith("https://")) return clean
        return if (clean.startsWith("/")) "$apiBaseUrl$clean" else "$apiBaseUrl/$clean"
    }

    /**
     * Fast Early-Exit SSE Reader:
     * Streams lines via OkHttp BufferedReader and IMMEDIATELY closes the socket as soon as
     * `event: complete` (or a `sources` JSON block) arrives — avoiding 20s EOF hangs!
     */
    private suspend fun fetchSsePayloadFast(sseUrl: String): JSONObject? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(sseUrl)
            .header("Origin", mainUrl)
            .header("Referer", "$mainUrl/")
            .header("Accept", "text/event-stream")
            .header("Cache-Control", "no-cache")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        val call = sseHttpClient.newCall(req)
        runCatching {
            call.execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body ?: return@use null
                val reader = body.charStream().buffered()

                var currentEvent = ""
                var fallbackPayload: JSONObject? = null
                val collectedSources = mutableListOf<JSONObject>()
                val startMs = System.currentTimeMillis()
                val rawBuffer = StringBuilder()

                while (true) {
                    if (System.currentTimeMillis() - startMs > 11_000L) break
                    val rawLine = reader.readLine() ?: break
                    val line = rawLine.trim()
                    if (line.isEmpty()) continue

                    if (rawBuffer.length < 4096 && !line.startsWith("event:") && !line.startsWith("data:") && !line.startsWith(":")) {
                        rawBuffer.append(line)
                    }

                    when {
                        line.startsWith("event:") -> {
                            currentEvent = line.removePrefix("event:").trim().lowercase()
                        }
                        line.startsWith("data:") -> {
                            val jsonStr = line.removePrefix("data:").trim()
                            if (!jsonStr.startsWith("{")) continue
                            val obj = runCatching { JSONObject(jsonStr) }.getOrNull() ?: continue
                            if (currentEvent == "complete" || obj.has("sources")) {
                                call.cancel()
                                return@use obj
                            } else if (obj.has("bestSource")) {
                                fallbackPayload = obj
                            } else if (obj.has("url") && (obj.has("serverName") || obj.has("providerId"))) {
                                collectedSources.add(obj)
                            }
                        }
                    }
                }

                // Plain JSON fallback if endpoint returned direct JSON instead of SSE
                val maybeJson = rawBuffer.toString().trim()
                if (maybeJson.startsWith("{")) {
                    runCatching { JSONObject(maybeJson) }.getOrNull()?.let { return@use it }
                }

                if (fallbackPayload != null) return@use fallbackPayload
                if (collectedSources.isNotEmpty()) {
                    val arr = JSONArray()
                    collectedSources.forEach { arr.put(it) }
                    return@use JSONObject().put("sources", arr)
                }
                null
            }
        }.getOrNull()
    }

    private fun buildLanguageLabel(src: JSONObject, requestedLangTag: String): String {
        val multiAudio = src.optBoolean("multiAudio", false)
        val langsArr = src.optJSONArray("languages")
        val langCodes = mutableListOf<String>()
        if (langsArr != null) {
            for (i in 0 until langsArr.length()) {
                val c = langsArr.optString(i).trim().lowercase()
                if (c.isNotEmpty()) langCodes.add(c)
            }
        }
        val mapped = langCodes.map { code ->
            when {
                code.startsWith("hi") -> "Hindi"
                code.startsWith("en") -> "English"
                code.startsWith("ta") -> "Tamil"
                code.startsWith("te") -> "Telugu"
                code.startsWith("ml") -> "Malayalam"
                code.startsWith("kn") -> "Kannada"
                code.startsWith("ko") -> "Korean"
                code.startsWith("ja") -> "Japanese"
                code.startsWith("es") -> "Spanish"
                else -> code.uppercase()
            }
        }.distinct()

        return when {
            multiAudio && mapped.contains("Hindi") -> "Multi-Audio • Hindi"
            multiAudio -> "Multi-Audio"
            mapped.size >= 2 -> "Multi-Audio (${mapped.take(2).joinToString("/")})"
            mapped.size == 1 -> mapped.first()
            else -> requestedLangTag
        }
    }

    private fun buildTvCandidateUrls(tmdbId: Int, season: Int, episode: Int, langCode: String): List<Pair<Int, String>> {
        val all = listOf(
            0 to "$apiBaseUrl/api/v1/streams/tv/$tmdbId/$season/$episode/sse?lang=$langCode&mode=balanced&hevc=1",
            1 to "$apiBaseUrl/api/v1/streams/tv/$tmdbId/season/$season/episode/$episode/sse?lang=$langCode&mode=balanced&hevc=1",
            2 to "$apiBaseUrl/api/v1/streams/tv/$tmdbId/sse?season=$season&episode=$episode&lang=$langCode&mode=balanced&hevc=1"
        )
        val preferred = workingTvPatternIdx.coerceIn(0, all.lastIndex)
        return listOf(all[preferred]) + all.filter { it.first != preferred }
    }

    private fun extractLinksFromPayload(
        payload: JSONObject,
        requestedLangTag: String,
        streamHeaders: Map<String, String>
    ): Pair<List<ExtractorLink>, List<SubtitleFile>> {
        val links = mutableListOf<ExtractorLink>()
        val subs = mutableListOf<SubtitleFile>()

        val sourceObjects = mutableListOf<JSONObject>()
        val sourcesArr = payload.optJSONArray("sources")
        if (sourcesArr != null) {
            for (i in 0 until sourcesArr.length()) {
                sourcesArr.optJSONObject(i)?.let { sourceObjects.add(it) }
            }
        }
        if (sourceObjects.isEmpty()) {
            payload.optJSONObject("bestSource")?.let { sourceObjects.add(it) }
        }

        for (src in sourceObjects) {
            val fullUrl = resolveApiUrl(src.optString("url")) ?: continue
            val kind = src.optString("kind").trim().lowercase()
            val linkType = when {
                kind == "hls" || kind == "m3u8" -> ExtractorLinkType.M3U8
                kind == "dash" || kind == "mpd" -> ExtractorLinkType.DASH
                kind == "mp4" || kind == "mkv" || kind == "video" -> ExtractorLinkType.VIDEO
                fullUrl.contains(".m3u8", ignoreCase = true) -> ExtractorLinkType.M3U8
                else -> ExtractorLinkType.VIDEO
            }

            val resolution = src.optInt("resolution", 0)
            val qualityStr = src.optString("quality")
            val qualityInt = when {
                resolution >= 2160 -> Qualities.P2160.value
                resolution >= 1440 -> Qualities.P1440.value
                resolution >= 1080 -> Qualities.P1080.value
                resolution >= 720 -> Qualities.P720.value
                resolution >= 480 -> Qualities.P480.value
                resolution >= 360 -> Qualities.P360.value
                qualityStr.isNotBlank() -> getQualityFromName(qualityStr)
                else -> Qualities.P1080.value
            }

            val serverName = src.optString("serverName")
                .ifBlank { src.optString("providerLabel") }
                .ifBlank { "Cyneva Stream" }
            val langTag = buildLanguageLabel(src, requestedLangTag)
            val displayName = if (serverName.contains(langTag, ignoreCase = true)) {
                serverName
            } else {
                "$serverName [$langTag]"
            }

            links.add(
                ExtractorLink(
                    source = name,
                    name = displayName,
                    url = fullUrl,
                    referer = "$mainUrl/",
                    quality = qualityInt,
                    type = linkType,
                    headers = streamHeaders
                )
            )
        }

        val subsArr = payload.optJSONArray("subtitles")
        if (subsArr != null) {
            for (i in 0 until subsArr.length()) {
                val sub = subsArr.optJSONObject(i) ?: continue
                val subUrl = resolveApiUrl(sub.optString("url")) ?: continue
                val label = sub.optString("label")
                    .ifBlank { sub.optString("lang") }
                    .ifBlank { "Subtitle ${i + 1}" }
                subs.add(SubtitleFile(label, subUrl, streamHeaders))
            }
        }

        return links to subs
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        syncDomain()

        val json = runCatching { JSONObject(data) }.getOrNull() ?: return false
        val tmdbId = json.optInt("tmdbID", 0).takeIf { it > 0 }
            ?: json.optInt("tmdbId", 0).takeIf { it > 0 }
            ?: return false

        val season = if (json.has("season") && !json.isNull("season")) json.optInt("season", 0) else 0
        val episode = if (json.has("episode") && !json.isNull("episode")) json.optInt("episode", 0) else 0
        val isTv = season > 0 && episode > 0

        val streamHeaders = mapOf(
            "Origin" to mainUrl,
            "Referer" to "$mainUrl/",
            "User-Agent" to USER_AGENT
        )

        // Fetch Hindi & English streams in PARALLEL so both languages appear in ~1-2s!
        val results = coroutineScope {
            listOf("hi" to "Hindi", "en" to "English").map { (langCode, langTag) ->
                async {
                    withTimeoutOrNull(13_000L) {
                        if (!isTv) {
                            val url = "$apiBaseUrl/api/v1/streams/movie/$tmdbId/sse?lang=$langCode&mode=balanced&hevc=1"
                            val payload = fetchSsePayloadFast(url) ?: return@withTimeoutOrNull null
                            extractLinksFromPayload(payload, langTag, streamHeaders)
                        } else {
                            for ((patternIdx, sseUrl) in buildTvCandidateUrls(tmdbId, season, episode, langCode)) {
                                val payload = fetchSsePayloadFast(sseUrl) ?: continue
                                val extracted = extractLinksFromPayload(payload, langTag, streamHeaders)
                                if (extracted.first.isNotEmpty()) {
                                    workingTvPatternIdx = patternIdx
                                    return@withTimeoutOrNull extracted
                                }
                            }
                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }

        val seenUrls = mutableSetOf<String>()
        val seenSubs = mutableSetOf<String>()
        var foundAny = false

        for ((links, subs) in results) {
            for (link in links) {
                if (seenUrls.add(link.url)) {
                    callback.invoke(link)
                    foundAny = true
                }
            }
            for (sub in subs) {
                if (seenSubs.add(sub.url)) {
                    subtitleCallback.invoke(sub)
                }
            }
        }

        return foundAny
    }
}
