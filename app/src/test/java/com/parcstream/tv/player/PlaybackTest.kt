package com.parcstream.tv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackTest {
    @Test fun leavingDuringLoadingPreventsLatePlayback() {
        val state = PlaybackState()
        state.foreground = true
        assertFalse(state.shouldPlay)
        state.foreground = false
        state.loaded = true
        assertFalse(state.shouldPlay)
        state.foreground = true
        assertTrue(state.shouldPlay)
        state.foreground = false
        assertFalse(state.shouldPlay)
    }

    @Test fun returningPreservesManualPause() {
        val state = PlaybackState()
        state.foreground = true
        state.loaded = true
        state.requested = false
        state.foreground = false
        state.foreground = true
        assertFalse(state.shouldPlay)
    }

    @Test fun nextEpisodeWaitsForRankingUnlessThereIsAlreadyAPlayableStreamAfterGrace() {
        assertTrue(NextEpisode.ready(loading = false, graceElapsed = false, hasStream = true))
        assertFalse(NextEpisode.ready(loading = true, graceElapsed = false, hasStream = true))
        assertFalse(NextEpisode.ready(loading = true, graceElapsed = true, hasStream = false))
        assertTrue(NextEpisode.ready(loading = true, graceElapsed = true, hasStream = true))
    }
}
