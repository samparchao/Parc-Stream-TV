package com.parcstream.tv.data

import android.util.LruCache
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder

/** A photo and a one-line description for someone in the cast, from Wikipedia when it has a clear match. */
data class PersonInfo(val photo: String?, val description: String?, val summary: String?)

object People {
    private val cache = LruCache<String, PersonInfo>(300)
    private val missing = PersonInfo(null, null, null)

    private val ROLE = Regex("actor|actress|director|filmmaker|comedian|screenwriter|producer|presenter|singer|musician|rapper|model|voice|star|performer|entertainer|personality|host|stunt|artist|screenwriter|cinematographer|composer", RegexOption.IGNORE_CASE)

    /** Never throws. A wrong guess is worse than no photo, so only people whose description fits are used. */
    suspend fun info(name: String): PersonInfo {
        cache.get(name)?.let { return it }
        val found = runCatching {
            val title = URLEncoder.encode(name.replace(' ', '_'), "UTF-8")
            val text = Http.getText("https://en.wikipedia.org/api/rest_v1/page/summary/$title?redirect=true")
            val json: JsonObject = Json.parseToJsonElement(text).jsonObject
            val description = json["description"]?.jsonPrimitive?.contentOrNull
            val type = json["type"]?.jsonPrimitive?.contentOrNull
            if (type == "standard" && description != null && ROLE.containsMatchIn(description)) {
                PersonInfo(
                    photo = json["thumbnail"]?.jsonObject?.get("source")?.jsonPrimitive?.contentOrNull,
                    description = description,
                    summary = json["extract"]?.jsonPrimitive?.contentOrNull,
                )
            } else missing
        }.getOrDefault(missing)
        cache.put(name, found)
        return found
    }
}
