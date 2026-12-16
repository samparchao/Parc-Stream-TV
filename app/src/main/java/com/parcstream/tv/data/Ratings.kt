package com.parcstream.tv.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Pulls the key out of whatever was pasted: the bare key, or a link that carries `apikey=...`. */
fun cleanOmdbKey(input: String): String {
    val t = input.trim()
    Regex("apikey=([A-Za-z0-9]+)", RegexOption.IGNORE_CASE).find(t)?.let { return it.groupValues[1] }
    return t.removePrefix("Key:").trim()
}

/** True when the pasted text is OMDb's one-time activation link rather than the key itself. */
fun looksLikeActivationLink(input: String) = input.contains("verifykey", ignoreCase = true) || input.contains("http", ignoreCase = true) || input.contains("omdbapi.com", ignoreCase = true)

/** Scores from other sites for a title, from OMDb (needs a free key from omdbapi.com). */
data class Scores(val rottenTomatoes: String? = null, val metacritic: String? = null)

class Ratings(context: Context) {
    private val store = context.getSharedPreferences("ratings", Context.MODE_PRIVATE)
    private val memory = HashMap<String, Scores>()

    /** Never throws; null means "no key, or nothing found". Remembered for a week, a miss for a day. */
    suspend fun scores(imdbId: String, key: String): Scores? {
        if (key.isBlank() || !imdbId.startsWith("tt")) return null
        // Remembered per key, so entering a new key never shows what an old or wrong one found.
        val tag = "${key.trim().hashCode()}"
        val slot = "$imdbId/$tag"
        memory[slot]?.let { return it }
        val saved = store.getString(slot, null)
        val age = System.currentTimeMillis() - store.getLong("$slot@", 0)
        if (saved != null) {
            val (rt, mc) = saved.split("|").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
            val empty = rt.isEmpty() && mc.isEmpty()
            // A miss (title with no score yet) is retried after an hour, a hit lasts a week.
            if (age < (if (empty) HOUR else WEEK)) return Scores(rt.ifEmpty { null }, mc.ifEmpty { null }).also { memory[slot] = it }
        }
        val found = runCatching {
            val text = Http.getText("https://www.omdbapi.com/?i=$imdbId&apikey=${java.net.URLEncoder.encode(key.trim(), "UTF-8")}")
            val json: JsonObject = Json.parseToJsonElement(text).jsonObject
            if (json["Response"]?.jsonPrimitive?.contentOrNull == "False") return@runCatching null
            val list = json["Ratings"]?.jsonArray.orEmpty().map { it.jsonObject }
            fun value(source: String) = list.firstOrNull { it["Source"]?.jsonPrimitive?.contentOrNull == source }?.get("Value")?.jsonPrimitive?.contentOrNull
            Scores(value("Rotten Tomatoes"), value("Metacritic")?.substringBefore('/'))
        }.getOrNull() ?: return null
        memory[slot] = found
        store.edit().putString(slot, "${found.rottenTomatoes.orEmpty()}|${found.metacritic.orEmpty()}").putLong("$slot@", System.currentTimeMillis()).apply()
        return found
    }

    /** Opens OMDb's one-time activation link from the email (only ever an omdbapi.com address). True when OMDb accepted it. */
    suspend fun activate(link: String): Boolean {
        val url = Regex("https?://(www\\.)?omdbapi\\.com/\\S*", RegexOption.IGNORE_CASE).find(link)?.value ?: return false
        return runCatching { Http.getText(url.replace("http://", "https://")); true }.getOrDefault(false)
    }

    /** Asks OMDb about a well-known film, so a bad or not-yet-activated key is told apart from "no score". */
    suspend fun check(key: String): KeyCheck {
        if (key.isBlank()) return KeyCheck.Rejected("No key entered.")
        if (looksLikeActivationLink(key)) return KeyCheck.Rejected("That looks like the activation link from OMDb's email, not the key. Open the link once to activate, then copy the short key (about 8 letters and numbers) from the same email.")
        return try {
            val text = Http.getText("https://www.omdbapi.com/?i=tt0111161&apikey=${java.net.URLEncoder.encode(key.trim(), "UTF-8")}")
            val json = Json.parseToJsonElement(text).jsonObject
            if (json["Response"]?.jsonPrimitive?.contentOrNull == "False") KeyCheck.Rejected(json["Error"]?.jsonPrimitive?.contentOrNull ?: "OMDb doesn't accept this key.")
            else KeyCheck.Working
        } catch (e: HttpException) {
            if (e.code == 401) KeyCheck.Rejected("OMDb says this key is invalid, or it isn't activated yet. Open the link in OMDb's email to activate it.")
            else KeyCheck.Unreachable("OMDb answered with error ${e.code}.")
        } catch (e: Exception) {
            KeyCheck.Unreachable("Couldn't reach OMDb. Check the internet connection.")
        }
    }

    private companion object { const val HOUR = 3_600_000L; const val DAY = 24 * HOUR; const val WEEK = 7 * DAY }
}
