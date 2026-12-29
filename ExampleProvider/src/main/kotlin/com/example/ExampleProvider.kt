package com.example

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class ExampleProvider : MainAPI() {
    override var mainUrl = "https://net52.cc"
    override var name = "NetMirror"
    override var lang = "en"
    override val hasMainPage = false
    override val supportedTypes = setOf(TvType.Movie)

    private val ajaxHeaders = mapOf("X-Requested-With" to "XMLHttpRequest")

    override suspend fun search(query: String): List<SearchResponse> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "$mainUrl/search.php?s=$encoded"
        val root = JSONObject(app.get(url, headers = ajaxHeaders, referer = "$mainUrl/").text)
        val results = root.optJSONArray("searchResult") ?: JSONArray()
        return (0 until results.length()).mapNotNull { index ->
            val item = results.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = item.optString("t").ifBlank { id }
            newMovieSearchResponse(title, "$mainUrl/post.php?id=$id") {
                posterUrl = "https://imgcdn.kim/poster/v/$id.jpg"
            }
        }
    }

    override suspend fun load(url: String): LoadResponse? {
        val id = url.substringAfter("id=").substringBefore("&")
        if (id.isBlank()) return null
        val root = JSONObject(app.get("$mainUrl/post.php?id=$id", headers = ajaxHeaders, referer = "$mainUrl/").text)
        val title = root.optString("title").ifBlank { id }
        val description = root.optString("desc").takeIf { it.isNotBlank() }
        val year = root.optString("year").toIntOrNull()
        return newMovieLoadResponse(title, url, TvType.Movie, id) {
            posterUrl = "https://imgcdn.kim/poster/v/$id.jpg"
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
        val id = data
        val playlistText = app.get(
            "$mainUrl/mobile/playlist.php?id=$id",
            headers = ajaxHeaders,
            referer = "$mainUrl/"
        ).text
        val playlist = JSONArray(playlistText)
        var found = false
        for (i in 0 until playlist.length()) {
            val item = playlist.optJSONObject(i) ?: continue
            val sources = item.optJSONArray("sources") ?: JSONArray()
            for (j in 0 until sources.length()) {
                val source = sources.optJSONObject(j) ?: continue
                val file = source.optString("file").takeIf { it.isNotBlank() } ?: continue
                val label = source.optString("label").ifBlank { "NetMirror" }
                callback(
                    newExtractorLink(name, label, file, type = ExtractorLinkType.M3U8) {
                        referer = "$mainUrl/"
                    }
                )
                found = true
            }
            val tracks = item.optJSONArray("tracks") ?: JSONArray()
            for (j in 0 until tracks.length()) {
                val track = tracks.optJSONObject(j) ?: continue
                if (track.optString("kind") == "captions") {
                    val file = track.optString("file").takeIf { it.isNotBlank() } ?: continue
                    subtitleCallback(newSubtitleFile(track.optString("label").ifBlank { "字幕" }, file))
                }
            }
        }
        return found
    }
}
