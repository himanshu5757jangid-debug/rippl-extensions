package com.lagradost.cloudstream3

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.json.JsonMapper
import com.fasterxml.jackson.module.kotlin.KotlinModule
import com.lagradost.cloudstream3.utils.ExtractorLink
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Locale

/**
 * Exact official CloudStream JsonMapper:
 * Generates MainAPIKt.getMapper()Lcom/fasterxml/jackson/databind/json/JsonMapper;
 */
val mapper: JsonMapper = JsonMapper.builder()
    .addModule(KotlinModule.Builder().build())
    .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
    .build()

class ErrorLoadingException(message: String? = null) : Exception(message)

enum class VPNStatus {
    None,
    MightBeNeeded,
    Torrent
}

enum class ProviderType {
    DirectProvider,
    MetaProvider
}

enum class TvType {
    Movie,
    AnimeMovie,
    TvSeries,
    Cartoon,
    Anime,
    OVA,
    Torrent,
    Documentary,
    AsianDrama,
    Live,
    NSFW,
    Others,
    Music,
    AudioBook,
    CustomMedia
}

enum class DubStatus(val id: Int) {
    None(-1),
    Dubbed(1),
    Subbed(0)
}

enum class ShowStatus {
    Completed,
    Ongoing
}

enum class ActorRole {
    Main,
    Supporting,
    Background
}

data class Actor(
    val name: String,
    val image: String? = null
)

data class ActorData(
    val actor: Actor,
    val role: ActorRole? = null,
    val roleString: String? = null,
    val voiceActor: Actor? = null
)

data class NextAiring(
    val episode: Int,
    val unixTime: Long,
    val season: Int? = null
)

data class Score(val value: Int) {
    fun toDouble(max: Int = 10): Double = (value.toDouble() / 1000.0) * (max.toDouble() / 10.0)
    fun toFloat(max: Int = 10): Float = toDouble(max).toFloat()

    companion object {
        fun from10(value: Double?): Score? = value?.let { Score((it * 1000.0).toInt()) }
        fun from10(value: Float?): Score? = value?.let { Score((it * 1000.0f).toInt()) }
        fun from10(value: String?): Score? = value?.trim()?.toDoubleOrNull()?.let { from10(it) }
        fun from100(value: Int?): Score? = value?.let { Score(it * 100) }
        fun from(value: String?, max: Int = 10): Score? {
            val d = value?.trim()?.toDoubleOrNull() ?: return null
            return Score(((d / max.toDouble()) * 10000.0).toInt())
        }
    }
}

enum class SearchQuality {
    Cam,
    CamRip,
    HdCam,
    Telesync,
    Workprint,
    Telecine,
    HQ,
    HD,
    HDR,
    BlueRay,
    DVD,
    SD,
    FourK,
    UHD,
    SDR,
    WebRip
}

fun getQualityFromString(str: String?): SearchQuality? = getQualityFromName(str)

interface SearchResponse {
    val name: String
    val url: String
    val apiName: String
    var type: TvType?
    var posterUrl: String?
    var posterHeaders: Map<String, String>?
    var id: Int?
    var quality: SearchQuality?
    var score: Score?
}

data class SearchResponseList(
    val items: List<SearchResponse>,
    val hasNext: Boolean = true
) : List<SearchResponse> by items

/**
 * Official CloudStream paginated search helpers (covers Boolean?, Boolean, and $default signatures)
 */
fun newSearchResponseList(
    list: List<SearchResponse>,
    hasNext: Boolean? = null
): SearchResponseList = SearchResponseList(list, hasNext ?: list.isNotEmpty())

fun newSearchResponseList(
    list: List<SearchResponse>,
    hasNext: Boolean
): SearchResponseList = SearchResponseList(list, hasNext)

fun List<SearchResponse>.toNewSearchResponseList(
    hasNext: Boolean? = null
): SearchResponseList = SearchResponseList(this, hasNext ?: this.isNotEmpty())

fun List<SearchResponse>.toNewSearchResponseList(
    hasNext: Boolean
): SearchResponseList = SearchResponseList(this, hasNext)

fun SearchResponse.addPoster(url: String?, headers: Map<String, String>? = null) {
    this.posterUrl = url
    this.posterHeaders = headers
}

fun SearchResponse.addQuality(qualityName: String?) {
    this.quality = getQualityFromName(qualityName)
}

data class MovieSearchResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType? = TvType.Movie,
    override var posterUrl: String? = null,
    var year: Int? = null,
    override var id: Int? = null,
    override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var score: Score? = null
) : SearchResponse

data class TvSeriesSearchResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType? = TvType.TvSeries,
    override var posterUrl: String? = null,
    var year: Int? = null,
    var episodes: Int? = null,
    override var id: Int? = null,
    override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var score: Score? = null
) : SearchResponse

data class AnimeSearchResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType? = TvType.Anime,
    override var posterUrl: String? = null,
    var year: Int? = null,
    var dubStatus: Set<DubStatus>? = null,
    var episodes: Map<DubStatus, Int>? = null,
    override var id: Int? = null,
    override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var score: Score? = null
) : SearchResponse

data class LiveSearchResponse(
    override val name: String,
    override val url: String,
    override val apiName: String,
    override var type: TvType? = TvType.Live,
    override var posterUrl: String? = null,
    override var id: Int? = null,
    override var quality: SearchQuality? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var score: Score? = null,
    var lang: String? = null
) : SearchResponse

data class HomePageList(
    val name: String,
    val list: List<SearchResponse>,
    val isHorizontalImages: Boolean = false
)

data class HomePageResponse(
    val items: List<HomePageList>,
    val hasNext: Boolean = false
)

data class MainPageRequest(
    val name: String,
    val data: String,
    val horizontalImages: Boolean = false
)

data class MainPageData(
    val name: String,
    val data: String,
    val horizontalImages: Boolean = false
)

fun mainPageOf(vararg elements: Pair<String, String>): List<MainPageData> {
    return elements.map { MainPageData(name = it.second, data = it.first) }
}

data class Episode(
    val data: String,
    var name: String? = null,
    var season: Int? = null,
    var episode: Int? = null,
    var posterUrl: String? = null,
    var rating: Int? = null,
    var score: Score? = null,
    var description: String? = null,
    var date: Long? = null,
    var runTime: Int? = null
)

fun Episode.addDate(dateStr: String?, format: String = "yyyy-MM-dd") {
    if (dateStr.isNullOrBlank()) return
    runCatching {
        val sdf = SimpleDateFormat(format, Locale.US)
        this.date = sdf.parse(dateStr)?.time
    }
}

interface LoadResponse {
    var name: String
    var url: String
    var apiName: String
    var type: TvType
    var posterUrl: String?
    var backgroundPosterUrl: String?
    var year: Int?
    var plot: String?
    var rating: Int?
    var score: Score?
    var tags: List<String>?
    var duration: Int?
    var recommendations: List<SearchResponse>?
    var posterHeaders: Map<String, String>?
    var actors: List<ActorData>?
    var comingSoon: Boolean
    var imdbUrl: String?
    var tmdbId: Int?
    var trailers: MutableList<String>
    var syncData: MutableMap<String, String>

    companion object {
        fun LoadResponse.addActors(actors: List<String>?) {
            this.actors = actors?.map { ActorData(Actor(it)) }
        }

        @JvmName("addActorsPair")
        fun LoadResponse.addActors(actors: List<Pair<String, String?>>?) {
            this.actors = actors?.map { ActorData(Actor(it.first, it.second)) }
        }

        fun LoadResponse.addActorNames(actors: List<String>?) {
            this.actors = actors?.map { ActorData(Actor(it)) }
        }

        fun LoadResponse.addActorsOnly(actors: List<String>?) {
            this.actors = actors?.map { ActorData(Actor(it)) }
        }

        @JvmName("addActorsActor")
        fun LoadResponse.addActors(actors: List<Actor>?) {
            this.actors = actors?.map { ActorData(it) }
        }

        fun LoadResponse.addTrailer(trailerUrl: String?, referer: String? = null, addRaw: Boolean = false) {
            if (!trailerUrl.isNullOrBlank()) {
                trailers.add(trailerUrl)
            }
        }

        @JvmName("addTrailerList")
        fun LoadResponse.addTrailer(trailerUrls: List<String>?, referer: String? = null, addRaw: Boolean = false) {
            trailerUrls?.filter { it.isNotBlank() }?.let { trailers.addAll(it) }
        }

        fun LoadResponse.addRating(ratingStr: String?) {
            this.score = Score.from10(ratingStr)
            this.rating = this.score?.value
        }

        fun LoadResponse.addPlot(plot: String?) {
            if (!plot.isNullOrBlank()) this.plot = plot
        }

        fun LoadResponse.addPoster(url: String?, headers: Map<String, String>? = null) {
            if (!url.isNullOrBlank()) this.posterUrl = url
            if (headers != null) this.posterHeaders = headers
        }

        fun LoadResponse.addYear(year: Int?) {
            if (year != null) this.year = year
        }

        fun LoadResponse.addYear(year: String?) {
            this.year = year?.let { Regex("""\b(19|20)\d{2}\b""").find(it)?.value?.toIntOrNull() }
        }

        fun LoadResponse.addTags(tags: List<String>?) {
            if (!tags.isNullOrEmpty()) this.tags = tags
        }

        fun LoadResponse.addImdbId(imdbId: String?) {
            if (!imdbId.isNullOrBlank()) {
                this.imdbUrl = "https://www.imdb.com/title/$imdbId"
                this.syncData["imdb"] = imdbId
            }
        }

        fun LoadResponse.addImdbUrl(url: String?) {
            if (!url.isNullOrBlank()) {
                this.imdbUrl = url
            }
        }

        fun LoadResponse.addTMDbId(tmdbId: String?) {
            this.tmdbId = tmdbId?.toIntOrNull()
            if (!tmdbId.isNullOrBlank()) this.syncData["tmdb"] = tmdbId
        }

        fun LoadResponse.addAniListId(id: Int?) {
            if (id != null) this.syncData["anilist"] = id.toString()
        }

        fun LoadResponse.addMalId(id: Int?) {
            if (id != null) this.syncData["mal"] = id.toString()
        }

        fun LoadResponse.addSimklId(id: Int?) {
            if (id != null) this.syncData["simkl"] = id.toString()
        }

        fun LoadResponse.addKitsuId(id: String?) {
            if (!id.isNullOrBlank()) this.syncData["kitsu"] = id
        }

        fun LoadResponse.addScore(scoreStr: String?) {
            this.score = Score.from10(scoreStr)
            this.rating = this.score?.value
        }

        fun LoadResponse.addDuration(input: String?) {
            if (input.isNullOrBlank()) return
            val mins = Regex("""(\d+)""").find(input)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (mins != null) this.duration = mins
        }
    }
}

data class MovieLoadResponse(
    override var name: String,
    override var url: String,
    override var apiName: String,
    override var type: TvType = TvType.Movie,
    var dataUrl: String,
    override var posterUrl: String? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override var rating: Int? = null,
    override var score: Score? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false,
    override var imdbUrl: String? = null,
    override var tmdbId: Int? = null,
    override var trailers: MutableList<String> = mutableListOf(),
    override var syncData: MutableMap<String, String> = mutableMapOf()
) : LoadResponse

data class TvSeriesLoadResponse(
    override var name: String,
    override var url: String,
    override var apiName: String,
    override var type: TvType = TvType.TvSeries,
    var episodes: List<Episode>,
    override var posterUrl: String? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    var showStatus: ShowStatus? = null,
    override var rating: Int? = null,
    override var score: Score? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false,
    override var imdbUrl: String? = null,
    override var tmdbId: Int? = null,
    override var trailers: MutableList<String> = mutableListOf(),
    override var syncData: MutableMap<String, String> = mutableMapOf(),
    var nextAiring: NextAiring? = null
) : LoadResponse

data class AnimeLoadResponse(
    var engName: String? = null,
    var japName: String? = null,
    override var name: String,
    override var url: String,
    override var apiName: String,
    override var type: TvType = TvType.Anime,
    var episodes: MutableMap<DubStatus, List<Episode>> = mutableMapOf(),
    var showStatus: ShowStatus? = null,
    override var posterUrl: String? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    var synonyms: List<String>? = null,
    override var rating: Int? = null,
    override var score: Score? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false,
    override var imdbUrl: String? = null,
    override var tmdbId: Int? = null,
    override var trailers: MutableList<String> = mutableListOf(),
    override var syncData: MutableMap<String, String> = mutableMapOf()
) : LoadResponse

fun AnimeLoadResponse.addEpisodes(status: DubStatus, episodes: List<Episode>?) {
    if (episodes != null) {
        this.episodes[status] = episodes
    }
}

data class SubtitleFile(
    val lang: String,
    val url: String,
    val headers: Map<String, String>? = null
)

open class MainAPI {
    open var name: String = "NONE"
    open var mainUrl: String = "NONE"
    open var lang: String = "en"
    open val hasMainPage: Boolean = false
    open val hasQuickSearch: Boolean = false
    open val hasDownloadSupport: Boolean = true
    open val hasChromecastSupport: Boolean = true
    open val vpnStatus: VPNStatus = VPNStatus.None
    open val providerType: ProviderType = ProviderType.DirectProvider
    open val instantLinkLoading: Boolean = false
    open val sequentialMainPage: Boolean = false
    open val sequentialMainPageDelay: Long = 0L
    open val sequentialMainPageScrollDelay: Long = 0L
    open val supportedTypes: Set<TvType> = setOf(TvType.Movie, TvType.TvSeries)
    open val supportedSyncNames: Set<com.lagradost.cloudstream3.syncproviders.SyncIdName> = emptySet()
    open val mainPage: List<MainPageData> = emptyList()

    open suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null
    open suspend fun search(query: String): List<SearchResponse>? = emptyList()
    open suspend fun search(query: String, page: Int): SearchResponseList? {
        val items = search(query).orEmpty()
        return SearchResponseList(items, hasNext = false)
    }
    open suspend fun quickSearch(query: String): List<SearchResponse>? = search(query)
    open suspend fun load(url: String): LoadResponse? = null
    open suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean = false
}

// ==============================================================================
// TOP-LEVEL EXTENSION FUNCTIONS IN MainAPI.kt -> Compiled to MainAPIKt.*
// ==============================================================================

fun MainAPI.fixUrl(url: String): String {
    if (url.isEmpty()) return ""
    if (url.startsWith("http://") || url.startsWith("https://")) return url
    val trimmedMain = mainUrl.trimEnd('/')
    return if (url.startsWith("//")) "https:$url"
    else if (url.startsWith("/")) "$trimmedMain$url"
    else "$trimmedMain/$url"
}

fun MainAPI.fixUrlNull(url: String?): String? {
    if (url.isNullOrBlank()) return null
    return fixUrl(url)
}

fun MainAPI.newMovieSearchResponse(
    name: String,
    url: String,
    type: TvType = TvType.Movie,
    fix: Boolean = true,
    initializer: MovieSearchResponse.() -> Unit = {}
): MovieSearchResponse {
    val res = MovieSearchResponse(
        name = name,
        url = if (fix) fixUrl(url) else url,
        apiName = this.name,
        type = type
    )
    res.initializer()
    return res
}

fun MainAPI.newTvSeriesSearchResponse(
    name: String,
    url: String,
    type: TvType = TvType.TvSeries,
    fix: Boolean = true,
    initializer: TvSeriesSearchResponse.() -> Unit = {}
): TvSeriesSearchResponse {
    val res = TvSeriesSearchResponse(
        name = name,
        url = if (fix) fixUrl(url) else url,
        apiName = this.name,
        type = type
    )
    res.initializer()
    return res
}

fun MainAPI.newAnimeSearchResponse(
    name: String,
    url: String,
    type: TvType = TvType.Anime,
    fix: Boolean = true,
    initializer: AnimeSearchResponse.() -> Unit = {}
): AnimeSearchResponse {
    val res = AnimeSearchResponse(
        name = name,
        url = if (fix) fixUrl(url) else url,
        apiName = this.name,
        type = type
    )
    res.initializer()
    return res
}

/**
 * Official generic newMovieLoadResponse<T>(..., data: T, ...) -> JVM signature takes Object!
 */
suspend fun <T> MainAPI.newMovieLoadResponse(
    name: String,
    url: String,
    type: TvType,
    data: T,
    initializer: suspend MovieLoadResponse.() -> Unit = {}
): MovieLoadResponse {
    val serializedData = when (data) {
        is String -> data
        null -> ""
        else -> runCatching { mapper.writeValueAsString(data) }.getOrDefault(data.toString())
    }
    val res = MovieLoadResponse(
        name = name,
        url = fixUrl(url),
        apiName = this.name,
        type = type,
        dataUrl = serializedData
    )
    res.initializer()
    return res
}

suspend fun MainAPI.newTvSeriesLoadResponse(
    name: String,
    url: String,
    type: TvType,
    episodes: List<Episode>,
    initializer: suspend TvSeriesLoadResponse.() -> Unit = {}
): TvSeriesLoadResponse {
    val res = TvSeriesLoadResponse(
        name = name,
        url = fixUrl(url),
        apiName = this.name,
        type = type,
        episodes = episodes
    )
    res.initializer()
    return res
}

suspend fun MainAPI.newAnimeLoadResponse(
    name: String,
    url: String,
    type: TvType,
    comingSoonIfNone: Boolean = true,
    initializer: suspend AnimeLoadResponse.() -> Unit = {}
): AnimeLoadResponse {
    val res = AnimeLoadResponse(
        name = name,
        url = fixUrl(url),
        apiName = this.name,
        type = type
    )
    res.initializer()
    return res
}

/**
 * Official newEpisode taking Any (erased to Object)
 */
fun MainAPI.newEpisode(
    data: Any,
    initializer: Episode.() -> Unit = {}
): Episode {
    val dataStr = when (data) {
        is String -> data
        else -> runCatching { mapper.writeValueAsString(data) }.getOrDefault(data.toString())
    }
    val ep = Episode(data = dataStr)
    ep.initializer()
    return ep
}

fun MainAPI.newSubtitleFile(
    lang: String,
    url: String,
    initializer: SubtitleFile.() -> Unit = {}
): SubtitleFile {
    val sub = SubtitleFile(lang = lang, url = url)
    sub.initializer()
    return sub
}

suspend fun newSubtitleFile(
    lang: String,
    url: String,
    initializer: suspend SubtitleFile.() -> Unit = {}
): SubtitleFile {
    val sub = SubtitleFile(lang = lang, url = url)
    sub.initializer()
    return sub
}

// Top-level official CloudStream3 signatures (MainAPIKt.newHomePageResponse without MainAPI receiver)
fun newHomePageResponse(
    list: HomePageList,
    hasNext: Boolean = false
): HomePageResponse = HomePageResponse(listOf(list), hasNext)

fun newHomePageResponse(
    lists: List<HomePageList>,
    hasNext: Boolean = false
): HomePageResponse = HomePageResponse(lists, hasNext)

fun newHomePageResponse(
    name: String,
    list: List<SearchResponse>,
    hasNext: Boolean = false
): HomePageResponse = HomePageResponse(listOf(HomePageList(name, list)), hasNext)

// Extension overloads kept for plugins compiled with receiver call syntax
fun MainAPI.newHomePageResponse(
    list: HomePageList,
    hasNext: Boolean = false
): HomePageResponse = HomePageResponse(listOf(list), hasNext)

fun MainAPI.newHomePageResponse(
    lists: List<HomePageList>,
    hasNext: Boolean = false
): HomePageResponse = HomePageResponse(lists, hasNext)

fun MainAPI.newHomePageResponse(
    name: String,
    list: List<SearchResponse>,
    hasNext: Boolean = false
): HomePageResponse = HomePageResponse(listOf(HomePageList(name, list)), hasNext)

object APIHolder {
    val apis: MutableList<MainAPI> = Collections.synchronizedList(mutableListOf())
    val allProviders: List<MainAPI> get() = apis.toList()

    val unixTime: Long get() = System.currentTimeMillis() / 1000L
    val unixTimeMS: Long get() = System.currentTimeMillis()

    fun getApiFromNameNull(apiName: String?): MainAPI? {
        if (apiName.isNullOrBlank()) return null
        return apis.firstOrNull { it.name.equals(apiName, ignoreCase = true) }
    }

    fun String.capitalize(): String {
        return replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }

    suspend fun getCaptchaToken(url: String, key: String, referer: String? = null): String? = null
}


data class SeasonData(
    val season: Int,
    val name: String? = null,
    val displaySeason: Int? = null
)

fun TvSeriesLoadResponse.addSeasonNames(names: List<SeasonData>) {
    // Metadata helper for season labels
}

@JvmName("addSeasonNamesString")
fun TvSeriesLoadResponse.addSeasonNames(names: List<String>) {
    // Metadata helper for season labels
}

data class LiveStreamLoadResponse(
    override var name: String,
    override var url: String,
    override var apiName: String,
    var dataUrl: String,
    override var posterUrl: String? = null,
    override var year: Int? = null,
    override var plot: String? = null,
    override var type: TvType = TvType.Live,
    override var rating: Int? = null,
    override var score: Score? = null,
    override var tags: List<String>? = null,
    override var duration: Int? = null,
    override var recommendations: List<SearchResponse>? = null,
    override var backgroundPosterUrl: String? = null,
    override var posterHeaders: Map<String, String>? = null,
    override var actors: List<ActorData>? = null,
    override var comingSoon: Boolean = false,
    override var imdbUrl: String? = null,
    override var tmdbId: Int? = null,
    override var trailers: MutableList<String> = mutableListOf(),
    override var syncData: MutableMap<String, String> = mutableMapOf()
) : LoadResponse

fun AnimeSearchResponse.addDubStatus(
    isDub: Boolean,
    isSub: Boolean,
    dubEpisodes: Int? = null,
    subEpisodes: Int? = null
) {
    val set = mutableSetOf<DubStatus>()
    val map = mutableMapOf<DubStatus, Int>()
    if (isDub) {
        set.add(DubStatus.Dubbed)
        if (dubEpisodes != null) map[DubStatus.Dubbed] = dubEpisodes
    }
    if (isSub) {
        set.add(DubStatus.Subbed)
        if (subEpisodes != null) map[DubStatus.Subbed] = subEpisodes
    }
    this.dubStatus = set
    if (map.isNotEmpty()) this.episodes = map
}

fun MainAPI.newLiveSearchResponse(
    name: String,
    url: String,
    type: TvType = TvType.Live,
    fix: Boolean = true,
    initializer: LiveSearchResponse.() -> Unit = {}
): LiveSearchResponse {
    val res = LiveSearchResponse(
        name = name,
        url = if (fix) fixUrl(url) else url,
        apiName = this.name,
        type = type
    )
    res.initializer()
    return res
}

suspend fun MainAPI.newLiveStreamLoadResponse(
    name: String,
    url: String,
    dataUrl: String,
    initializer: suspend LiveStreamLoadResponse.() -> Unit = {}
): LiveStreamLoadResponse {
    val res = LiveStreamLoadResponse(
        name = name,
        url = fixUrl(url),
        apiName = this.name,
        dataUrl = dataUrl
    )
    res.initializer()
    return res
}

fun newEpisode(
    data: Any,
    initializer: Episode.() -> Unit = {}
): Episode {
    val dataStr = when (data) {
        is String -> data
        else -> runCatching { mapper.writeValueAsString(data) }.getOrDefault(data.toString())
    }
    val ep = Episode(data = dataStr)
    ep.initializer()
    return ep
}

fun getDurationFromString(str: String?): Int? {
    if (str.isNullOrBlank()) return null
    val hours = Regex("""(\d+)\s*h""", RegexOption.IGNORE_CASE).find(str)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    val mins = Regex("""(\d+)\s*m""", RegexOption.IGNORE_CASE).find(str)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (hours > 0 || mins != null) return hours * 60 + (mins ?: 0)
    return Regex("""(\d+)""").find(str)?.groupValues?.getOrNull(1)?.toIntOrNull()
}
