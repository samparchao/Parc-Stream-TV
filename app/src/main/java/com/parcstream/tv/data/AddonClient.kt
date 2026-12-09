package com.parcstream.tv.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.net.URLEncoder

/** Talks the Stremio add-on protocol: /catalog, /meta, /stream and /subtitles. */
class AddonClient(private val client: OkHttpClient = Http.client) {

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun extraPath(extra: Map<String, String>) =
        if (extra.isEmpty()) "" else "/" + extra.entries.joinToString("&") { "${it.key}=${enc(it.value)}" }

    suspend fun manifest(transportUrl: String): Manifest =
        StremioJson.decodeFromString(Manifest.serializer(), Http.getText(transportUrl, client))

    suspend fun catalog(addon: Addon, type: String, id: String, extra: Map<String, String> = emptyMap()): List<MetaPreview> {
        val url = "${addon.base}/catalog/${enc(type)}/${enc(id)}${extraPath(extra)}.json"
        return StremioJson.decodeFromString(CatalogResponse.serializer(), Http.getText(url, client)).metas
    }

    suspend fun meta(addon: Addon, type: String, id: String): Meta? {
        val url = "${addon.base}/meta/${enc(type)}/${enc(id)}.json"
        return StremioJson.decodeFromString(MetaResponse.serializer(), Http.getText(url, client)).meta
    }

    suspend fun streams(addon: Addon, type: String, id: String): List<Stream> {
        val url = "${addon.base}/stream/${enc(type)}/${enc(id)}.json"
        return StremioJson.decodeFromString(StreamsResponse.serializer(), Http.getText(url, client)).streams
    }

    suspend fun subtitles(addon: Addon, type: String, id: String, extra: Map<String, String>): List<Subtitle> {
        val url = "${addon.base}/subtitles/${enc(type)}/${enc(id)}${extraPath(extra)}.json"
        return StremioJson.decodeFromString(SubtitlesResponse.serializer(), Http.getText(url, client)).subtitles
    }

    data class AddonStreams(val addon: Addon, val streams: List<Stream>, val failed: Boolean)

    /** Every stream add-on that handles this title, asked at once; slow ones are dropped after [timeoutMs]. */
    suspend fun allStreams(addons: List<Addon>, type: String, id: String, timeoutMs: Long = 20_000): List<AddonStreams> = coroutineScope {
        addons.filter { it.manifest.provides("stream", type, id) }.map { addon ->
            async {
                val streams = withTimeoutOrNull(timeoutMs) { runCatching { streams(addon, type, id) }.getOrNull() }
                AddonStreams(addon, streams.orEmpty(), streams == null)
            }
        }.awaitAll()
    }

    /** The first add-on that can describe this title (Cinemeta for IMDb ids). */
    suspend fun firstMeta(addons: List<Addon>, type: String, id: String): Meta? {
        for (addon in addons.filter { it.manifest.provides("meta", type, id) }) {
            val meta = runCatching { meta(addon, type, id) }.getOrNull()
            if (meta != null) return meta
        }
        return null
    }
}
