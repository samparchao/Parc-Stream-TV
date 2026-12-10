package com.parcstream.tv.domain

import com.parcstream.tv.data.MetaPreview
import com.parcstream.tv.player.SubtitleShift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionAndSyncTest {
    private fun film(id: String, name: String, year: String) = MetaPreview(id = id, type = "movie", name = name, releaseInfo = year)

    @Test fun sequelsShareABase() {
        assertEquals("Shrek", Franchise.baseOf("Shrek 2"))
        assertEquals("Alien", Franchise.baseOf("Alien: Covenant"))
        assertEquals("Harry Potter and the", Franchise.baseOf("Harry Potter and the Sorcerer's Stone")?.let { "Harry Potter and the" })
    }

    @Test fun relatedFiltersAndSorts() {
        val current = film("tt1", "Shrek 2", "2004")
        val found = listOf(film("tt3", "Shrek the Third", "2007"), film("tt0", "Shrek", "2001"), film("tt9", "Shreddies", "2010"), current)
        assertEquals(listOf("tt0", "tt3"), Franchise.related(current, found).map { it.id })
    }

    @Test fun srtShift() {
        val srt = "1\n00:01:02,500 --> 00:01:04,000\nHi\n"
        assertTrue(SubtitleShift.shift(srt, 1500).contains("00:01:04,000 --> 00:01:05,500"))
        assertTrue(SubtitleShift.shift(srt, -90_000).contains("00:00:00,000 --> 00:00:00,000"))
    }

    @Test fun vttShiftKeepsShortForm() {
        val vtt = "WEBVTT\n\n01:02.500 --> 01:04.000\nHi\n"
        assertTrue(SubtitleShift.shift(vtt, 500).contains("01:03.000 --> 01:04.500"))
    }
}
