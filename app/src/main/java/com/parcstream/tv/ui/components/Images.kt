package com.parcstream.tv.ui.components

import com.parcstream.tv.data.LibraryItem
import com.parcstream.tv.data.MetaPreview

/**
 * Artwork from Stremio's image service for IMDb titles. "small" and "medium"
 * sizes keep decoding fast on a Fire TV Stick; the full-size originals are
 * several megabytes each.
 */
object Art {
    private const val HUB = "https://images.metahub.space"

    private fun isImdb(id: String) = id.startsWith("tt")

    fun poster(meta: MetaPreview): String? = meta.poster ?: if (isImdb(meta.id)) "$HUB/poster/small/${meta.id}/img" else null

    fun poster(item: LibraryItem): String? = item.poster ?: if (isImdb(item.id)) "$HUB/poster/small/${item.id}/img" else null

    fun backdrop(id: String, fallback: String? = null): String? =
        if (isImdb(id)) "$HUB/background/medium/$id/img" else fallback

    fun wide(id: String, fallback: String? = null): String? =
        if (isImdb(id)) "$HUB/background/small/$id/img" else fallback

    fun logo(id: String, fallback: String? = null): String? =
        fallback ?: if (isImdb(id)) "$HUB/logo/medium/$id/img" else null
}
