package com.kizaku.providers.fourkhdhub

import com.kizaku.sdk.ZakuEpisode
import com.kizaku.sdk.ZakuHomeShelf
import com.kizaku.sdk.ZakuMediaCard
import com.kizaku.sdk.ZakuMediaDetails
import com.kizaku.sdk.ZakuMediaType
import com.kizaku.sdk.ZakuProvider
import com.kizaku.sdk.ZakuVideoStream
import org.jsoup.nodes.Element
import java.net.URLEncoder

class FourKHDHubProvider : ZakuProvider() {

    override val id: String = "com.kizaku.providers.fourkhdhub"
    override val name: String = "4KHDHub"
    override val baseUrl: String = "https://4khdhub.lol"
    override val language: String = "en"
    override val supportedTypes: Set<ZakuMediaType> = setOf(
        ZakuMediaType.MOVIE,
        ZakuMediaType.SERIES
    )

    private val defaultHeaders: Map<String, String>
        get() = mapOf("Referer" to "$baseUrl/")

    override suspend fun getHomeShelves(page: Int): List<ZakuHomeShelf> {
        val pageUrl = if (page <= 1) baseUrl else "$baseUrl/page/$page/"
        val doc = http.getDocument(pageUrl, defaultHeaders)

        val latestCards = doc.select("article.post-item, div.movie-card, ul.recent-posts > li, article")
            .mapNotNull { parseCardElement(it) }
            .distinctBy { it.url }

        val movieCards = latestCards.filter { it.type == ZakuMediaType.MOVIE }
        val seriesCards = latestCards.filter { it.type == ZakuMediaType.SERIES }

        return buildList {
            if (latestCards.isNotEmpty()) {
                add(
                    ZakuHomeShelf(
                        title = "Latest 4K Releases",
                        slug = "latest-4k",
                        items = latestCards,
                        hasNextPage = doc.selectFirst("a.next.page-numbers, a[rel=next]") != null
                    )
                )
            }
            if (movieCards.isNotEmpty()) {
                add(ZakuHomeShelf(title = "4K UHD Movies", slug = "movies-4k", items = movieCards))
            }
            if (seriesCards.isNotEmpty()) {
                add(ZakuHomeShelf(title = "Web Series & Shows", slug = "series", items = seriesCards))
            }
        }
    }

    override suspend fun search(query: String, page: Int): List<ZakuMediaCard> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val searchUrl = if (page <= 1) {
            "$baseUrl/?s=$encoded"
        } else {
            "$baseUrl/page/$page/?s=$encoded"
        }
        val doc = http.getDocument(searchUrl, defaultHeaders)
        return doc.select("article.post-item, div.movie-card, article")
            .mapNotNull { parseCardElement(it) }
            .distinctBy { it.url }
    }

    override suspend fun loadMediaDetails(url: String): ZakuMediaDetails {
        val targetUrl = resolveAbsoluteUrl(url)
        val doc = http.getDocument(targetUrl, defaultHeaders)

        val title = doc.selectFirst("h1.entry-title, h1.post-title, h1")?.text()?.trim().orEmpty()
        val poster = doc.selectFirst("div.poster img, figure.post-thumbnail img, article img")
            ?.let { it.attr("data-src").ifBlank { it.attr("src") } }
            ?.takeIf { it.isNotBlank() }
            ?.let { resolveAbsoluteUrl(it) }

        val synopsis = doc.select("div.entry-content p, div.synopsis p")
            .firstOrNull { it.text().length > 40 }
            ?.text()
            ?.trim()
            .orEmpty()

        val genres = doc.select("a[rel=tag], span.genre a")
            .map { it.text().trim() }
            .filter { it.isNotBlank() }
            .distinct()

        val yearMatch = Regex("""\b(19\d{2}|20\d{2})\b""").find(title)
        val year = yearMatch?.groupValues?.getOrNull(1)?.toIntOrNull()

        val episodeBlocks = doc.select("div.episode-links a, a.episode-btn, div.download-links a")
        val isSeries = title.contains("Season", ignoreCase = true) ||
            title.contains("S0", ignoreCase = true) ||
            episodeBlocks.any { it.text().contains("Episode", ignoreCase = true) }

        val episodes = if (isSeries) {
            episodeBlocks.mapIndexedNotNull { index, anchor ->
                val href = anchor.attr("href").takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                val label = anchor.text().trim().ifBlank { "Episode ${index + 1}" }
                val epNum = Regex("""(\d+(?:\.\d+)?)""").find(label)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                    ?: (index + 1).toDouble()
                ZakuEpisode(
                    id = "$targetUrl#ep-$index",
                    number = epNum,
                    season = 1,
                    title = label,
                    url = resolveAbsoluteUrl(href)
                )
            }
        } else {
            emptyList()
        }

        return ZakuMediaDetails(
            id = targetUrl,
            title = title.ifBlank { "Untitled Release" },
            url = targetUrl,
            type = if (isSeries) ZakuMediaType.SERIES else ZakuMediaType.MOVIE,
            posterUrl = poster,
            synopsis = synopsis,
            year = year,
            genres = genres,
            episodes = episodes,
            directPlayUrl = if (episodes.isEmpty()) targetUrl else null
        )
    }

    override suspend fun resolveStreams(episodeOrMediaUrl: String): List<ZakuVideoStream> {
        val targetUrl = resolveAbsoluteUrl(episodeOrMediaUrl)
        val doc = http.getDocument(targetUrl, defaultHeaders)

        val candidateAnchors = doc.select(
            "a[href*=hubcloud], a[href*=gdflix], a[href*=filepress], a[href*=pixeldrain], " +
                "a[href*=.mkv], a[href*=.mp4], a[href*=.m3u8], div.download-links a, a.btn-download"
        )

        val streams = mutableListOf<ZakuVideoStream>()
        for (anchor in candidateAnchors) {
            val href = anchor.attr("href").trim()
            if (href.isBlank() || href.startsWith("#")) continue
            val resolved = resolveAbsoluteUrl(href)
            val label = anchor.text().trim().ifBlank { "Direct Link" }
            val quality = when {
                label.contains("2160", true) || label.contains("4K", true) -> "4K 2160p"
                label.contains("1080", true) -> "1080p"
                label.contains("720", true) -> "720p"
                else -> "HD"
            }

            if (resolved.endsWith(".mp4", true) || resolved.endsWith(".mkv", true) || resolved.contains(".m3u8", true)) {
                streams.add(
                    ZakuVideoStream(
                        url = resolved,
                        serverName = "4KHDHub Direct",
                        quality = quality,
                        headers = defaultHeaders
                    )
                )
            } else {
                val mirrorStreams = runCatching { extractMirrorPage(resolved, quality) }.getOrDefault(emptyList())
                if (mirrorStreams.isNotEmpty()) {
                    streams.addAll(mirrorStreams)
                } else {
                    streams.add(
                        ZakuVideoStream(
                            url = resolved,
                            serverName = label.take(28),
                            quality = quality,
                            headers = mapOf("Referer" to targetUrl)
                        )
                    )
                }
            }
        }
        return streams.distinctBy { it.url }
    }

    private suspend fun extractMirrorPage(mirrorUrl: String, quality: String): List<ZakuVideoStream> {
        val mirrorDoc = http.getDocument(mirrorUrl, mapOf("Referer" to baseUrl))
        val directHref = mirrorDoc.select("a[href*=.mp4], a[href*=.mkv], a[href*=.m3u8], video source")
            .mapNotNull { el ->
                val src = el.attr("href").ifBlank { el.attr("src") }.trim()
                src.takeIf { it.startsWith("http") }
            }
            .distinct()

        return directHref.map { streamUrl ->
            ZakuVideoStream(
                url = streamUrl,
                serverName = "4KHDHub Mirror",
                quality = quality,
                headers = mapOf("Referer" to mirrorUrl)
            )
        }
    }

    private fun parseCardElement(el: Element): ZakuMediaCard? {
        val linkEl = el.selectFirst("a[href]") ?: return null
        val href = linkEl.attr("href").trim()
        if (href.isBlank() || href == "#") return null

        val title = (el.selectFirst("h2, h3, .entry-title, .title")?.text() ?: linkEl.attr("title"))
            .trim()
        if (title.isBlank()) return null

        val img = el.selectFirst("img")
        val poster = img?.let { it.attr("data-src").ifBlank { it.attr("src") } }
            ?.takeIf { it.isNotBlank() }
            ?.let { resolveAbsoluteUrl(it) }

        val qualityBadge = when {
            title.contains("4K", true) || title.contains("2160p", true) -> "4K UHD"
            title.contains("1080p", true) -> "1080p"
            else -> null
        }

        val type = if (title.contains("Season", true) || title.contains("Episode", true)) {
            ZakuMediaType.SERIES
        } else {
            ZakuMediaType.MOVIE
        }

        return ZakuMediaCard(
            id = resolveAbsoluteUrl(href),
            title = title,
            url = resolveAbsoluteUrl(href),
            posterUrl = poster,
            type = type,
            qualityBadge = qualityBadge
        )
    }
}
