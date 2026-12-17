package com.lagradost.cloudstream3

import java.util.Base64
import com.fasterxml.jackson.databind.json.JsonMapper
import com.lagradost.nicehttp.Requests
import com.lagradost.nicehttp.ResponseParser
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.reflect.KClass

const val USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/129.0.0.0 Safari/537.36"

@JvmName("getMapper")
fun internalMainActivityGetMapper(): JsonMapper = mapper

val jsonResponseParser = object : ResponseParser {
    override fun <T : Any> parse(text: String, kClass: KClass<T>): T {
        return mapper.readValue(text, kClass.java)
    }

    override fun <T : Any> parseSafe(text: String, kClass: KClass<T>): T? {
        return try {
            mapper.readValue(text, kClass.java)
        } catch (_: Throwable) {
            null
        }
    }

    override fun writeValueAsString(obj: Any): String {
        return mapper.writeValueAsString(obj)
    }
}

var app: Requests = Requests(responseParser = jsonResponseParser)

var insecureApp: Requests = app

inline fun <reified T> parseJson(text: String): T {
    return mapper.readValue(text, T::class.java)
}

inline fun <reified T> tryParseJson(text: String?): T? {
    if (text.isNullOrBlank()) return null
    return runCatching { mapper.readValue(text, T::class.java) }.getOrNull()
}

fun getQualityFromName(qualityName: String?): SearchQuality? {
    if (qualityName.isNullOrBlank()) return null
    val q = qualityName.uppercase().replace(" ", "").replace("-", "")
    return when {
        q.contains("2160") || q.contains("4K") -> SearchQuality.FourK
        q.contains("UHD") -> SearchQuality.UHD
        q.contains("1080") || q.contains("FHD") -> SearchQuality.HD
        q.contains("720") || q.contains("HD") -> SearchQuality.HD
        q.contains("BLURAY") || q.contains("BDRIP") -> SearchQuality.BlueRay
        q.contains("WEBRIP") || q.contains("WEBDL") -> SearchQuality.WebRip
        q.contains("HDR") -> SearchQuality.HDR
        q.contains("480") || q.contains("SD") -> SearchQuality.SD
        q.contains("HDCAM") -> SearchQuality.HdCam
        q.contains("CAM") -> SearchQuality.Cam
        q.contains("DVD") -> SearchQuality.DVD
        q.contains("HQ") -> SearchQuality.HQ
        else -> null
    }
}

fun getEpisodeFromName(name: String?): Int? {
    if (name.isNullOrBlank()) return null
    val patterns = listOf(
        Regex("""(?:ep|episode|e)\s*0*(\d+)""", RegexOption.IGNORE_CASE),
        Regex("""s\d+\s*e0*(\d+)""", RegexOption.IGNORE_CASE),
        Regex("""\b0*(\d+)\b""")
    )
    for (p in patterns) {
        val m = p.find(name)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (m != null) return m
    }
    return null
}

fun getSeasonFromName(name: String?): Int? {
    if (name.isNullOrBlank()) return null
    val p = Regex("""(?:season|s)\s*0*(\d+)""", RegexOption.IGNORE_CASE)
    return p.find(name)?.groupValues?.getOrNull(1)?.toIntOrNull()
}

fun String.fixUrl(mainUrl: String): String {
    if (this.isEmpty()) return ""
    if (this.startsWith("http://") || this.startsWith("https://")) return this
    val base = mainUrl.trimEnd('/')
    return when {
        this.startsWith("//") -> "https:$this"
        this.startsWith("/") -> "$base$this"
        else -> "$base/$this"
    }
}

fun String?.fixUrlNull(mainUrl: String): String? {
    if (this.isNullOrBlank()) return null
    return this.fixUrl(mainUrl)
}

fun logError(throwable: Throwable) {
    throwable.printStackTrace()
}

fun <T> normalSafeApiCall(apiCall: () -> T): T? {
    return try {
        apiCall()
    } catch (e: Throwable) {
        logError(e)
        null
    }
}

suspend fun <T> safeApiCall(apiCall: suspend () -> T): T? {
    return try {
        apiCall()
    } catch (e: Throwable) {
        logError(e)
        null
    }
}

fun base64Decode(string: String): String {
    return String(Base64.getDecoder().decode(string), StandardCharsets.UTF_8)
}

fun base64DecodeArray(string: String): ByteArray {
    return Base64.getDecoder().decode(string)
}

fun base64Encode(array: ByteArray): String {
    return Base64.getEncoder().encodeToString(array)
}

fun String.encodeUri(): String = URLEncoder.encode(this, "UTF-8")

fun String.decodeUri(): String = URLDecoder.decode(this, "UTF-8")

fun isJson(input: String?): Boolean {
    val s = input?.trim() ?: return false
    return (s.startsWith("{") && s.endsWith("}")) || (s.startsWith("[") && s.endsWith("]"))
}

fun String?.toRatingInt(): Int? {
    if (this.isNullOrBlank()) return null
    val num = this.trim().toDoubleOrNull() ?: return null
    return if (num <= 10.0) (num * 1000).toInt() else num.toInt()
}


