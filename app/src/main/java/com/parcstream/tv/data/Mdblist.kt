package com.parcstream.tv.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A curated list on mdblist.com. */
data class MdbList(val id: String, val name: String)

/** Extra scores from MDBList, as shown text such as "4.1" or "82". */
data class MdbScores(val letterboxd: String? = null, val metacritic: String? = null, val rottenTomatoes: String? = null)

/**
 * MDBList (mdblist.com): curated lists as home rows, and Letterboxd / Metacritic / Rotten Tomatoes
 * scores. Needs the user's free key. Never throws; failures give empty results.
 */
class Mdblist {
    private val scoreCache = HashMap<String, MdbScores>()
    private var listCache: Pair<String, List<MdbList>>? = null
    private val itemCache = HashMap<String, List<MetaPreview>>()

    private fun enc(v: String) = java.net.URLEncoder.encode(v.trim(), "UTF-8")

    private fun JsonElement?.str(vararg names: String): String? {
        val obj = this as? JsonObject ?: return null
        return names.firstNotNullOfOrNull { n -> obj[n]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" } }
    }

    suspend fun check(key: String): KeyCheck {
        if (key.isBlank()) return KeyCheck.Rejected("No key entered.")
        return try {
            Http.getText("https://mdblist.com/api/lists/user/?apikey=${enc(key)}")
            KeyCheck.Working
        } catch (e: HttpException) {
            if (e.code == 401 || e.code == 403) KeyCheck.Rejected("MDBList doesn't accept this key. Copy it again from your MDBList preferences page.")
            else KeyCheck.Unreachable("MDBList answered with error ${e.code}.")
        } catch (e: Exception) {
            KeyCheck.Unreachable("Couldn't reach MDBList. Check the internet connection.")
        }
    }

    /** The lists on the user's account. */
    suspend fun lists(key: String): List<MdbList> {
        if (key.isBlank()) return emptyList()
        listCache?.let { (k, v) -> if (k == key) return v }
        val found = runCatching {
            val root = Json.parseToJsonElement(Http.getText("https://mdblist.com/api/lists/user/?apikey=${enc(key)}"))
            val array = (root as? JsonArray) ?: (root as? JsonObject)?.get("lists")?.jsonArray ?: JsonArray(emptyList())
            array.mapNotNull { e ->
                val id = e.str("id") ?: return@mapNotNull null
                MdbList(id, e.str("name", "title") ?: "List $id")
            }
        }.getOrDefault(emptyList())
        if (found.isNotEmpty()) listCache = key to found
        return found
    }

    suspend fun items(listId: String, key: String): List<MetaPreview> {
        itemCache["$key|$listId"]?.let { return it }
        val found = runCatching {
            val root = Json.parseToJsonElement(Http.getText("https://mdblist.com/api/lists/${enc(listId)}/items/?apikey=${enc(key)}&limit=40"))
            // Either a plain array, or an object with "movies" and "shows".
            val entries: List<JsonElement> = when (root) {
                is JsonArray -> root
                is JsonObject -> listOf("movies", "shows").flatMap { (root[it] as? JsonArray).orEmpty() }
                else -> emptyList()
            }
            entries.mapNotNull { e ->
                val imdb = e.str("imdb_id", "imdbid", "imdb") ?: return@mapNotNull null
                val show = e.str("mediatype", "type")?.lowercase()?.let { it == "show" || it == "series" } ?: false
                MetaPreview(
                    id = imdb,
                    type = if (show) "series" else "movie",
                    name = e.str("title", "name") ?: return@mapNotNull null,
                    releaseInfo = e.str("release_year", "year"),
                )
            }.distinctBy { it.id }
        }.getOrDefault(emptyList())
        if (found.isNotEmpty()) itemCache["$key|$listId"] = found
        return found
    }

    /** Letterboxd, Metacritic and Rotten Tomatoes for one title; null with no key or nothing found. */
    suspend fun scores(imdbId: String, key: String): MdbScores? {
        if (key.isBlank() || !imdbId.startsWith("tt")) return null
        scoreCache["$key|$imdbId"]?.let { return it }
        return runCatching {
            val root = Json.parseToJsonElement(Http.getText("https://mdblist.com/api/?apikey=${enc(key)}&i=$imdbId")).jsonObject
            val ratings = (root["ratings"] as? JsonArray).orEmpty()
            fun value(source: String, asScore: Boolean = false): String? {
                val r = ratings.firstOrNull { it.str("source")?.lowercase() == source } ?: return null
                val v = r.str("value") ?: return null
                val num = v.toDoubleOrNull() ?: return null
                return if (asScore) "${(r.str("score")?.toDoubleOrNull() ?: num).toInt()}%" else if (num == Math.floor(num)) num.toInt().toString() else "%.1f".format(num)
            }
            MdbScores(
                letterboxd = value("letterboxd"),
                metacritic = value("metacritic"),
                rottenTomatoes = value("tomatoes", asScore = true),
            ).takeIf { it.letterboxd != null || it.metacritic != null || it.rottenTomatoes != null }?.also { scoreCache["$key|$imdbId"] = it }
        }.getOrNull()
    }
}
