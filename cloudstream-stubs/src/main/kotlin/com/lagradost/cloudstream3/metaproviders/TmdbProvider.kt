package com.lagradost.cloudstream3.metaproviders

import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.ProviderType
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.mapper
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import org.json.JSONObject
import java.net.URLEncoder

data class TmdbLink(
    val imdbID: String? = null,
    val tmdbID: Int? = null,
    val episode: Int? = null,
    val season: Int? = null,
    val movieName: String? = null,
    val isAnime: Boolean = false
) {
    fun toJson(): String = mapper.writeValueAsString(this)
}

open class TmdbProvider : MainAPI() {
    override val providerType: ProviderType = ProviderType.MetaProvider
    open var useMetaLoadResponse: Boolean = false
    open var apiKey: String = "398c2f30f753eaa419d08f798a714873"

    private val tmdbApi = "https://api.themoviedb.org/3"
    private val imgBase = "https://image.tmdb.org/t/p/w500"

    override val hasMainPage: Boolean = true
    override val mainPage: List<MainPageData> = mainPageOf(
        "trending/movie/week" to "Trending Movies",
        "trending/tv/week" to "Trending Series",
        "discover/movie?with_original_language=hi&sort_by=popularity.desc" to "Popular Hindi Movies"
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? {
        val sep = if (request.data.contains("?")) "&" else "?"
        val url = "$tmdbApi/${request.data}${sep}api_key=$apiKey&page=$page"
        val body = runCatching { app.get(url).text }.getOrNull() ?: return null
        val results = runCatching { JSONObject(body).optJSONArray("results") }.getOrNull() ?: return null
        val isTvFeed = request.data.contains("/tv/")
        val items = buildList {
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val id = obj.optInt("id", 0)
                if (id == 0) continue
                val mediaType = obj.optString("media_type").ifBlank { if (isTvFeed) "tv" else "movie" }
                if (mediaType != "movie" && mediaType != "tv") continue
                val poster = obj.optString("poster_path").takeIf { it.isNotBlank() }?.let { "$imgBase$it" }
                if (mediaType == "movie") {
                    val title = obj.optString("title").ifBlank { obj.optString("original_title") }
                    val yr = obj.optString("release_date").take(4).toIntOrNull()
                    add(
                        newMovieSearchResponse(title, "https://www.themoviedb.org/movie/$id", TvType.Movie, fix = false) {
                            this.posterUrl = poster
                            this.year = yr
                        }
                    )
                } else {
                    val title = obj.optString("name").ifBlank { obj.optString("original_name") }
                    val yr = obj.optString("first_air_date").take(4).toIntOrNull()
                    add(
                        newTvSeriesSearchResponse(title, "https://www.themoviedb.org/tv/$id", TvType.TvSeries, fix = false) {
                            this.posterUrl = poster
                            this.year = yr
                        }
                    )
                }
            }
        }
        return HomePageResponse(listOf(HomePageList(request.name.ifBlank { "Trending" }, items)), hasNext = page < 5)
    }

    override suspend fun search(query: String): List<SearchResponse>? {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val enc = URLEncoder.encode(clean, "UTF-8")
        val body = runCatching {
            app.get("$tmdbApi/search/multi?api_key=$apiKey&query=$enc").text
        }.getOrNull() ?: return emptyList()

        return runCatching {
            val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
            buildList {
                for (i in 0 until results.length()) {
                    val obj = results.optJSONObject(i) ?: continue
                    val type = obj.optString("media_type")
                    if (type != "movie" && type != "tv") continue
                    val id = obj.optInt("id", 0)
                    if (id == 0) continue
                    val poster = obj.optString("poster_path").takeIf { it.isNotBlank() }?.let { "$imgBase$it" }
                    if (type == "movie") {
                        val title = obj.optString("title").ifBlank { obj.optString("original_title") }
                        val yr = obj.optString("release_date").take(4).toIntOrNull()
                        add(
                            newMovieSearchResponse(title, "https://www.themoviedb.org/movie/$id", TvType.Movie, fix = false) {
                                this.posterUrl = poster
                                this.year = yr
                            }
                        )
                    } else {
                        val title = obj.optString("name").ifBlank { obj.optString("original_name") }
                        val yr = obj.optString("first_air_date").take(4).toIntOrNull()
                        add(
                            newTvSeriesSearchResponse(title, "https://www.themoviedb.org/tv/$id", TvType.TvSeries, fix = false) {
                                this.posterUrl = poster
                                this.year = yr
                            }
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    override suspend fun load(url: String): LoadResponse? {
        val isTv = url.contains("/tv/", ignoreCase = true)
        val idMatch = Regex("""/(?:movie|tv)/(\d+)""").find(url)
        val tmdbId = idMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return null

        return if (!isTv) {
            val body = runCatching {
                app.get("$tmdbApi/movie/$tmdbId?api_key=$apiKey").text
            }.getOrNull() ?: return null
            val obj = JSONObject(body)
            val title = obj.optString("title").ifBlank { obj.optString("original_title", "Movie") }
            val imdbId = obj.optString("imdb_id").takeIf { it.isNotBlank() }
            val poster = obj.optString("poster_path").takeIf { it.isNotBlank() }?.let { "$imgBase$it" }
            val linkJson = TmdbLink(
                imdbID = imdbId,
                tmdbID = tmdbId,
                movieName = title
            ).toJson()
            newMovieLoadResponse(title, url, TvType.Movie, linkJson) {
                this.posterUrl = poster
                this.year = obj.optString("release_date").take(4).toIntOrNull()
                this.plot = obj.optString("overview")
                this.tmdbId = tmdbId
                if (imdbId != null) this.imdbUrl = "https://www.imdb.com/title/$imdbId"
            }
        } else {
            val body = runCatching {
                app.get("$tmdbApi/tv/$tmdbId?api_key=$apiKey&append_to_response=external_ids").text
            }.getOrNull() ?: return null
            val obj = JSONObject(body)
            val title = obj.optString("name").ifBlank { obj.optString("original_name", "Series") }
            val imdbId = obj.optJSONObject("external_ids")?.optString("imdb_id")?.takeIf { it.isNotBlank() }
            val poster = obj.optString("poster_path").takeIf { it.isNotBlank() }?.let { "$imgBase$it" }
            val seasonsArr = obj.optJSONArray("seasons")
            val episodes = mutableListOf<Episode>()
            if (seasonsArr != null) {
                for (i in 0 until seasonsArr.length()) {
                    val sObj = seasonsArr.optJSONObject(i) ?: continue
                    val sNum = sObj.optInt("season_number", 0)
                    val epCount = sObj.optInt("episode_count", 0)
                    if (sNum <= 0 || epCount <= 0) continue
                    for (epNum in 1..epCount.coerceAtMost(60)) {
                        val linkJson = TmdbLink(
                            imdbID = imdbId,
                            tmdbID = tmdbId,
                            season = sNum,
                            episode = epNum,
                            movieName = title
                        ).toJson()
                        episodes.add(
                            Episode(
                                data = linkJson,
                                name = "S$sNum E$epNum",
                                season = sNum,
                                episode = epNum
                            )
                        )
                    }
                }
            }
            newTvSeriesLoadResponse(title, url, TvType.TvSeries, episodes) {
                this.posterUrl = poster
                this.year = obj.optString("first_air_date").take(4).toIntOrNull()
                this.plot = obj.optString("overview")
                this.tmdbId = tmdbId
                if (imdbId != null) this.imdbUrl = "https://www.imdb.com/title/$imdbId"
            }
        }
    }
}
