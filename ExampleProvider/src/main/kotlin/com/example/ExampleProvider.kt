package com.example

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.ExtractorLink
import org.json.JSONObject
import java.net.URLEncoder

class ExampleProvider : MainAPI() {
    override var mainUrl = "https://archive.org"
    override var name = "CP Movies"
    override var lang = "en"
    override val hasMainPage = false
    override val supportedTypes = setOf(TvType.Movie)

    override suspend fun search(query: String): List {
        val searchQuery = "mediatype:movies AND (title:\"$query\" OR description:\"$query\")"
        val encodedQuery = URLEncoder.encode(searchQuery, "UTF-8")
        val url = "$mainUrl/advancedsearch.php?q=$encodedQuery&fl[]=identifier&fl[]=title&fl[]=year&rows=30&page=1&output=json"
        val response = app.get(url).text
        val docs = JSONObject(response).getJSONObject("response").getJSONArray("docs")
        return (0 until docs.length()).mapNotNull { index ->
            val item = docs.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("identifier").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = item.optString("title", id)
            val year = item.optString("year").toIntOrNull()
            newMovieSearchResponse(title, "$mainUrl/details/$id") {
                posterUrl = "$mainUrl/services/img/$id"
                this.year = year
            }
        }
    }

    override suspend fun load(url: String): LoadResponse? {
        val id = url.substringAfterLast("/")
        val metadata = JSONObject(app.get("$mainUrl/metadata/$id").text)
        val title = metadata.optString("title", id)
        val description = metadata.optString("description").takeIf { it.isNotBlank() }
        val year = metadata.optString("year").toIntOrNull()
        return newMovieLoadResponse(title, url, TvType.Movie, id) {
            posterUrl = "$mainUrl/services/img/$id"
            plot = description
            this.year = year
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean = false
}
