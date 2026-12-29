package com.example

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.ExtractorLink
import java.net.URLEncoder

class ExampleProvider : MainAPI() {
    override var mainUrl = "https://archive.org"
    override var name = "CP Movies"
    override var lang = "en"
    override val hasMainPage = false
    override val supportedTypes = setOf(TvType.Movie)

    override suspend fun search(query: String): List&lt;SearchResponse&gt; {
        val q = URLEncoder.encode(
            """mediatype:movies AND (title:"$query" OR description:"$query")""",
            "UTF-8"
        )
        val url = "$mainUrl/advancedsearch.php?q=$q&amp;fl[]=identifier&amp;fl[]=title&amp;fl[]=year&amp;rows=30&amp;page=1&amp;output=json"
        val response = app.get(url).text
        val docs = Regex(
            """"docs"\s*:\s*\[(.*?)]""",
            RegexOption.DOT_MATCHES_ALL
        ).find(response)?.groupValues?.get(1) ?: return emptyList()
        return Regex("""\{(.*?)}""", RegexOption.DOT_MATCHES_ALL)
            .findAll(docs)
            .mapNotNull { match ->
                val obj = match.value
                fun field(key: String): String? {
                    return Regex(""""$key"\s*:\s*"([^"]*)"""")
                        .find(obj)?.groupValues?.get(1)
                }
                val id = field("identifier") ?: return@mapNotNull null
                val title = field("title") ?: id
                val year = field("year")?.toIntOrNull()
                newMovieSearchResponse(
                    title,
                    "$mainUrl/details/$id"
                ) {
                    posterUrl = "$mainUrl/services/img/$id"
                    this.year = year
                }
            }.toList()
    }

    override suspend fun load(url: String): LoadResponse? {
        val id = url.substringAfterLast("/")
        val metadata = app.get("$mainUrl/metadata/$id").text
        fun field(key: String): String? {
            return Regex(""""$key"\s*:\s*"([^"]*)"""")
                .find(metadata)?.groupValues?.get(1)
        }
        val title = field("title") ?: id
        val description = field("description")
        val year = field("year")?.toIntOrNull()
        return newMovieLoadResponse(
            title,
            url,
            TvType.Movie,
            id
        ) {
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
    ): Boolean {
        return false
    }
                         }
