package com.parcstream.tv.player

object NextEpisode {
    /** Start fetching once 75% is watched, or with 8 minutes left, whichever comes first. */
    fun shouldPreload(positionMs: Long, durationMs: Long) =
        durationMs > 0 && positionMs >= 60_000 && (positionMs.toDouble() / durationMs >= 0.75 || durationMs - positionMs <= 8 * 60_000)

    /** After the grace period, a playable result is enough even if a slow add-on is pending. */
    fun ready(loading: Boolean, graceElapsed: Boolean, hasStream: Boolean) =
        !loading || (graceElapsed && hasStream)
}
