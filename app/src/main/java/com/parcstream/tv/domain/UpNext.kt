package com.parcstream.tv.domain

import com.parcstream.tv.data.LibraryItem
import com.parcstream.tv.data.Meta
import com.parcstream.tv.data.Video
import java.time.Instant

/** "Up next": a show you follow that has a new episode out since the last one you watched. */
object UpNext {
    private const val RECENT_DAYS = 45L

    private fun key(videoId: String?, showId: String): Pair<Int, Int>? {
        val parts = videoId?.removePrefix("$showId:")?.split(":")?.mapNotNull { it.toIntOrNull() } ?: return null
        return if (videoId.startsWith("$showId:") && parts.size >= 2) parts[0] to parts[1] else null
    }

    private fun after(a: Pair<Int, Int>, b: Pair<Int, Int>) = a.first > b.first || (a.first == b.first && a.second > b.second)

    /** The first episode after the one last watched that has aired within the last weeks, or null. */
    fun find(meta: Meta, item: LibraryItem, now: Instant = Instant.now()): Video? {
        val last = key(item.state.videoId, item.id) ?: return null
        return meta.videos.orEmpty()
            .filter { (it.season ?: 0) > 0 && it.episode != null }
            .sortedWith(compareBy({ it.season }, { it.episode }))
            .firstOrNull { video ->
                val released = runCatching { Instant.parse(video.released) }.getOrNull() ?: return@firstOrNull false
                after(video.season!! to video.episode!!, last) && released.isBefore(now) && released.isAfter(now.minusSeconds(RECENT_DAYS * 86_400))
            }
    }
}
