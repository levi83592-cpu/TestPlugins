package com.example

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class OGMoviesProvider : MainAPI() {
    override var mainUrl = "https://v3-cinemeta.strem.io"
    override var name = "OG MOVIES"
    override var lang = "en"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)
    override val mainPage = listOf(
        MainPageData("Popular Movies", "movie", false),
        MainPageData("Popular Series", "series", false)
    )

    private fun catalogUrl(type: String, page: Int, query: String? = null): String {
        val base = "$mainUrl/catalog/$type/top"
        val search = query?.takeIf { it.isNotBlank() }?.let {
            "/search=" + URLEncoder.encode(it, "UTF-8")
        }.orEmpty()
        return "$base$search.json?skip=${(page.coerceAtLeast(1) - 1) * 20}"
    }

    private fun metadataUrl(type: String, id: String) =
        "$mainUrl/meta/$type/$id.json"

    private fun parseMetas(type: String, text: String): List<SearchResponse> {
        val metas = JSONObject(text).optJSONArray("metas") ?: JSONArray()
        return (0 until metas.length()).mapNotNull { index ->
            val item = metas.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = item.optString("name").ifBlank { return@mapNotNull null }
            val poster = item.optString("poster").takeIf { it.startsWith("http") }
            val url = metadataUrl(type, id)

            if (type == "series") {
                newTvSeriesSearchResponse(title, url, TvType.TvSeries, false) {
                    posterUrl = poster
                }
            } else {
                newMovieSearchResponse(title, url, TvType.Movie, false) {
                    posterUrl = poster
                }
            }
        }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val type = if (request.data == "series") "series" else "movie"
        val results = parseMetas(type, app.get(catalogUrl(type, page)).text)
        return newHomePageResponse(request.name, results, results.isNotEmpty())
    }

    override suspend fun search(query: String): List<SearchResponse> {
        if (query.isBlank()) return emptyList()
        val movies = runCatching {
            parseMetas("movie", app.get(catalogUrl("movie", 1, query)).text)
        }.getOrDefault(emptyList())
        val series = runCatching {
            parseMetas("series", app.get(catalogUrl("series", 1, query)).text)
        }.getOrDefault(emptyList())
        return movies + series
    }

    @Suppress("DEPRECATION_ERROR")
    override suspend fun load(url: String): LoadResponse? {
        val type = if (url.contains("/meta/series/")) "series" else "movie"
        val root = JSONObject(app.get(url).text)
        val meta = root.optJSONObject("meta") ?: return null
        val id = meta.optString("id")
        val title = meta.optString("name").ifBlank { return null }
        val poster = meta.optString("poster").takeIf { it.startsWith("http") }
        val background = meta.optString("background").takeIf { it.startsWith("http") }
        val description = meta.optString("description").takeIf { it.isNotBlank() }
        val year = meta.optString("releaseInfo").take(4).toIntOrNull()
        val genres = meta.optJSONArray("genres")?.toStringList() ?: emptyList()

        return if (type == "series") {
            val videos = meta.optJSONArray("videos") ?: JSONArray()
            val episodes = (0 until videos.length()).mapNotNull { index ->
                val video = videos.optJSONObject(index) ?: return@mapNotNull null
                val videoId = video.optString("id")
                if (videoId.isBlank()) return@mapNotNull null
                Episode(
                    data = "",
                    name = video.optString("title").ifBlank { "Episode ${index + 1}" },
                    season = video.optInt("season", 1),
                    episode = video.optInt("episode", index + 1)
                )
            }
            newTvSeriesLoadResponse(title, url, TvType.TvSeries, episodes) {
                posterUrl = poster
                backgroundPosterUrl = background
                plot = description
                this.year = year
                tags = genres
            }
        } else {
            newMovieLoadResponse(title, url, TvType.Movie, "") {
                posterUrl = poster
                backgroundPosterUrl = background
                plot = description
                this.year = year
                tags = genres
            }
        }
    }

    private fun JSONArray.toStringList(): List<String> =
        (0 until length()).mapNotNull { optString(it).takeIf(String::isNotBlank) }

    // Cinemeta provides catalogue metadata, not playable video streams.
    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean = false
}
