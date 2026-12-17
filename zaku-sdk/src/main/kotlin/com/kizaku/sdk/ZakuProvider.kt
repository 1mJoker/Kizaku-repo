package com.kizaku.sdk

abstract class ZakuProvider {
    abstract val id: String
    abstract val name: String
    abstract val baseUrl: String
    abstract val language: String
    abstract val supportedTypes: Set<ZakuMediaType>

    protected val http: ZakuHttpClient by lazy { ZakuHttpClient() }

    abstract suspend fun getHomeShelves(page: Int = 1): List<ZakuHomeShelf>

    abstract suspend fun search(query: String, page: Int = 1): List<ZakuMediaCard>

    abstract suspend fun loadMediaDetails(url: String): ZakuMediaDetails

    abstract suspend fun resolveStreams(episodeOrMediaUrl: String): List<ZakuVideoStream>

    protected fun resolveAbsoluteUrl(href: String): String {
        if (href.startsWith("http://") || href.startsWith("https://")) return href
        if (href.startsWith("//")) return "https:$href"
        val cleanBase = baseUrl.trimEnd('/')
        val cleanHref = href.trimStart('/')
        return "$cleanBase/$cleanHref"
    }
}
