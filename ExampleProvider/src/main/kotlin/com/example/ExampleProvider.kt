package com.example

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class OGMoviesProvider : MainAPI() {
    override var mainUrl = "https://net52.cc"
    override var name = "OG MOVIES"
    override var lang = "en"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Movie)
    override val mainPage = listOf(MainPageData("OG MOVIES", "", false))

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        return newHomePageResponse("OG MOVIES", emptyList())
    }

    private val ajaxHeaders = mapOf("X-Requested-With" to "XMLHttpRequest")
    private val cookies = mapOf("ott" to "nf", "hd" to "on")

    private fun unixTime(): Long = System.currentTimeMillis() / 1000L

    override suspend fun search(query: String): List<SearchResponse> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "$mainUrl/search.php?s=$encoded&t=${unixTime()}"
        val root = JSONObject(
            app.get(
                url,
                headers = ajaxHeaders,
                referer = "$mainUrl/tv/home",
                cookies = cookies
            ).text
        )
        val results = root.optJSONArray("searchResult") ?: JSONArray()

        return (0 until results.length()).mapNotNull { index ->
            val item = results.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = item.optString("t").ifBlank { id }

            newMovieSearchResponse(title, "$mainUrl/post.php?id=$id") {
                posterUrl = "https://imgcdn.kim/poster/v/$id.jpg"
                posterHeaders = mapOf("Referer" to "$mainUrl/home")
            }
        }
    }

    override suspend fun load(url: String): LoadResponse? {
        val id = url.substringAfter("id=", "").substringBefore("&")
        if (id.isBlank()) return null

        val root = JSONObject(
            app.get(
                "$mainUrl/post.php?id=$id&t=${unixTime()}",
                headers = ajaxHeaders,
                referer = "$mainUrl/tv/home",
                cookies = cookies
            ).text
        )
        val title = root.optString("title").ifBlank { id }
        val description = root.optString("desc").takeIf { it.isNotBlank() }
        val year = root.optString("year").toIntOrNull()
        val loadData = JSONObject().put("id", id).put("title", title).toString()

        return newMovieLoadResponse(title, url, TvType.Movie, loadData) {
            posterUrl = "https://imgcdn.kim/poster/v/$id.jpg"
            posterHeaders = mapOf("Referer" to "$mainUrl/home")
            plot = description
            this.year = year
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val loadData = JSONObject(data)
        val id = loadData.optString("id")
        val title = URLEncoder.encode(loadData.optString("title"), "UTF-8")
        if (id.isBlank()) return false

        val playlistUrl =
            "$mainUrl/mobile/playlist.php?id=$id&t=$title&tm=${unixTime()}"
        val playlist = JSONArray(
            app.get(
                playlistUrl,
                headers = ajaxHeaders,
                referer = "$mainUrl/",
                cookies = cookies
            ).text
        )

        var found = false
        for (i in 0 until playlist.length()) {
            val item = playlist.optJSONObject(i) ?: continue
            val sources = item.optJSONArray("sources") ?: JSONArray()
            for (j in 0 until sources.length()) {
                val source = sources.optJSONObject(j) ?: continue
                val rawFile = source.optString("file").takeIf { it.isNotBlank() } ?: continue
                val file = if (rawFile.startsWith("http")) rawFile else "$mainUrl/${rawFile.trimStart('/')}"
                val label = source.optString("label").ifBlank { "NetMirror" }

                callback(
                    newExtractorLink(name, label, file, type = ExtractorLinkType.M3U8) {
                        referer = "$mainUrl/"
                        headers = mapOf("Cookie" to "hd=on")
                    }
                )
                found = true
            }

            val tracks = item.optJSONArray("tracks") ?: JSONArray()
            for (j in 0 until tracks.length()) {
                val track = tracks.optJSONObject(j) ?: continue
                if (track.optString("kind") != "captions") continue
                val rawFile = track.optString("file").takeIf { it.isNotBlank() } ?: continue
                val file = if (rawFile.startsWith("http")) rawFile else "$mainUrl/${rawFile.trimStart('/')}"
                subtitleCallback(
                    newSubtitleFile(track.optString("label").ifBlank { "Subtitles" }, file)
                )
            }
        }
        return found
    }
}
