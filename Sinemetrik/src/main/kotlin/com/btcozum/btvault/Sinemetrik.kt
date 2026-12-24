package com.btcozum.btvault

import com.fasterxml.jackson.databind.ObjectMapper
import com.lagradost.cloudstream3.Actor
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.fixUrlNull
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import org.jsoup.nodes.Element
import java.net.URLEncoder

class Sinemetrik : MainAPI() {
    override var mainUrl = "https://www.sinemetrik.com"
    override var name = "Sinemetrik"
    override val hasMainPage = true
    override var lang = "tr"
    override val hasQuickSearch = false
    override val hasChromecastSupport = true
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)

    override val mainPage = mainPageOf(
        "${mainUrl}/filmler?sort=recent" to "Yeni Filmler",
        "${mainUrl}/filmler?sort=popular" to "Popüler Filmler",
        "${mainUrl}/filmler?sort=rating" to "En İyi Filmler",
        "${mainUrl}/diziler?sort=recent" to "Yeni Diziler",
        "${mainUrl}/diziler?sort=popular" to "Popüler Diziler",
        "${mainUrl}/tur/filmler/aksiyon" to "Aksiyon Filmleri",
        "${mainUrl}/tur/filmler/komedi" to "Komedi Filmleri",
        "${mainUrl}/tur/filmler/dram" to "Dram Filmleri",
        "${mainUrl}/tur/filmler/gerilim" to "Gerilim Filmleri",
        "${mainUrl}/tur/filmler/bilim-kurgu" to "Bilim Kurgu",
        "${mainUrl}/tur/filmler/korku" to "Korku",
        "${mainUrl}/tur/filmler/macera" to "Macera",
        "${mainUrl}/tur/filmler/romantik" to "Romantik",
        "${mainUrl}/tur/filmler/animasyon" to "Animasyon",
        "${mainUrl}/tur/filmler/western" to "Western",
        "${mainUrl}/tur/filmler/spor" to "Spor",
        "${mainUrl}/tur/filmler/gelecek" to "Gelecek"
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val document = app.get("${request.data}&page=$page").document
        val items = document.select("article.movie-card, article.tv-card, .movie-card, .tv-card, .content-card, .film-card, .dizi-card").mapNotNull { it.toSearchResponse() }
        if (items.isNotEmpty()) {
            return newHomePageResponse(request.name, items)
        }
        // Fallback: 모든 a[href] 중에서 /film/ veya /dizi/ ile başlayanları al
        val fallbackItems = document.select("a[href]").filter {
            val href = it.attr("href")
            href.contains("/film/") || href.contains("/dizi/")
        }.mapNotNull { it.toSearchResponse() }
        return newHomePageResponse(request.name, fallbackItems)
    }

    private fun Element.toSearchResponse(): SearchResponse? {
        val href = fixUrlNull(this.attr("href")) ?: return null
        val title = this.selectFirst("h1, h2, h3, h4, .title, .movie-title, .film-title")?.text()
            ?: this.attr("title") ?: this.text().takeIf { it.isNotEmpty() } ?: return null
        val cleanTitle = title.trim().takeIf { it.length > 1 } ?: return null
        val posterUrl = fixUrlNull(this.selectFirst("img")?.attr("src"))
            ?: fixUrlNull(this.selectFirst("img")?.attr("data-src"))
        val isSeries = href.contains("/dizi/") || href.contains("/dramalar/")
        return if (isSeries) {
            newTvSeriesSearchResponse(cleanTitle, href, TvType.TvSeries) {
                this.posterUrl = posterUrl
            }
        } else {
            newMovieSearchResponse(cleanTitle, href, TvType.Movie) {
                this.posterUrl = posterUrl
            }
        }
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val response = app.post(
            "${mainUrl}/api/search?q=${URLEncoder.encode(query, "UTF-8")}",
            headers = mapOf(
                "X-Requested-With" to "XMLHttpRequest",
                "Accept" to "application/json",
                "Referer" to mainUrl
            )
        )
        val body = response.text
        val mapper = ObjectMapper()
        val root = mapper.readValue(body, Map::class.java) as Map<String, Any>
        val results = (root["results"] as? List<Map<String, Any>>) ?: return emptyList()
        val movieResults: List<SearchResponse> = results.filter { it["type"]?.toString() == "movie" }.mapNotNull { item ->
            val map = item
            val name = map["name"]?.toString() ?: return@mapNotNull null
            val slug = map["slug"]?.toString() ?: return@mapNotNull null
            val href = fixUrlNull("/film/$slug") ?: return@mapNotNull null
            val posterUrl = fixUrlNull(map["poster"]?.toString())
            val year = map["date"]?.toString()?.substringBefore("-")?.toIntOrNull()
            newMovieSearchResponse(name, href, TvType.Movie) {
                this.posterUrl = posterUrl
                this.year = year
            } as SearchResponse?
        }
        val seriesResults: List<SearchResponse> = results.filter { it["type"]?.toString() == "tv" }.mapNotNull { item ->
            val map = item
            val name = map["name"]?.toString() ?: return@mapNotNull null
            val slug = map["slug"]?.toString() ?: return@mapNotNull null
            val href = fixUrlNull("/dizi/$slug") ?: return@mapNotNull null
            val posterUrl = fixUrlNull(map["poster"]?.toString())
            val year = map["date"]?.toString()?.substringBefore("-")?.toIntOrNull()
            newTvSeriesSearchResponse(name, href, TvType.TvSeries) {
                this.posterUrl = posterUrl
                this.year = year
            } as SearchResponse?
        }
        return movieResults + seriesResults
    }

    override suspend fun quickSearch(query: String): List<SearchResponse> = search(query)

    override suspend fun load(url: String): LoadResponse {
        val document = app.get(url).document

        // JSON-LD Movie verisi
        val ldJson = document.selectFirst("script[type=\"application/ld+json\"]")?.data() ?: ""
        var title = ""
        var description = ""
        var posterUrl: String? = null
        var year: Int? = null
        var rating = ""
        val actors = mutableListOf<Actor>()
        val tags = mutableListOf<String>()

        if (ldJson.isNotEmpty()) {
            try {
                val mapper = ObjectMapper()
                val ld = mapper.readValue(ldJson, Map::class.java) as Map<String, Any>
                title = ld["name"]?.toString() ?: ""
                description = ld["description"]?.toString() ?: ""
                posterUrl = fixUrlNull(ld["image"]?.toString())
                year = ld["datePublished"]?.toString()?.substringBefore("-")?.toIntOrNull()
                rating = ld["aggregateRating"]?.let { it as? Map<*, *> }?.get("ratingValue")?.toString() ?: ""
                (ld["actor"] as? List<*> ?: emptyList()).forEach { a ->
                    val am = a as? Map<*, *> ?: return@forEach
                    actors.add(Actor(name = am["name"]?.toString() ?: ""))
                }
                (ld["genre"] as? List<*> ?: emptyList()).forEach { g ->
                    tags.add(g.toString())
                }
            } catch (_: Exception) {}
        }

        // JSON-LD'den title yoksa h1'den al
        if (title.isEmpty()) {
            title = document.selectFirst("h1")?.text() ?: ""
        }

        val isSeries = url.contains("/dizi/") || url.contains("/dramalar/")
        val episodes = mutableListOf<Episode>()
        if (isSeries) {
            document.select("a[href]").forEach { el ->
                val epHref = fixUrlNull(el.attr("href")) ?: return@forEach
                if (!epHref.contains("/bolum-") && !epHref.contains("/sezon-")) return@forEach
                val epName = el.text().takeIf { it.isNotEmpty() } ?: "Bölüm"
                val m = Regex("""(?:sezon|season)-(\d+).*?(?:bolum|episode)-(\d+)""", RegexOption.IGNORE_CASE).find(epHref)
                    ?: Regex("""(\d+).*?(\d+)""").find(epHref)
                val season = m?.groupValues?.get(1)?.toIntOrNull() ?: 1
                val episode = m?.groupValues?.get(2)?.toIntOrNull() ?: 1
                episodes.add(newEpisode(epHref) {
                    this.name = epName
                    this.season = season
                    this.episode = episode
                })
            }
        }

        val loadBuilder = if (!isSeries) {
            newMovieLoadResponse(title, url, TvType.Movie, url) {
                this.posterUrl = posterUrl
                this.plot = description
                this.year = year
                this.tags = tags
                this.score = Score.from10(rating)
                addActors(actors)
            }
        } else {
            newTvSeriesLoadResponse(title, url, TvType.TvSeries, episodes) {
                this.posterUrl = posterUrl
                this.plot = description
                this.year = year
                this.tags = tags
                this.score = Score.from10(rating)
                addActors(actors)
            }
        }
        return loadBuilder
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val document = app.get(data).document
        val html = document.html()

        // test-player.php URL'lerini çıkar (server 1-5)
        val playerUrls = mutableListOf<String>()

        // _s1url, _s1dpUrl, _s1yedekUrl, _s1vipUrl, _s1dualUrl
        Regex("""_s1(?:url|dpUrl|yedekUrl|vipUrl|vip3Url|dualUrl)\s*=\s*["']([^"']+)["']""").findAll(html).forEach {
            playerUrls.add(it.groupValues[1])
        }
        // _s2UltraUrl, _s2YedekUrl
        Regex("""_s2(?:UltraUrl|YedekUrl)\s*=\s*["']([^"']+)["']""").findAll(html).forEach {
            playerUrls.add(it.groupValues[1])
        }
        // _s3url, _s3AltUrl
        Regex("""_s3(?:url|AltUrl)\s*=\s*["']([^"']+)["']""").findAll(html).forEach {
            playerUrls.add(it.groupValues[1])
        }
        // _s4url
        Regex("""_s4url\s*=\s*["']([^"']+)["']""").findAll(html).forEach {
            playerUrls.add(it.groupValues[1])
        }
        // _s5url
        Regex("""_s5url\s*=\s*["']([^"']+)["']""").findAll(html).forEach {
            playerUrls.add(it.groupValues[1])
        }

        // iframe data-src / src attribute'ları
        document.select("iframe[data-src], iframe[src]").forEach { el ->
            val src = el.attr("data-src") ?: el.attr("src")
            if (src.isNotEmpty()) playerUrls.add(src)
        }

        // data-s2-src attribute'u
        document.select("[data-s2-src]").forEach { el ->
            val src = el.attr("data-s2-src")
            if (src.isNotEmpty()) playerUrls.add(src)
        }

        playerUrls.distinct().forEach { raw ->
            val fullUrl = if (raw.startsWith("http")) raw else "${mainUrl}$raw"
            val name = when {
                raw.contains("s1") -> "Server 1"
                raw.contains("s2") -> "Server 2"
                raw.contains("s3") -> "Server 3"
                raw.contains("s4") -> "Server 4 (Dual)"
                raw.contains("s5") -> "Server 5"
                raw.contains("vidapi") -> "VidAPI"
                else -> "Sinemetrik Player"
            }
            callback(newExtractorLink(
                source = "Sinemetrik",
                name = name,
                url = fullUrl,
                ExtractorLinkType.M3U8
            ) {
                this.referer = data
                this.quality = Qualities.Unknown.value
            })
        }

        return playerUrls.isNotEmpty()
    }
}
