package com.parcstream.tv.player

import com.parcstream.tv.data.Addon
import com.parcstream.tv.data.Repository
import com.parcstream.tv.data.Settings
import com.parcstream.tv.data.Stream
import com.parcstream.tv.data.Video
import com.parcstream.tv.domain.StreamRanking
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

object NextEpisode {
    /** Start fetching once 75% is watched, or with 8 minutes left, whichever comes first. */
    fun shouldPreload(positionMs: Long, durationMs: Long) =
        durationMs > 0 && positionMs >= 60_000 && (positionMs.toDouble() / durationMs >= 0.75 || durationMs - positionMs <= 8 * 60_000)

    /**
     * The stream the chooser will pick for the next episode: same release and source as the
     * current one when the add-on offers it (the "binge group"), else the best-ranked.
     */
    suspend fun pick(
        repo: Repository,
        addons: List<Addon>,
        type: String,
        next: Video,
        settings: Settings,
        current: Stream,
        runtimeMin: Double?,
        showId: String,
        displayHdr: List<String>,
    ): Stream? = coroutineScope {
        val groups = addons.filter { it.manifest.provides("stream", type, next.id) }.map { addon ->
            async {
                val streams = withTimeoutOrNull(15_000) { runCatching { repo.addonClient.streams(addon, type, next.id) }.getOrNull() }
                StreamRanking.Group(addon.manifest.name, streams.orEmpty().filter { it.playable })
            }
        }.map { it.await() }
        val connection = settings.connectionMbps ?: repo.prefs.measuredMbps
        StreamRanking.rank(
            groups,
            StreamRanking.Prefs(settings.maxQuality, settings.sourceOrder, settings.cachedOnly, settings.language),
            StreamRanking.Context(type, runtimeMin, connection, displayHdr, repo.prefs.lastStreamKey(showId)),
        ).ranked.firstOrNull()?.stream
    }
}
