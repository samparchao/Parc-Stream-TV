package com.parcstream.tv.domain

import com.parcstream.tv.data.Http
import com.parcstream.tv.data.Prefs
import com.parcstream.tv.data.StremioJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder

/**
 * Where an episode's intro and end credits are, for Netflix-style "Skip intro"
 * and "Next episode" prompts. Two sources: SkipDB (skipdb.tv, a community
 * database of timestamps by IMDb id and episode) and what this TV has learned
 * from the viewer skipping the same parts of the same show. Times are in ms.
 */
@Serializable
data class Intro(val from: Long, val to: Long)

data class IntroOutro(val intro: Intro?, val outro: Long?, val source: String)

@Serializable
data class Learned(
    /** Recent intro skips: where the jump started and ended. */
    val intros: List<Intro> = emptyList(),
    /** Recent "moved on during the credits": time left when it happened. */
    val creditsLeft: List<Long> = emptyList(),
)

object SkipSegments {
    private const val SKIPDB_URL = "https://api.skipdb.tv/api/segments"
    private const val MAX_SAMPLES = 6
    private val cache = HashMap<String, IntroOutro?>()

    private fun segment(root: JsonObject, name: String): Pair<Long, Long>? {
        val obj = runCatching { root[name]?.jsonObject }.getOrNull() ?: return null
        val start = obj["start_ms"]?.jsonPrimitive?.longOrNull ?: return null
        val end = obj["end_ms"]?.jsonPrimitive?.longOrNull ?: return null
        return if (end > start) start to end else null
    }

    /** Turns SkipDB's answer into an intro and a credits start. A recap right before the intro is skipped with it. */
    fun fromSkipDb(json: String, durationMs: Long?): IntroOutro? {
        val segments = runCatching { StremioJson.parseToJsonElement(json).jsonObject["segments"]?.jsonObject }.getOrNull() ?: return null
        val introRaw = segment(segments, "intro")
        val recap = segment(segments, "recap")
        var intro = introRaw?.let { Intro(it.first, it.second) }
        if (intro != null && recap != null && kotlin.math.abs(intro.from - recap.second) <= 5000) intro = Intro(recap.first, intro.to)
        else if (intro == null && recap != null) intro = Intro(recap.first, recap.second)
        val outro = segment(segments, "outro")?.first?.takeIf { durationMs == null || it < durationMs }
        return if (intro == null && outro == null) null else IntroOutro(intro, outro, "skipdb")
    }

    suspend fun fetchSkipDb(imdbId: String, season: Int, episode: Int, durationMs: Long?): IntroOutro? {
        val key = "$imdbId:$season:$episode:${durationMs?.let { it / 30_000 } ?: ""}"
        synchronized(cache) { if (cache.containsKey(key)) return cache[key] }
        val url = buildString {
            append(SKIPDB_URL).append("?imdb_id=").append(URLEncoder.encode(imdbId, "UTF-8"))
            append("&season=").append(season).append("&episode=").append(episode)
            // Lets SkipDB shift times for releases with an extra logo or scene at the start.
            if (durationMs != null) append("&duration=").append(durationMs / 1000)
        }
        val result = runCatching { fromSkipDb(Http.getText(url), durationMs) }.getOrNull()
        synchronized(cache) { cache[key] = result }
        return result
    }

    private fun median(values: List<Long>) = values.sorted()[values.size / 2]

    /** Two matching samples are enough: one skip could be a one-off. */
    fun fromLearned(learned: Learned?, durationMs: Long?): IntroOutro? {
        if (learned == null) return null
        var intro: Intro? = null
        if (learned.intros.size >= 2) {
            val from = median(learned.intros.map { it.from })
            val to = median(learned.intros.map { it.to })
            val agreeing = learned.intros.count { kotlin.math.abs(it.from - from) <= 20_000 && kotlin.math.abs(it.to - to) <= 20_000 }
            if (agreeing >= 2 && to > from) intro = Intro(from, to)
        }
        var outro: Long? = null
        if (learned.creditsLeft.size >= 2 && durationMs != null) {
            val left = median(learned.creditsLeft)
            if (learned.creditsLeft.count { kotlin.math.abs(it - left) <= 30_000 } >= 2) outro = durationMs - left
        }
        return if (intro == null && outro == null) null else IntroOutro(intro, outro, "learned")
    }

    /** SkipDB first, then what was learned, field by field. */
    fun merge(skipDb: IntroOutro?, learned: IntroOutro?): IntroOutro? {
        val intro = skipDb?.intro ?: learned?.intro
        val outro = skipDb?.outro ?: learned?.outro
        return if (intro == null && outro == null) null else IntroOutro(intro, outro, skipDb?.source ?: "learned")
    }

    // --- Learning -------------------------------------------------------------------

    private class Pending(val showId: String, val from: Long, var to: Long, var at: Long)
    private var pending: Pending? = null

    /** A seek by the viewer. Several presses in a row count as one jump. */
    fun learnSeek(prefs: Prefs, showId: String, from: Long, to: Long) {
        val now = System.currentTimeMillis()
        if (to <= from) { pending = null; return }
        val p = pending
        if (p != null && p.showId == showId && now - p.at < 6000 && kotlin.math.abs(from - p.to) < 8000) { p.to = to; p.at = now }
        else pending = Pending(showId, from, to, now)
        val skip = pending ?: return
        val jump = skip.to - skip.from
        // An intro skip starts in the first 15 minutes and jumps 20 s to 3 min.
        if (skip.from <= 15 * 60_000 && jump in 20_000..180_000) {
            prefs.updateLearned(showId) { l ->
                l.copy(intros = (l.intros.filter { it.from != skip.from } + Intro(skip.from, skip.to)).takeLast(MAX_SAMPLES))
            }
        }
    }

    /** The viewer moved on to the next episode (or left) with this much of it left. */
    fun learnCreditsExit(prefs: Prefs, showId: String, timeMs: Long, durationMs: Long) {
        if (durationMs <= 0) return
        val left = durationMs - timeMs
        // Credits are usually 20 s to 8 min long; anything else wasn't the credits.
        if (left in 20_000..(8 * 60_000L) && timeMs.toDouble() / durationMs >= 0.85) {
            prefs.updateLearned(showId) { l -> l.copy(creditsLeft = (l.creditsLeft + left).takeLast(MAX_SAMPLES)) }
        }
    }
}
