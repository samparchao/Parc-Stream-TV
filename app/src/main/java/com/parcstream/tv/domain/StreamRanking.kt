package com.parcstream.tv.domain

import com.parcstream.tv.data.Stream

/**
 * Understands the stream names debrid add-ons such as Comet and Torrentio produce,
 * ranks them by the user's preferences, and describes them in plain words
 * ("1080p · Comet · Plays now") so nobody has to decode "[RD+] Torrentio 1080p WEB-DL x265".
 */
object StreamRanking {

    data class Size(val bytes: Double, val label: String)

    enum class Fit(val rank: Int) { COMFORTABLE(0), UNKNOWN(1), TIGHT(1), TOO_BIG(2) }

    data class Info(
        val quality: Int?,
        val cached: Boolean?,
        val debrid: String?,
        val size: Size?,
        val hdr: Boolean,
        /** Dolby Vision with no plain HDR layer named: wrong colours on a TV without DV. */
        val dvOnly: Boolean,
        val source: String,
        val sourceName: String,
        val lastUsed: Boolean,
        val bitrate: Double? = null,
        val fit: Fit = Fit.UNKNOWN,
    )

    data class Entry(val stream: Stream, val addonName: String, val info: Info, val groupIndex: Int, val position: Int)

    data class Choice(
        val entry: Entry,
        val label: String,
        val quality: String,
        val detail: String,
        val speed: String?,
        val ready: Boolean,
    ) {
        val stream: Stream get() = entry.stream
    }

    data class Ranked(val ranked: List<Entry>, val hiddenAboveMax: Int, val hiddenUncached: Int, val total: Int)

    data class Group(val addonName: String, val streams: List<Stream>)

    data class Prefs(
        val maxQuality: Int = 1080,
        val sourceOrder: List<String> = listOf("comet", "torrentio"),
        val cachedOnly: Boolean = true,
        /** ISO 639-2 language to prefer, e.g. "eng"; streams that are only in other languages sink. */
        val language: String? = "eng",
    )

    data class Context(
        val type: String,
        val runtimeMinutes: Double? = null,
        val connectionMbps: Double? = null,
        /** What the TV reports; null = unknown, no check. */
        val displayHdr: List<String>? = null,
        /** Stream URL or name last played for this title, jumps the queue if it fits. */
        val lastUsedKey: String? = null,
    )

    private val QUALITY_PATTERNS = listOf(
        2160 to Regex("\\b(2160p|4k|uhd)\\b", RegexOption.IGNORE_CASE),
        1080 to Regex("\\b1080[pi]?\\b", RegexOption.IGNORE_CASE),
        720 to Regex("\\b720p?\\b", RegexOption.IGNORE_CASE),
        480 to Regex("\\b(480p|576p|sd|dvdrip)\\b", RegexOption.IGNORE_CASE),
    )

    private val DEBRID_TAG = Regex("\\[(RD|AD|TB|PM|DL|ED|OC|PKP|EN)(\\+|⚡|\\s*⚡|\\s*download|\\s*⬇️?|\\s*⏳)?[^\\]]*]", RegexOption.IGNORE_CASE)
    private val HDR = Regex("\\b(hdr10?\\+?|dolby ?vision|dv)\\b", RegexOption.IGNORE_CASE)
    private val DV = Regex("\\b(dolby ?vision|dv)\\b", RegexOption.IGNORE_CASE)
    private val PLAIN_HDR = Regex("\\bhdr", RegexOption.IGNORE_CASE)

    private const val UNKNOWN_BUDGET_MBPS = 12.0
    private const val HEADROOM = 0.65
    private val DEFAULT_RUNTIME = mapOf("movie" to 110.0, "series" to 45.0)

    fun qualityOf(text: String): Int? = QUALITY_PATTERNS.firstOrNull { it.second.containsMatchIn(text) }?.first

    fun cachedOf(text: String): Boolean? {
        DEBRID_TAG.find(text)?.let { tag ->
            val marker = tag.groupValues[2].trim().lowercase()
            if (marker == "+" || marker.contains("⚡")) return true
            if (marker.contains("download") || marker.contains("⬇") || marker.contains("⏳")) return false
        }
        if (Regex("⚡|\\binstant\\b|\\bcached\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) return true
        if (Regex("⬇|⏳|\\bdownload\\b|\\buncached\\b|\\bnot cached\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) return false
        return null
    }

    fun debridOf(text: String): String? = DEBRID_TAG.find(text)?.groupValues?.get(1)?.uppercase()

    private val SIZE_UNITS = mapOf("TB" to 1024.0 * 1024 * 1024 * 1024, "GB" to 1024.0 * 1024 * 1024, "MB" to 1024.0 * 1024)

    fun sizeOf(text: String): Size? {
        val match = Regex("💾\\s*([\\d.,]+)\\s*(TB|GB|MB)", RegexOption.IGNORE_CASE).find(text)
            ?: Regex("\\b(\\d+(?:[.,]\\d+)?)\\s*(TB|GB|MB)\\b", RegexOption.IGNORE_CASE).find(text)
            ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val unit = match.groupValues[2].uppercase()
        val label = if (value == Math.floor(value)) "${value.toLong()} $unit" else "$value $unit"
        return Size(value * SIZE_UNITS.getValue(unit), label)
    }

    fun sourceOf(addonName: String): String {
        val name = addonName.lowercase()
        return when {
            "comet" in name -> "comet"
            "torrentio" in name -> "torrentio"
            else -> name.trim()
        }
    }

    private fun sourceName(source: String, addonName: String) = when (source) {
        "comet" -> "Comet"
        "torrentio" -> "Torrentio"
        else -> addonName.ifBlank { "Unknown source" }
    }

    fun qualityLabel(quality: Int?) = when (quality) {
        2160 -> "4K"
        1080 -> "1080p"
        720 -> "720p"
        480 -> "SD"
        else -> "Unknown"
    }

    fun parseStream(stream: Stream, addonName: String, lastUsedKey: String? = null): Info {
        val text = stream.text
        val source = sourceOf(addonName)
        return Info(
            quality = qualityOf(text),
            cached = cachedOf(text),
            debrid = debridOf(text),
            size = sizeOf(text) ?: stream.behaviorHints?.videoSize?.let { Size(it.toDouble(), humanSize(it)) },
            hdr = HDR.containsMatchIn(text),
            dvOnly = DV.containsMatchIn(text) && !PLAIN_HDR.containsMatchIn(text),
            source = source,
            sourceName = sourceName(source, addonName),
            lastUsed = lastUsedKey != null && (stream.url == lastUsedKey || stream.behaviorHints?.bingeGroup == lastUsedKey),
        )
    }

    private fun humanSize(bytes: Long): String {
        val gb = bytes / (1024.0 * 1024 * 1024)
        return if (gb >= 1) "%.1f GB".format(gb) else "${(bytes / (1024.0 * 1024)).toLong()} MB"
    }

    /** "49 min", "1h 30min", "2h", "1:45", "95" -> minutes */
    fun parseRuntime(runtime: String?): Double? {
        if (runtime.isNullOrBlank()) return null
        Regex("^\\s*(\\d+):(\\d{2})\\s*$").find(runtime)?.let {
            return it.groupValues[1].toDouble() * 60 + it.groupValues[2].toDouble()
        }
        val hours = Regex("(\\d+(?:\\.\\d+)?)\\s*h", RegexOption.IGNORE_CASE).find(runtime)
        val minutes = Regex("(\\d+)\\s*m", RegexOption.IGNORE_CASE).find(runtime)
        if (hours != null || minutes != null) {
            val total = (hours?.groupValues?.get(1)?.toDouble()?.times(60) ?: 0.0) + (minutes?.groupValues?.get(1)?.toDouble() ?: 0.0)
            return total.takeIf { it > 0 }
        }
        return Regex("^\\s*(\\d+)\\s*$").find(runtime)?.groupValues?.get(1)?.toDouble()
    }

    fun bitrateMbps(size: Size?, runtimeMinutes: Double): Double? =
        if (size == null || runtimeMinutes <= 0) null else size.bytes * 8 / (runtimeMinutes * 60) / 1e6

    private fun budgetFor(mbps: Double?) = if (mbps != null && mbps > 0) mbps * HEADROOM else UNKNOWN_BUDGET_MBPS

    private fun fitOf(bitrate: Double?, budget: Double) = when {
        bitrate == null -> Fit.UNKNOWN
        bitrate <= budget * 0.6 -> Fit.COMFORTABLE
        bitrate <= budget -> Fit.TIGHT
        else -> Fit.TOO_BIG
    }

    fun rank(groups: List<Group>, prefs: Prefs, context: Context): Ranked {
        val order = prefs.sourceOrder.map { it.lowercase() }
        val runtime = context.runtimeMinutes?.takeIf { it > 0 } ?: DEFAULT_RUNTIME[context.type] ?: 110.0
        val budget = budgetFor(context.connectionMbps)

        val all = mutableListOf<Entry>()
        groups.forEachIndexed { groupIndex, group ->
            group.streams.forEach { stream ->
                val base = parseStream(stream, group.addonName, context.lastUsedKey)
                val bitrate = bitrateMbps(base.size, runtime)
                all += Entry(stream, group.addonName, base.copy(bitrate = bitrate, fit = fitOf(bitrate, budget)), groupIndex, all.size)
            }
        }

        fun sourceRank(entry: Entry): Int {
            val index = order.indexOf(entry.info.source)
            return if (index == -1) order.size + entry.groupIndex else index
        }
        fun fits(entry: Entry) = entry.info.fit != Fit.TOO_BIG
        val displayHdr = context.displayHdr
        fun showable(entry: Entry): Boolean {
            if (displayHdr == null || !entry.info.hdr) return true
            return if (entry.info.dvOnly) "DV" in displayHdr else displayHdr.isNotEmpty()
        }
        fun cachedRank(cached: Boolean?) = when (cached) { true -> 0; null -> 1; false -> 2 }
        fun b(value: Boolean) = if (value) 1 else 0

        var hiddenAboveMax = 0
        var hiddenUncached = 0
        val visible = all.filter { entry ->
            when {
                entry.info.quality != null && entry.info.quality > prefs.maxQuality -> { hiddenAboveMax++; false }
                prefs.cachedOnly && entry.info.cached == false -> { hiddenUncached++; false }
                else -> true
            }
        }

        // Ready to play first; then what this connection can carry (a 720p that plays
        // smoothly beats a 1080p that buffers); then what the TV can show; then the
        // highest quality; the most headroom; the preferred source; the add-on's order.
        // Last time's source jumps the queue if it fits.
        val sorted = visible.sortedWith { a, c ->
            listOf(
                b(c.info.lastUsed && fits(c)) - b(a.info.lastUsed && fits(a)),
                cachedRank(a.info.cached) - cachedRank(c.info.cached),
                Languages.mismatch(a.stream.text, prefs.language) - Languages.mismatch(c.stream.text, prefs.language),
                b(fits(c)) - b(fits(a)),
                b(showable(c)) - b(showable(a)),
                (c.info.quality ?: 0) - (a.info.quality ?: 0),
                a.info.fit.rank - c.info.fit.rank,
                sourceRank(a) - sourceRank(c),
                a.position - c.position,
            ).firstOrNull { it != 0 } ?: 0
        }
        return Ranked(sorted, hiddenAboveMax, hiddenUncached, all.size)
    }

    private fun speedOf(info: Info) = when {
        info.cached == false -> "May take minutes"
        info.fit == Fit.TOO_BIG -> "May buffer"
        info.cached == true -> "Plays now"
        else -> null
    }

    private fun describe(entry: Entry, label: String) = Choice(
        entry = entry,
        label = label,
        quality = qualityLabel(entry.info.quality),
        detail = listOfNotNull(entry.info.sourceName, entry.info.size?.label, if (entry.info.hdr) "HDR" else null).joinToString(" · "),
        speed = speedOf(entry.info),
        ready = entry.info.cached != false && entry.info.fit != Fit.TOO_BIG,
    )

    data class Picks(val best: Choice?, val options: List<Choice>)

    /**
     * The best pick plus up to [limit] alternatives that each differ in a way that is
     * easy to explain: another source, a smaller file, or simply the next best one.
     */
    fun pickOptions(ranked: List<Entry>, limit: Int = 3): Picks {
        val first = ranked.firstOrNull() ?: return Picks(null, emptyList())
        val rest = ranked.drop(1)
        val used = mutableSetOf(first)
        val options = mutableListOf<Choice>()
        fun take(entry: Entry?, label: String) {
            if (entry != null && entry !in used && options.size < limit) {
                used += entry
                options += describe(entry, label)
            }
        }
        fun ready(entry: Entry) = entry.info.cached != false && entry.info.fit != Fit.TOO_BIG
        take(
            rest.firstOrNull { ready(it) && it.info.source != first.info.source && it.info.quality == first.info.quality }
                ?: rest.firstOrNull { ready(it) && it.info.source != first.info.source },
            "Backup source",
        )
        fun smaller(entry: Entry): Boolean {
            val a = entry.info.size
            val f = first.info.size
            if (a != null && f != null && a.bytes < f.bytes * 0.6) return true
            return entry.info.quality != null && first.info.quality != null && entry.info.quality < first.info.quality
        }
        take(rest.firstOrNull { ready(it) && smaller(it) }, "Smaller file, for slow Wi-Fi")
        take(rest.firstOrNull { ready(it) && it !in used }, "Another good option")
        take(rest.firstOrNull { it.info.cached != false && it.info.fit == Fit.TOO_BIG }, "Bigger file, may buffer")
        take(rest.firstOrNull { it.info.cached == false }, "Not cached yet")
        return Picks(describe(first, "Best match"), options)
    }

    fun describeAll(ranked: List<Entry>): List<Choice> = ranked.map { describe(it, it.info.sourceName) }
}
