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
        /** "HEVC", "AV1" or "H.264"; null when the name doesn't say. */
        val codec: String? = null,
        /** Best audio format named, e.g. "Atmos", "TrueHD", "DTS-HD", "DD+", "AAC". */
        val audio: String? = null,
        /** Channel layout, e.g. "7.1", "5.1". */
        val channels: String? = null,
        /** "Remux", "BluRay", "WEB-DL", "WEBRip", "HDTV" or "CAM". */
        val release: String? = null,
        /** Duplicate key: the torrent hash, or the file name plus size. Null when there isn't enough to tell. */
        val dupKey: String? = null,
    ) {
        val remux: Boolean get() = release == "Remux"
    }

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

    data class Ranked(
        val ranked: List<Entry>,
        val hiddenAboveMax: Int,
        val hiddenUncached: Int,
        val total: Int,
        /** Same release offered by more than one add-on; only the best copy is kept. */
        val duplicatesHidden: Int = 0,
        /** Streams for another episode, season or year; only counted when something better was left. */
        val mismatchHidden: Int = 0,
    )

    data class Group(val addonName: String, val streams: List<Stream>)

    data class Prefs(
        val maxQuality: Int = 1080,
        val sourceOrder: List<String> = listOf("comet", "torrentio"),
        val cachedOnly: Boolean = true,
        /** ISO 639-2 language to prefer, e.g. "eng"; streams that are only in other languages sink. */
        val language: String? = "eng",
        /** 0 = no preference, 1 = prefer remuxes, 2 = avoid them (they are huge). Only breaks ties within a quality. */
        val remux: Int = 0,
    )

    data class Context(
        val type: String,
        val runtimeMinutes: Double? = null,
        val connectionMbps: Double? = null,
        /** What the TV reports; null = unknown, no check. */
        val displayHdr: List<String>? = null,
        /** Stream URL or name last played for this title, jumps the queue if it fits. */
        val lastUsedKey: String? = null,
        /** Video codecs the TV has no decoder for ("AV1", "HEVC"); those streams sink. */
        val unsupportedCodecs: Set<String> = emptySet(),
        /** The requested episode, so streams for a different one can be dropped. */
        val season: Int? = null,
        val episode: Int? = null,
        /** The film's year and title, so a different film with a similar name can be dropped. */
        val year: Int? = null,
        val title: String? = null,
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

    private val CODECS = listOf(
        "AV1" to Regex("\\bav1\\b", RegexOption.IGNORE_CASE),
        "HEVC" to Regex("\\b(hevc|[xh]\\.?265)\\b", RegexOption.IGNORE_CASE),
        "H.264" to Regex("\\b(avc|[xh]\\.?264)\\b", RegexOption.IGNORE_CASE),
    )

    /** Best first; the index is the audio rank. */
    private val AUDIO = listOf(
        "Atmos" to Regex("\\batmos\\b", RegexOption.IGNORE_CASE),
        "TrueHD" to Regex("\\btrue[ .-]?hd\\b", RegexOption.IGNORE_CASE),
        "DTS-X" to Regex("\\bdts[ .:-]?x\\b", RegexOption.IGNORE_CASE),
        "DTS-HD" to Regex("\\bdts[ .-]?(hd|ma)\\b", RegexOption.IGNORE_CASE),
        "DTS" to Regex("\\bdts\\b", RegexOption.IGNORE_CASE),
        "DD+" to Regex("\\b(ddp|dd\\+|e[ .-]?ac-?3|eac3)(?=[\\s.\\d]|$)", RegexOption.IGNORE_CASE),
        "DD" to Regex("\\b(dd|ac-?3)(?=[\\s.\\d]|$)", RegexOption.IGNORE_CASE),
        "AAC" to Regex("\\baac\\b", RegexOption.IGNORE_CASE),
    )

    private val CHANNELS = Regex("(?<!\\d)([2578])[ .]([01])(?![\\d])")

    private val RELEASES = listOf(
        "Remux" to Regex("\\bremux\\b", RegexOption.IGNORE_CASE),
        "CAM" to Regex("\\b(cam|camrip|hdcam|ts|telesync|hdts)\\b", RegexOption.IGNORE_CASE),
        "WEB-DL" to Regex("\\bweb[ .-]?dl\\b", RegexOption.IGNORE_CASE),
        "WEBRip" to Regex("\\bweb[ .-]?rip\\b", RegexOption.IGNORE_CASE),
        "BluRay" to Regex("\\b(blu[ .-]?ray|bdrip|brrip)\\b", RegexOption.IGNORE_CASE),
        "HDTV" to Regex("\\bhdtv\\b", RegexOption.IGNORE_CASE),
        "WEB-DL" to Regex("\\bweb\\b", RegexOption.IGNORE_CASE),
    )

    fun codecOf(text: String): String? = CODECS.firstOrNull { it.second.containsMatchIn(text) }?.first

    fun audioOf(text: String): String? = AUDIO.firstOrNull { it.second.containsMatchIn(text) }?.first

    private fun audioRank(audio: String?) = audio?.let { name -> AUDIO.indexOfFirst { it.first == name } }?.takeIf { it >= 0 }?.let { AUDIO.size - it } ?: 0

    fun channelsOf(text: String): String? = CHANNELS.find(text)?.let { "${it.groupValues[1]}.${it.groupValues[2]}" }

    fun releaseOf(text: String): String? = RELEASES.firstOrNull { it.second.containsMatchIn(text) }?.first

    /**
     * Two add-ons often list the same release. The torrent hash identifies it exactly; failing that the same
     * file name with the same size (to the nearest 0.1 GB) does. Without either, nothing is merged.
     */
    fun dupKeyOf(stream: Stream, size: Size?): String? {
        stream.infoHash?.takeIf { it.isNotBlank() }?.let { return "hash:" + it.lowercase() }
        val hintName = stream.behaviorHints?.filename
        val name = hintName
            ?: Regex("📄\\s*(.+)").find(stream.description.orEmpty())?.groupValues?.get(1)
            ?: stream.description?.lineSequence()?.firstOrNull()
        val normalised = name?.lowercase()?.filter { it.isLetterOrDigit() }.orEmpty()
        if (normalised.length < 12 || size == null) return null
        return "file:$normalised:${Math.round(size.bytes / (1024.0 * 1024 * 1024) * 10)}"
    }

    private val EP_TAG = Regex("\\bs(\\d{1,2})[ ._-]?e(\\d{1,3})(?:[ ._-]?(?:-[ ._]?)?e?(\\d{1,3}))?", RegexOption.IGNORE_CASE)
    private val X_TAG = Regex("\\b(\\d{1,2})x(\\d{2,3})\\b", RegexOption.IGNORE_CASE)
    private val SEASON_WORD = Regex("\\bseasons?[ ._]?(\\d{1,2})(?:[ ._]?(?:-|to|&)[ ._]?(?:s(?:eason)?[ ._]?)?(\\d{1,2}))?", RegexOption.IGNORE_CASE)
    private val SEASON_RANGE = Regex("\\bs(\\d{1,2})[ ._]?-[ ._]?s(\\d{1,2})\\b", RegexOption.IGNORE_CASE)
    private val SEASON_ONLY = Regex("\\bs(\\d{1,2})\\b(?![ ._-]?e\\d)", RegexOption.IGNORE_CASE)
    private val YEAR = Regex("(?<!\\d)(19\\d{2}|20\\d{2})(?!\\d)")

    /**
     * True only when the stream clearly names another episode or season. A tag that matches the
     * request anywhere keeps it (so "S01E01-E03" and full-season packs stay), and a name with no
     * tag at all is never dropped.
     */
    fun wrongEpisode(text: String, season: Int, episode: Int): Boolean {
        val tags = EP_TAG.findAll(text).map {
            val e = it.groupValues[2].toInt()
            Triple(it.groupValues[1].toInt(), e, it.groupValues[3].toIntOrNull()?.takeIf { end -> end >= e } ?: e)
        }.toList() + X_TAG.findAll(text).map { Triple(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[2].toInt()) }.toList()
        if (tags.isNotEmpty()) return tags.none { (s, from, to) -> s == season && episode in from..to }
        // No episode named: a season pack. Keep it if it covers this season.
        val covered = mutableListOf<IntRange>()
        SEASON_RANGE.findAll(text).forEach { covered += it.groupValues[1].toInt()..it.groupValues[2].toInt() }
        SEASON_WORD.findAll(text).forEach { covered += it.groupValues[1].toInt()..(it.groupValues[2].toIntOrNull() ?: it.groupValues[1].toInt()) }
        SEASON_ONLY.findAll(text).forEach { covered += it.groupValues[1].toInt()..it.groupValues[1].toInt() }
        return covered.isNotEmpty() && covered.none { season in it }
    }

    /** True only when every year in the name is another year (a year that is part of the title doesn't count). */
    fun wrongYear(text: String, year: Int, title: String?): Boolean {
        val inTitle = title?.let { t -> YEAR.findAll(t).map { it.value.toInt() }.toSet() }.orEmpty()
        val years = YEAR.findAll(text).map { it.value.toInt() }.filter { it !in inTitle && it <= java.time.Year.now().value + 1 }.toList()
        return years.isNotEmpty() && years.none { kotlin.math.abs(it - year) <= 1 }
    }

    private fun wrongTitle(stream: Stream, context: Context): Boolean {
        val text = listOfNotNull(stream.behaviorHints?.filename, stream.text).joinToString(" ")
        if (context.season != null && context.episode != null) return wrongEpisode(text, context.season, context.episode)
        if (context.type == "movie" && context.year != null) return wrongYear(text, context.year, context.title)
        return false
    }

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
        val size = sizeOf(text) ?: stream.behaviorHints?.videoSize?.let { Size(it.toDouble(), humanSize(it)) }
        return Info(
            quality = qualityOf(text),
            cached = cachedOf(text),
            debrid = debridOf(text),
            size = size,
            codec = codecOf(text),
            audio = audioOf(text),
            channels = channelsOf(text),
            release = releaseOf(text),
            dupKey = dupKeyOf(stream, size),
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

        fun codecOk(entry: Entry) = entry.info.codec == null || entry.info.codec !in context.unsupportedCodecs

        // The same release from two add-ons: keep the copy that is cached, then from the preferred source.
        val keepers = all.filter { it.info.dupKey != null }.groupBy { it.info.dupKey }.mapValues { (_, copies) ->
            copies.sortedWith(compareBy<Entry>({ cachedRank(it.info.cached) }, { sourceRank(it) }, { it.position })).first()
        }
        val unique = all.filter { entry -> entry.info.dupKey == null || keepers[entry.info.dupKey] === entry }
        val duplicatesHidden = all.size - unique.size

        // Streams for another episode or film. Never empty the list on this alone: if nothing matches, trust the add-ons.
        val matching = unique.filter { !wrongTitle(it.stream, context) }
        val pool = if (matching.isEmpty()) unique else matching
        val mismatchHidden = unique.size - pool.size

        var hiddenAboveMax = 0
        var hiddenUncached = 0
        val visible = pool.filter { entry ->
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
                b(codecOk(c)) - b(codecOk(a)),
                b(c.info.release != "CAM") - b(a.info.release != "CAM"),
                (c.info.quality ?: 0) - (a.info.quality ?: 0),
                when (prefs.remux) { 1 -> b(c.info.remux) - b(a.info.remux); 2 -> b(a.info.remux) - b(c.info.remux); else -> 0 },
                audioRank(c.info.audio) - audioRank(a.info.audio),
                a.info.fit.rank - c.info.fit.rank,
                sourceRank(a) - sourceRank(c),
                a.position - c.position,
            ).firstOrNull { it != 0 } ?: 0
        }
        return Ranked(sorted, hiddenAboveMax, hiddenUncached, all.size, duplicatesHidden, mismatchHidden)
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
        detail = listOfNotNull(
            entry.info.sourceName,
            entry.info.size?.label,
            entry.info.release,
            entry.info.codec,
            if (entry.info.hdr) "HDR" else null,
            listOfNotNull(entry.info.audio, entry.info.channels).joinToString(" ").ifBlank { null },
        ).joinToString(" · "),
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
