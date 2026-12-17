package com.kizaku.providers.gogoanime

import com.kizaku.sdk.ZakuEpisode
import com.kizaku.sdk.ZakuHomeShelf
import com.kizaku.sdk.ZakuMediaCard
import com.kizaku.sdk.ZakuMediaDetails
import com.kizaku.sdk.ZakuMediaType
import com.kizaku.sdk.ZakuProvider
import com.kizaku.sdk.ZakuVideoStream
import org.jsoup.nodes.Element
import java.net.URLEncoder

class GogoAnimeProvider : ZakuProvider() {

    override val id: String = "com.kizaku.providers.gogoanime"
    override val name: String = "GogoAnime"
    override val baseUrl: String = "https://gogoanime.buzz"
    override val language: String = "en"
    override val supportedTypes: Set<ZakuMediaType> = setOf(ZakuMediaType.ANIME)

    private val defaultHeaders: Map<String, String>
        get() = mapOf("Referer" to "$baseUrl/")

    override suspend fun getHomeShelves(page: Int): List<ZakuHomeShelf> {
        val recentDoc = http.getDocument("$baseUrl/home.html?page=$page", defaultHeaders)
        val recentItems = recentDoc.select("ul.items li, div.last_episodes li")
            .mapNotNull { parseAnimeCard(it) }

        val popularDoc = http.getDocument("$baseUrl/popular.html?page=$page", defaultHeaders)
        val popularItems = popularDoc.select("ul.items li")
            .mapNotNull { parseAnimeCard(it) }

        return buildList {
            if (recentItems.isNotEmpty()) {
                add(
                    ZakuHomeShelf(
                        title = "Recent Anime Episodes",
                        slug = "recent-episodes",
                        items = recentItems,
                        hasNextPage = recentDoc.selectFirst("ul.pagination-list li.selected + li") != null
                    )
                )
            }
            if (popularItems.isNotEmpty()) {
                add(
                    ZakuHomeShelf(
                        title = "Popular Anime",
                        slug = "popular-anime",
                        items = popularItems,
                        hasNextPage = popularDoc.selectFirst("ul.pagination-list li.selected + li") != null
                    )
                )
            }
        }
    }

    override suspend fun search(query: String, page: Int): List<ZakuMediaCard> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "$baseUrl/search.html?keyword=$encoded&page=$page"
        val doc = http.getDocument(url, defaultHeaders)
        return doc.select("ul.items li")
            .mapNotNull { parseAnimeCard(it) }
    }

    override suspend fun loadMediaDetails(url: String): ZakuMediaDetails {
        val targetUrl = resolveAbsoluteUrl(url)
        val doc = http.getDocument(targetUrl, defaultHeaders)

        val infoBox = doc.selectFirst("div.anime_info_body_bg")
        val title = infoBox?.selectFirst("h1")?.text()?.trim()
            ?: doc.selectFirst("h1")?.text()?.trim().orEmpty()

        val poster = infoBox?.selectFirst("img")?.attr("src")
            ?.takeIf { it.isNotBlank() }
            ?.let { resolveAbsoluteUrl(it) }

        val synopsis = infoBox?.select("p.type")
            ?.firstOrNull { it.text().contains("Plot Summary", ignoreCase = true) }
            ?.text()
            ?.replace("Plot Summary:", "", ignoreCase = true)
            ?.trim()
            .orEmpty()

        val genres = infoBox?.select("p.type a[href*='/genre/']")
            ?.map { it.text().trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()

        val movieId = doc.selectFirst("input#movie_id")?.attr("value").orEmpty()
        val alias = doc.selectFirst("input#alias_anime")?.attr("value").orEmpty()
        val lastEp = doc.select("#episode_page a").lastOrNull()?.attr("ep_end")?.toIntOrNull() ?: 1

        val episodes = if (movieId.isNotBlank()) {
            fetchEpisodeList(movieId, alias, lastEp)
        } else {
            doc.select("ul#episode_related li a").mapIndexedNotNull { idx, a ->
                val epHref = a.attr("href").trim().takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                val epText = a.selectFirst("div.name")?.text()?.trim() ?: "EP ${idx + 1}"
                val num = Regex("""(\d+(?:\.\d+)?)""").find(epText)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                    ?: (idx + 1).toDouble()
                ZakuEpisode(
                    id = resolveAbsoluteUrl(epHref),
                    number = num,
                    title = epText,
                    url = resolveAbsoluteUrl(epHref)
                )
            }.sortedBy { it.number }
        }

        return ZakuMediaDetails(
            id = targetUrl,
            title = title.ifBlank { "Anime" },
            url = targetUrl,
            type = ZakuMediaType.ANIME,
            posterUrl = poster,
            synopsis = synopsis,
            genres = genres,
            episodes = episodes
        )
    }

    private suspend fun fetchEpisodeList(
        movieId: String,
        alias: String,
        epEnd: Int
    ): List<ZakuEpisode> {
        val ajaxUrl =
            "https://ajax.gogocdn.net/ajax/load-list-episode?ep_start=0&ep_end=$epEnd&id=$movieId&default_ep=0&alias=$alias"
        val ajaxDoc = http.getDocument(ajaxUrl, defaultHeaders)

        return ajaxDoc.select("ul#episode_related li a").mapNotNull { a ->
            val href = a.attr("href").trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = a.selectFirst("div.name")?.text()?.trim().orEmpty()
            val num = Regex("""(\d+(?:\.\d+)?)""").find(name)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                ?: 0.0
            ZakuEpisode(
                id = resolveAbsoluteUrl(href),
                number = num,
                title = name.ifBlank { "Episode $num" },
                url = resolveAbsoluteUrl(href)
            )
        }.sortedBy { it.number }
    }

    override suspend fun resolveStreams(episodeOrMediaUrl: String): List<ZakuVideoStream> {
        val episodeUrl = resolveAbsoluteUrl(episodeOrMediaUrl)
        val doc = http.getDocument(episodeUrl, defaultHeaders)

        val serverLinks = doc.select("div.anime_muti_link ul li a[data-video]")
        val streams = mutableListOf<ZakuVideoStream>()

        for (server in serverLinks) {
            val embedUrl = server.attr("data-video").trim().let { resolveAbsoluteUrl(it) }
            val serverLabel = server.ownText().trim().ifBlank { "Gogo Server" }
            if (embedUrl.isBlank()) continue

            val extracted = runCatching { extractDirectFromEmbed(embedUrl, serverLabel) }
                .getOrDefault(emptyList())

            if (extracted.isNotEmpty()) {
                streams.addAll(extracted)
            } else {
                streams.add(
                    ZakuVideoStream(
                        url = embedUrl,
                        serverName = serverLabel,
                        quality = "Auto",
                        headers = mapOf("Referer" to episodeUrl)
                    )
                )
            }
        }
        return streams.distinctBy { it.url }
    }

    private suspend fun extractDirectFromEmbed(
        embedUrl: String,
        serverLabel: String
    ): List<ZakuVideoStream> {
        val html = http.getText(embedUrl, defaultHeaders)
        val m3u8Matches = Regex("""(https?://[^"'\s]+\.m3u8[^"'\s]*)""").findAll(html)
        val mp4Matches = Regex("""(https?://[^"'\s]+\.mp4[^"'\s]*)""").findAll(html)

        return (m3u8Matches + mp4Matches)
            .map { it.groupValues[1] }
            .distinct()
            .map { mediaUrl ->
                ZakuVideoStream(
                    url = mediaUrl,
                    serverName = serverLabel,
                    quality = if (mediaUrl.contains("1080")) "1080p" else "Auto",
                    isHls = mediaUrl.contains(".m3u8", ignoreCase = true),
                    headers = mapOf("Referer" to embedUrl)
                )
            }
            .toList()
    }

    private fun parseAnimeCard(li: Element): ZakuMediaCard? {
        val anchor = li.selectFirst("p.name a, div.img a") ?: return null
        val href = anchor.attr("href").trim()
        if (href.isBlank()) return null

        val title = (li.selectFirst("p.name a")?.text() ?: anchor.attr("title")).trim()
        if (title.isBlank()) return null

        val poster = li.selectFirst("div.img img")?.attr("src")
            ?.takeIf { it.isNotBlank() }
            ?.let { resolveAbsoluteUrl(it) }

        val epBadge = li.selectFirst("p.episode")?.text()?.trim()

        val normalizedUrl = if (href.contains("-episode-")) {
            val slug = href.substringBefore("-episode-").trimStart('/')
            resolveAbsoluteUrl("/category/$slug")
        } else {
            resolveAbsoluteUrl(href)
        }

        return ZakuMediaCard(
            id = normalizedUrl,
            title = title,
            url = normalizedUrl,
            posterUrl = poster,
            type = ZakuMediaType.ANIME,
            latestEpisode = epBadge
        )
    }
}
