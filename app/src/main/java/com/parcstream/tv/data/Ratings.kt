package com.parcstream.tv.data

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Scores from other sites for a title, from OMDb (needs a free key from omdbapi.com). */
data class Scores(val rottenTomatoes: String? = null, val metacritic: String? = null)

class Ratings(context: Context) {
    private val store = context.getSharedPreferences("ratings", Context.MODE_PRIVATE)
    private val memory = HashMap<String, Scores>()

    /** Never throws; null means "no key, or nothing found". Remembered for a week, a miss for a day. */
    suspend fun scores(imdbId: String, key: String): Scores? {
        if (key.isBlank() || !imdbId.startsWith("tt")) return null
        memory[imdbId]?.let { return it }
        val saved = store.getString(imdbId, null)
        val savedAt = store.getLong("$imdbId@", 0)
        val age = System.currentTimeMillis() - savedAt
        if (saved != null && age < (if (saved.isEmpty()) DAY else WEEK)) {
            val (rt, mc) = saved.split("|").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
            return Scores(rt.ifEmpty { null }, mc.ifEmpty { null }).also { memory[imdbId] = it }
        }
        val found = runCatching {
            val text = Http.getText("https://www.omdbapi.com/?i=$imdbId&apikey=${java.net.URLEncoder.encode(key.trim(), "UTF-8")}")
            val json: JsonObject = Json.parseToJsonElement(text).jsonObject
            if (json["Response"]?.jsonPrimitive?.contentOrNull == "False") return@runCatching null
            val list = json["Ratings"]?.jsonArray.orEmpty().map { it.jsonObject }
            fun value(source: String) = list.firstOrNull { it["Source"]?.jsonPrimitive?.contentOrNull == source }?.get("Value")?.jsonPrimitive?.contentOrNull
            Scores(value("Rotten Tomatoes"), value("Metacritic")?.substringBefore('/'))
        }.getOrNull() ?: return null
        memory[imdbId] = found
        store.edit().putString(imdbId, "${found.rottenTomatoes.orEmpty()}|${found.metacritic.orEmpty()}").putLong("$imdbId@", System.currentTimeMillis()).apply()
        return found
    }

    private companion object { const val DAY = 86_400_000L; const val WEEK = 7 * DAY }
}
