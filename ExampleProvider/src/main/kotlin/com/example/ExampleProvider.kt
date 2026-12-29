package com.example

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class OGMoviesProvider : MainAPI() {
    override var mainUrl = "https://archive.org"
    override var name = "OG MOVIES"
    override var lang = "en"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Movie)
    override val mainPage = listOf(
        MainPageData("Public Domain Films", "public-domain", false)
    )

    private val publicDomainQuery =
        """mediatype:movies AND (licenseurl:"http://creativecommons.org/publicdomain/mark/1.0/" OR licenseurl:"https://creativecommons.org/publicdomain/zero/1.0/")"""

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8")

    private fun searchUrl(page: Int, query: String? = null): String {
        val q = if (query.isNullOrBlank()) publicDomainQuery
                else "$publicDomainQuery AND (title:\"$query\" OR description:\"$query\")"
        return "$mainUrl/advancedsearch.php?q=${encode(q)}" +
            "&fl[]=identifier&fl[]=title&fl[]=year&fl[]=description&fl[]=licenseurl" +
            "&rows=30&page=${page.coerceAtLeast(1)}&output=json&sort[]=downloads desc"
    }

    private fun parseResults(text: String): List<SearchResponse> {
        val docs = JSONObject(text).optJSONObject("response")?.optJSONArray("docs")
            ?: JSONArray()
        return (0 until docs.length()).mapNotNull { i ->
            val item = docs.optJSONObject(i) ?: return@mapNotNull null
            val id = item.optString("identifier").takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val title = item.optString("title").ifBlank { return@mapNotNull null }
            val poster = "https://archive.org/services/img/$id"
            newMovieSearchResponse(title, id, TvType.Movie, false) {
                posterUrl = poster
            }
        }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val results = parseResults(app.get(searchUrl(page)).text)
        return newHomePageResponse(request.name, results, results.isNotEmpty())
    }

    override suspend fun search(query: String): List<SearchResponse> {
        if (query.isBlank()) return emptyList()
        return runCatching { parseResults(app.get(searchUrl(1, query)).text) }
            .getOrDefault(emptyList())
    }

    @Suppress("DEPRECATION_ERROR")
    override suspend fun load(url: String): LoadResponse? {
        val root = JSONObject(app.get("$mainUrl/metadata/$url").text)
        val metadata = root.optJSONObject("metadata") ?: return null
        val title = metadata.optString("title").ifBlank { return null }
        val description = metadata.optString("description").takeIf { it.isNotBlank() }
        val year = metadata.optString("year").take(4).toIntOrNull()
        val poster = "https://archive.org/services/img/$url"
        val license = metadata.optString("licenseurl")
        val isAllowed = license.contains("publicdomain/mark/1.0") ||
            license.contains("publicdomain/zero/1.0")
        if (!isAllowed) return null

        return newMovieLoadResponse(title, url, TvType.Movie, url) {
            posterUrl = poster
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
        val metadata = runCatching {
            JSONObject(app.get("$mainUrl/metadata/$data").text)
        }.getOrNull() ?: return false

        val license = metadata.optJSONObject("metadata")?.optString("licenseurl").orEmpty()
        if (!license.contains("publicdomain/mark/1.0") &&
            !license.contains("publicdomain/zero/1.0")) return false

        val files = metadata.optJSONArray("files") ?: return false
        val playable = (0 until files.length()).mapNotNull { i ->
            val file = files.optJSONObject(i) ?: return@mapNotNull null
            val fileName = file.optString("name")
            val lower = fileName.lowercase()
            val isVideo = lower.endsWith(".mp4") || lower.endsWith(".webm") ||
                lower.endsWith(".ogv")
            val size = file.optString("size").toLongOrNull() ?: 0L
            if (!isVideo || size < 1_000_000L) return@mapNotNull null
            fileName
        }

        playable.forEach { fileName ->
            val encodedName = encode(fileName).replace("+", "%20")
            val videoUrl = "$mainUrl/download/$data/$encodedName"
            callback(
                newExtractorLink(
                    source = name,
                    name = fileName.substringAfterLast('/'),
                    url = videoUrl,
                    type = ExtractorLinkType.VIDEO
                ) {
                    this.referer = "$mainUrl/details/$data"
                    this.quality = Qualities.Unknown.value
                }
            )
        }
        return playable.isNotEmpty()
    }
}
