package com.lagradost.cloudstream3.utils

import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.app
import java.util.Collections

enum class ExtractorLinkType {
    VIDEO,
    M3U8,
    DASH,
    TORRENT,
    MAGNET
}

val INFER_TYPE: ExtractorLinkType = ExtractorLinkType.VIDEO

fun httpsify(url: String): String {
    return if (url.startsWith("//")) "https:$url" else url
}

enum class Qualities(val value: Int) {
    Unknown(400),
    P144(144),
    P240(240),
    P360(360),
    P480(480),
    P720(720),
    P1080(1080),
    P1440(1440),
    P2160(2160)
}

fun getQualityFromName(qualityName: String?): Int {
    if (qualityName.isNullOrBlank()) return Qualities.Unknown.value
    val q = qualityName.uppercase().replace("P", "").trim()
    return when {
        q.contains("2160") || q.contains("4K") -> Qualities.P2160.value
        q.contains("1440") || q.contains("2K") -> Qualities.P1440.value
        q.contains("1080") || q.contains("FHD") -> Qualities.P1080.value
        q.contains("720") || q.contains("HD") -> Qualities.P720.value
        q.contains("480") -> Qualities.P480.value
        q.contains("360") -> Qualities.P360.value
        q.contains("240") -> Qualities.P240.value
        q.contains("144") -> Qualities.P144.value
        else -> Qualities.Unknown.value
    }
}

open class ExtractorLink(
    open var source: String,
    open var name: String,
    open var url: String,
    open var referer: String = "",
    open var quality: Int = Qualities.P1080.value,
    open var type: ExtractorLinkType = ExtractorLinkType.VIDEO,
    open var headers: Map<String, String> = emptyMap(),
    open var extractorData: String? = null
) {
    val isM3u8: Boolean
        get() = type == ExtractorLinkType.M3U8 || url.contains(".m3u8", ignoreCase = true)

    constructor(
        source: String,
        name: String,
        url: String,
        referer: String,
        quality: Int,
        isM3u8: Boolean = false,
        headers: Map<String, String> = emptyMap(),
        extractorData: String? = null
    ) : this(
        source = source,
        name = name,
        url = url,
        referer = referer,
        quality = quality,
        type = if (isM3u8 || url.contains(".m3u8", ignoreCase = true)) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO,
        headers = headers,
        extractorData = extractorData
    )
}

abstract class ExtractorApi {
    abstract val name: String
    abstract val mainUrl: String
    abstract val requiresReferer: Boolean

    open suspend fun getUrl(
        url: String,
        referer: String? = null,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        val links = getUrl(url, referer)
        links?.forEach(callback)
    }

    open suspend fun getUrl(url: String, referer: String? = null): List<ExtractorLink>? = emptyList()
}

val extractorApis: MutableList<ExtractorApi> = Collections.synchronizedList(mutableListOf())

suspend fun loadExtractor(
    url: String,
    subtitleCallback: (SubtitleFile) -> Unit,
    callback: (ExtractorLink) -> Unit
): Boolean {
    return loadExtractor(url, null, subtitleCallback, callback)
}

suspend fun loadExtractor(
    url: String,
    referer: String? = null,
    subtitleCallback: (SubtitleFile) -> Unit,
    callback: (ExtractorLink) -> Unit
): Boolean {
    val cleanUrl = url.trim()
    val lower = cleanUrl.lowercase()

    if (lower.contains(".m3u8") || lower.contains(".mp4") || lower.contains(".mkv") ||
        lower.contains("pixeldrain.dev/api/file") || lower.contains("pixeldrain.com/api/file") ||
        lower.contains("workers.dev") || lower.contains("r2.dev") || lower.contains("googleusercontent.com")
    ) {
        callback(
            ExtractorLink(
                source = "Direct Stream",
                name = "Direct Stream",
                url = cleanUrl,
                referer = referer.orEmpty(),
                quality = Qualities.P1080.value,
                type = if (lower.contains(".m3u8")) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
            )
        )
        return true
    }

    for (extractor in extractorApis.toList()) {
        val domain = extractor.mainUrl.removePrefix("https://").removePrefix("http://").trimEnd('/')
        val hostPrefix = domain.substringBefore(".")
        if (cleanUrl.startsWith(extractor.mainUrl, ignoreCase = true) ||
            (domain.isNotEmpty() && cleanUrl.contains(domain, ignoreCase = true)) ||
            (hostPrefix.length >= 5 && cleanUrl.contains(hostPrefix, ignoreCase = true))
        ) {
            var gotLink = false
            runCatching {
                extractor.getUrl(cleanUrl, referer, subtitleCallback) { link ->
                    gotLink = true
                    callback(link)
                }
            }
            if (gotLink) return true
        }
    }

    // Generic fallback scraper for unregistered file hosts (HubCloud, GDFlix, VCloud, FastDL, etc.)
    var emitted = false
    runCatching {
        val html = app.get(cleanUrl, referer = referer).text
        val unpacked = if (html.contains("eval(function(p,a,c,k,e,")) getAndUnpack(html) else html
        val streamRegex = Regex("""(https?://[^"'\\\s<>]+(?:\.m3u8|\.mp4|\.mkv)[^"'\\\s<>]*)""")
        val foundUrl = streamRegex.find(unpacked)?.groupValues?.getOrNull(1)?.replace("\\/", "/")
        if (foundUrl != null) {
            callback(
                ExtractorLink(
                    source = "Cloud Host",
                    name = "Cloud Host",
                    url = foundUrl,
                    referer = referer ?: cleanUrl,
                    quality = Qualities.P1080.value,
                    type = if (foundUrl.contains(".m3u8", ignoreCase = true)) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
                )
            )
            emitted = true
        }
    }
    return emitted
}

/**
 * Exact official CloudStream newExtractorLink signature:
 * Initializer receiver is `ExtractorLink` directly!
 */
suspend fun newExtractorLink(
    source: String,
    name: String,
    url: String,
    type: ExtractorLinkType = INFER_TYPE,
    initializer: suspend ExtractorLink.() -> Unit = {}
): ExtractorLink {
    val inferredType = if (url.contains(".m3u8", ignoreCase = true)) ExtractorLinkType.M3U8 else type
    val link = ExtractorLink(
        source = source,
        name = name,
        url = url,
        type = inferredType
    )
    link.initializer()
    return link
}

fun getAndUnpack(string: String): String {
    val unpacker = JsUnpacker(string)
    return if (unpacker.detect()) unpacker.unpack() ?: string else string
}

class JsUnpacker(private val packedJS: String) {
    fun detect(): Boolean {
        val js = packedJS.replace(" ", "")
        return js.contains("eval(function(p,a,c,k,e,")
    }

    fun unpack(): String? {
        return try {
            val regex = Regex("""\}\s*\('(.*)',\s*(\d+),\s*(\d+),\s*'(.*?)'\.split\('\|'\)""", RegexOption.DOT_MATCHES_ALL)
            val match = regex.find(packedJS) ?: return null
            var payload = match.groupValues[1]
            val radix = match.groupValues[2].toIntOrNull() ?: 36
            val count = match.groupValues[3].toIntOrNull() ?: 0
            val symtab = match.groupValues[4].split("|")

            if (symtab.size != count) return null

            fun baseN(num: Int, r: Int): String {
                val chars = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
                if (num == 0) return "0"
                var n = num
                val sb = StringBuilder()
                while (n > 0) {
                    sb.append(chars[n % r])
                    n /= r
                }
                return sb.reverse().toString()
            }

            val lookup = HashMap<String, String>()
            for (i in 0 until count) {
                val key = baseN(i, radix)
                lookup[key] = symtab[i].ifEmpty { key }
            }

            payload = Regex("""\b\w+\b""").replace(payload) { m ->
                lookup[m.value] ?: m.value
            }
            payload.replace("\\'", "'").replace("\\\"", "\"")
        } catch (_: Throwable) {
            null
        }
    }
}

class M3u8Helper {
    companion object {
        suspend fun generateM3u8(
            source: String,
            streamUrl: String,
            referer: String,
            quality: Int? = null,
            headers: Map<String, String> = emptyMap(),
            name: String = source,
            verify: Boolean = true
        ): List<ExtractorLink> {
            val mergedHeaders = buildMap {
                putAll(headers)
                if (referer.isNotBlank() && !containsKey("Referer")) {
                    put("Referer", referer)
                }
            }
            val parsedLinks = mutableListOf<ExtractorLink>()
            runCatching {
                val text = app.get(streamUrl, headers = mergedHeaders).text
                val lines = text.lines()
                var pendingQuality = quality ?: Qualities.P1080.value
                for (line in lines) {
                    val trimmed = line.trim()
                    if (trimmed.startsWith("#EXT-X-STREAM-INF")) {
                        val resMatch = Regex("""RESOLUTION=\d+x(\d+)""").find(trimmed)
                        val h = resMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
                        if (h != null) pendingQuality = h
                    } else if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                        val resolvedUrl = if (trimmed.startsWith("http")) {
                            trimmed
                        } else {
                            val base = streamUrl.substringBeforeLast("/")
                            "$base/$trimmed"
                        }
                        parsedLinks.add(
                            ExtractorLink(
                                source = source,
                                name = "$name ${pendingQuality}p",
                                url = resolvedUrl,
                                referer = referer,
                                quality = pendingQuality,
                                type = ExtractorLinkType.M3U8,
                                headers = mergedHeaders
                            )
                        )
                    }
                }
            }

            return parsedLinks.ifEmpty {
                listOf(
                    ExtractorLink(
                        source = source,
                        name = name,
                        url = streamUrl,
                        referer = referer,
                        quality = quality ?: Qualities.P1080.value,
                        type = ExtractorLinkType.M3U8,
                        headers = mergedHeaders
                    )
                )
            }
        }
    }
}


object ShortLink {
    suspend fun unshorten(url: String): String {
        return runCatching {
            app.get(url, allowRedirects = true).url
        }.getOrDefault(url)
    }
}
