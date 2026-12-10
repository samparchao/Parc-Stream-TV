package com.parcstream.tv.domain

import com.parcstream.tv.data.LibraryItem
import com.parcstream.tv.data.LibraryState
import com.parcstream.tv.data.Meta
import com.parcstream.tv.data.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class SkipAndUpNextTest {
    @Test fun readsSkipDbAndJoinsARecapToTheIntro() {
        val json = """{"segments":{"recap":{"start_ms":0,"end_ms":30000},"intro":{"start_ms":32000,"end_ms":90000},"outro":{"start_ms":2400000,"end_ms":2500000}}}"""
        val result = SkipSegments.fromSkipDb(json, 2_500_000)!!
        assertEquals(Intro(0, 90_000), result.intro)
        assertEquals(2_400_000L, result.outro)
    }

    @Test fun ignoresAnOutroPastTheEndAndEmptyAnswers() {
        assertNull(SkipSegments.fromSkipDb("""{"segments":{"outro":{"start_ms":9000000,"end_ms":9100000}}}""", 1_000_000))
        assertNull(SkipSegments.fromSkipDb("""{}""", null))
        assertNull(SkipSegments.fromSkipDb("not json", null))
    }

    @Test fun learnsOnlyFromAgreeingSkips() {
        val one = Learned(intros = listOf(Intro(10_000, 70_000)))
        assertNull(SkipSegments.fromLearned(one, 2_000_000))
        val two = Learned(intros = listOf(Intro(10_000, 70_000), Intro(12_000, 72_000)), creditsLeft = listOf(90_000, 95_000))
        val result = SkipSegments.fromLearned(two, 2_000_000)!!
        assertNotNull(result.intro)
        assertEquals(2_000_000L - 95_000, result.outro)
    }

    @Test fun mergePrefersSkipDbPerField() {
        val db = IntroOutro(Intro(1, 2), null, "skipdb")
        val learned = IntroOutro(Intro(5, 6), 100L, "learned")
        val merged = SkipSegments.merge(db, learned)!!
        assertEquals(Intro(1, 2), merged.intro)
        assertEquals(100L, merged.outro)
    }

    @Test fun findsANewEpisodeAfterTheLastWatched() {
        val now = Instant.parse("2026-12-10T12:00:00Z")
        val meta = Meta(
            id = "tt1", type = "series", name = "Show",
            videos = listOf(
                Video(id = "tt1:1:1", season = 1, episode = 1, released = "2026-10-01T00:00:00Z"),
                Video(id = "tt1:1:2", season = 1, episode = 2, released = "2026-12-05T00:00:00Z"),
                Video(id = "tt1:1:3", season = 1, episode = 3, released = "2027-01-01T00:00:00Z"),
            ),
        )
        fun item(videoId: String) = LibraryItem(id = "tt1", type = "series", state = LibraryState(videoId = videoId))
        assertEquals("tt1:1:2", UpNext.find(meta, item("tt1:1:1"), now)?.id)
        // Already watched the newest aired episode, and the next one hasn't aired.
        assertNull(UpNext.find(meta, item("tt1:1:2"), now))
    }
}
