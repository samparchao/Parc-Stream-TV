package com.parcstream.tv.domain

import com.parcstream.tv.data.MetaPreview

/**
 * "More in this collection", worked out from titles alone: the add-ons don't say which films belong
 * together, but sequels share a name ("Shrek 2", "Alien: Covenant").
 */
object Franchise {
    private val SEQUEL_TAIL = Regex("""\s+(?:part\s+)?(?:\d{1,2}|[ivx]{1,5})$""", RegexOption.IGNORE_CASE)

    /** The shared part of the name, or null when it is too short to search on safely. */
    fun baseOf(name: String): String? {
        var base = name.substringBefore(":").substringBefore(" - ").trim()
        base = base.replace(SEQUEL_TAIL, "").trim()
        return base.takeIf { it.length >= 4 }
    }

    /** Titles from [found] that look like part of the same series as [current], oldest first. */
    fun related(current: MetaPreview, found: List<MetaPreview>): List<MetaPreview> {
        val base = baseOf(current.name) ?: return emptyList()
        val start = Regex("^" + Regex.escape(base) + "(?![\\p{L}])", RegexOption.IGNORE_CASE)
        return found.filter { it.id != current.id && it.type == current.type && start.containsMatchIn(it.name) }
            .distinctBy { it.id }
            .sortedBy { it.year?.toIntOrNull() ?: 9999 }
    }
}
