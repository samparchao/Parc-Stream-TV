package com.parcstream.tv.data

import com.parcstream.tv.data.Http.await
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request

/** Result of trying an API key against its service. */
sealed class KeyCheck {
    data object Working : KeyCheck()
    data class Rejected(val reason: String) : KeyCheck()
    data class Unreachable(val reason: String) : KeyCheck()
}

/** What's in cinemas right now, from TMDB (needs a free key from themoviedb.org). Never throws. */
class Tmdb {
    private var cached: Pair<Long, List<MetaPreview>>? = null
    private var cachedFor: String = ""

    /** A v3 key goes in the URL; the longer "API Read Access Token" is sent as a bearer token. */
    private fun request(path: String, key: String): Request {
        val k = key.trim()
        val builder = Request.Builder().header("Accept", "application/json")
        return if (k.length > 40) builder.url("https://api.themoviedb.org/3$path").header("Authorization", "Bearer $k").build()
        else builder.url("https://api.themoviedb.org/3$path${if ('?' in path) "&" else "?"}api_key=${java.net.URLEncoder.encode(k, "UTF-8")}").build()
    }

    private suspend fun get(path: String, key: String): JsonObject? =
        Http.client.newCall(request(path, key)).await().use { r ->
            if (!r.isSuccessful) null else Json.parseToJsonElement(Http.readBody(r)).jsonObject
        }

    suspend fun check(key: String): KeyCheck {
        if (key.isBlank()) return KeyCheck.Rejected("No key entered.")
        return try {
            Http.client.newCall(request("/configuration", key)).await().use { r ->
                when {
                    r.isSuccessful -> KeyCheck.Working
                    r.code == 401 -> KeyCheck.Rejected("TMDB doesn't accept this key. Copy it again from your TMDB account's API settings.")
                    else -> KeyCheck.Unreachable("TMDB answered with error ${r.code}.")
                }
            }
        } catch (e: Exception) {
            KeyCheck.Unreachable("Couldn't reach TMDB. Check the internet connection.")
        }
    }

    suspend fun inCinemas(key: String): List<MetaPreview> {
        if (key.isBlank()) return emptyList()
        cached?.let { (at, list) -> if (cachedFor == key && System.currentTimeMillis() - at < 6 * 3_600_000L) return list }
        val list = runCatching {
            val results = get("/movie/now_playing?language=en-US&page=1", key)?.get("results")?.jsonArray.orEmpty().map { it.jsonObject }.take(20)
            coroutineScope {
                results.map { m ->
                    async {
                        val tmdbId = m["id"]?.jsonPrimitive?.contentOrNull ?: return@async null
                        val imdb = get("/movie/$tmdbId/external_ids", key)?.get("imdb_id")?.jsonPrimitive?.contentOrNull
                        if (imdb.isNullOrBlank()) return@async null
                        fun field(name: String) = m[name]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        MetaPreview(
                            id = imdb,
                            type = "movie",
                            name = field("title") ?: return@async null,
                            poster = field("poster_path")?.let { "https://image.tmdb.org/t/p/w342$it" },
                            background = field("backdrop_path")?.let { "https://image.tmdb.org/t/p/w780$it" },
                            description = field("overview"),
                            releaseInfo = field("release_date")?.take(4),
                        )
                    }
                }.mapNotNull { it.await() }
            }
        }.getOrDefault(emptyList())
        if (list.isNotEmpty()) { cached = System.currentTimeMillis() to list; cachedFor = key }
        return list
    }
}
