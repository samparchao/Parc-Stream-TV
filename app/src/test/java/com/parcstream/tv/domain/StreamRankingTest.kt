package com.parcstream.tv.domain

import com.parcstream.tv.data.Stream
import com.parcstream.tv.domain.StreamRanking.Context
import com.parcstream.tv.domain.StreamRanking.Fit
import com.parcstream.tv.domain.StreamRanking.Group
import com.parcstream.tv.domain.StreamRanking.Prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamRankingTest {
    private fun s(name: String, description: String) = Stream(name = name, description = description, url = "https://x/$name/$description".hashCode().toString())

    private val torrentio = Group(
        "Torrentio",
        listOf(
            s("[RD+] Torrentio\n4k DV | HDR", "Show.S02E04.2160p.WEB-DL.DV.HDR.x265\n👤 40 💾 8.4 GB ⚙️ TPB"),
            s("[RD+] Torrentio\n1080p", "Show.S02E04.1080p.WEB.h264\n👤 120 💾 2.1 GB ⚙️ EZTV"),
            s("[RD download] Torrentio\n1080p", "Show.S02E04.1080p.AMZN.WEB-DL\n👤 9 💾 3.5 GB"),
            s("[RD+] Torrentio\n720p", "Show.S02E04.720p.WEB.h264\n💾 900 MB"),
        ),
    )
    private val comet = Group(
        "Comet | ElfHosted",
        listOf(
            s("[RD⚡] Comet 1080p", "📄 Show.S02E04.1080p.WEB.H264\n💾 2.3 GB 🔎 TorrentGalaxy"),
            s("[RD⬇️] Comet 1080p", "📄 Show.S02E04.1080p.HMAX.WEB-DL\n💾 4.0 GB"),
            s("[RD⚡] Comet 720p", "📄 Show.S02E04.720p\n💾 1.1 GB"),
        ),
    )
    private val defaults = Prefs(maxQuality = 1080, sourceOrder = listOf("comet", "torrentio"), cachedOnly = true)
    // The JS tests ran with no type, which means the default (movie) runtime.
    private val series = Context(type = "movie")

    @Test fun readsTorrentioNames() {
        val info = StreamRanking.parseStream(torrentio.streams[0], torrentio.addonName)
        assertEquals(2160, info.quality)
        assertEquals(true, info.cached)
        assertEquals("RD", info.debrid)
        assertTrue(info.hdr)
        assertEquals("torrentio", info.source)
        assertEquals(false, StreamRanking.parseStream(torrentio.streams[2], "Torrentio").cached)
        assertEquals("900 MB", StreamRanking.parseStream(torrentio.streams[3], "Torrentio").size?.label)
    }

    @Test fun readsCometMarkers() {
        val info = StreamRanking.parseStream(comet.streams[0], comet.addonName)
        assertEquals(1080, info.quality)
        assertEquals(true, info.cached)
        assertEquals("Comet", info.sourceName)
        assertEquals(false, StreamRanking.parseStream(comet.streams[1], comet.addonName).cached)
    }

    @Test fun leavesUnknownStreamsUnknown() {
        val info = StreamRanking.parseStream(Stream(name = "Some addon", description = "A video"), "Other")
        assertNull(info.quality)
        assertNull(info.cached)
        assertNull(info.debrid)
    }

    @Test fun prefersCachedCometAndHides4kAndUncached() {
        val result = StreamRanking.rank(listOf(torrentio, comet), defaults, series)
        assertEquals(1, result.hiddenAboveMax)
        assertEquals(2, result.hiddenUncached)
        assertEquals("comet", result.ranked[0].info.source)
        assertEquals(1080, result.ranked[0].info.quality)
        assertEquals("torrentio", result.ranked[1].info.source)
        assertEquals(1080, result.ranked[1].info.quality)
    }

    @Test fun followsSourceOrder() {
        val result = StreamRanking.rank(listOf(torrentio, comet), defaults.copy(sourceOrder = listOf("torrentio", "comet")), series)
        assertEquals("torrentio", result.ranked[0].info.source)
    }

    @Test fun allows4kOnceEnabled() {
        val result = StreamRanking.rank(listOf(torrentio, comet), defaults.copy(maxQuality = 2160), series)
        assertEquals(2160, result.ranked[0].info.quality)
    }

    @Test fun putsLastUsedFirst() {
        val key = torrentio.streams[3].url
        val result = StreamRanking.rank(listOf(torrentio, comet), defaults, series.copy(lastUsedKey = key))
        assertEquals("torrentio", result.ranked[0].info.source)
        assertEquals(720, result.ranked[0].info.quality)
    }

    @Test fun offersBackupAndSmallerFile() {
        val picks = StreamRanking.pickOptions(StreamRanking.rank(listOf(torrentio, comet), defaults, series).ranked)
        assertEquals("1080p", picks.best?.quality)
        assertEquals("Plays now", picks.best?.speed)
        assertEquals(listOf("Backup source", "Smaller file, for slow Wi-Fi", "Another good option"), picks.options.map { it.label })
        assertTrue(picks.options[0].detail.contains("Torrentio"))
    }

    @Test fun notCachedLastWhenAllowed() {
        val picks = StreamRanking.pickOptions(StreamRanking.rank(listOf(torrentio, comet), defaults.copy(cachedOnly = false), series).ranked, 4)
        val last = picks.options.last()
        assertEquals("Not cached yet", last.label)
        assertEquals("May take minutes", last.speed)
        assertEquals(false, last.ready)
    }

    @Test fun handlesNoStreams() {
        val picks = StreamRanking.pickOptions(emptyList())
        assertNull(picks.best)
        assertTrue(picks.options.isEmpty())
    }

    private val movie = Group(
        "Comet",
        listOf(
            s("[RD⚡] Comet 1080p", "Film.2023.1080p.BluRay.REMUX\n💾 25 GB"),
            s("[RD⚡] Comet 1080p", "Film.2023.1080p.BluRay.x264\n💾 8 GB"),
            s("[RD⚡] Comet 720p", "Film.2023.720p.WEB\n💾 2 GB"),
        ),
    )

    @Test fun skipsHugeFileOnModestConnection() {
        val ranked = StreamRanking.rank(listOf(movie), defaults, Context("movie", 120.0, 20.0)).ranked
        assertEquals(1080, ranked[0].info.quality)
        assertEquals(Fit.TIGHT, ranked[0].info.fit)
        assertEquals("8 GB", ranked[0].info.size?.label)
        assertEquals("25 GB", ranked.last().info.size?.label)
    }

    @Test fun prefersSmooth720OverBuffering1080() {
        val ranked = StreamRanking.rank(listOf(movie), defaults, Context("movie", 120.0, 6.0)).ranked
        assertEquals(720, ranked[0].info.quality)
        val options = StreamRanking.pickOptions(ranked).options
        assertTrue(options.any { it.speed == "May buffer" && !it.ready })
    }

    @Test fun assumesModestConnectionUntilMeasured() {
        val ranked = StreamRanking.rank(listOf(movie), defaults, Context("movie", 120.0)).ranked
        assertEquals("8 GB", ranked[0].info.size?.label)
    }

    @Test fun readsRuntimes() {
        assertEquals(49.0, StreamRanking.parseRuntime("49 min")!!, 0.0)
        assertEquals(90.0, StreamRanking.parseRuntime("1h 30min")!!, 0.0)
        assertEquals(120.0, StreamRanking.parseRuntime("2h")!!, 0.0)
        assertEquals(105.0, StreamRanking.parseRuntime("1:45")!!, 0.0)
        assertEquals(95.0, StreamRanking.parseRuntime("95")!!, 0.0)
        assertNull(StreamRanking.parseRuntime(null))
    }

    @Test fun movesHdrTheTvCantShowDown() {
        val fourK = Group(
            "Torrentio",
            listOf(
                s("[RD+] Torrentio\n4k DV", "Film.2160p.WEB-DL.DV.x265\n💾 9 GB"),
                s("[RD+] Torrentio\n4k HDR", "Film.2160p.WEB-DL.HDR10.x265\n💾 9 GB"),
                s("[RD+] Torrentio\n4k", "Film.2160p.WEB-DL.x265\n💾 9 GB"),
            ),
        )
        fun order(hdr: List<String>?) = StreamRanking.rank(listOf(fourK), defaults.copy(maxQuality = 2160), Context("movie", 120.0, 200.0, hdr))
            .ranked.map { if (!it.info.hdr) "sdr" else if (it.info.dvOnly) "dv" else "hdr" }
        assertEquals(listOf("dv", "hdr", "sdr"), order(null))
        assertEquals(listOf("hdr", "sdr", "dv"), order(listOf("HDR10")))
        assertEquals(listOf("sdr", "dv", "hdr"), order(emptyList()))
    }

    @Test fun readsCodecAudioAndRelease() {
        val info = StreamRanking.parseStream(
            s("[RD⚡] Comet 2160p", "Film.2023.2160p.BluRay.REMUX.HEVC.HDR.TrueHD.Atmos.7.1\n💾 60 GB"),
            "Comet",
        )
        assertEquals("HEVC", info.codec)
        assertEquals("Atmos", info.audio)
        assertEquals("7.1", info.channels)
        assertEquals("Remux", info.release)
        assertTrue(info.remux)
        val web = StreamRanking.parseStream(s("[RD⚡] Comet 1080p", "Show.S01E01.1080p.WEB-DL.DDP5.1.H.264-GRP\n💾 2 GB"), "Comet")
        assertEquals("H.264", web.codec)
        assertEquals("DD+", web.audio)
        assertEquals("5.1", web.channels)
        assertEquals("WEB-DL", web.release)
        assertEquals("AV1", StreamRanking.codecOf("Film 1080p AV1 Opus"))
        assertEquals("DTS-HD", StreamRanking.audioOf("Film.1080p.BluRay.DTS-HD.MA.5.1"))
        assertEquals("DD", StreamRanking.audioOf("Film.1080p.WEB.AC3"))
        assertNull(StreamRanking.audioOf("Film.1080p.WEB"))
    }

    @Test fun mergesSameReleaseFromTwoAddons() {
        val a = Group("Torrentio", listOf(Stream(name = "[RD+] Torrentio 1080p", description = "Film.2023.1080p.WEB-DL.x264\n💾 2.0 GB", url = "https://a/1", infoHash = "ABCDEF")))
        val b = Group("Comet", listOf(Stream(name = "[RD⚡] Comet 1080p", description = "📄 Film.2023.1080p.WEB-DL.x264\n💾 2.0 GB", url = "https://b/1", infoHash = "abcdef")))
        val result = StreamRanking.rank(listOf(a, b), defaults, series)
        assertEquals(1, result.ranked.size)
        assertEquals(1, result.duplicatesHidden)
        // Comet is first in the source order, so its copy is kept.
        assertEquals("comet", result.ranked[0].info.source)
    }

    @Test fun mergesSameFileNameAndSizeButNotDifferentSizes() {
        val a = Group("Torrentio", listOf(
            Stream(name = "[RD+] Torrentio 1080p", description = "Film.2023.1080p.WEB-DL.x264\n💾 2.0 GB", url = "https://a/1"),
            Stream(name = "[RD+] Torrentio 1080p", description = "Film.2023.1080p.WEB-DL.x264.PROPER\n💾 3.5 GB", url = "https://a/2"),
        ))
        val b = Group("Comet", listOf(Stream(name = "[RD⚡] Comet 1080p", description = "📄 Film.2023.1080p.WEB-DL.x264\n💾 2.0 GB", url = "https://b/1")))
        val result = StreamRanking.rank(listOf(a, b), defaults, series)
        assertEquals(2, result.ranked.size)
        assertEquals(1, result.duplicatesHidden)
        // Streams with no hash and no size are never merged.
        val bare = Group("X", listOf(Stream(name = "a 1080p", description = "same", url = "https://c/1"), Stream(name = "a 1080p", description = "same", url = "https://c/2")))
        assertEquals(2, StreamRanking.rank(listOf(bare), defaults.copy(cachedOnly = false), series).ranked.size)
    }

    @Test fun remuxPreferenceOnlyBreaksTiesWithinQuality() {
        val group = Group("Comet", listOf(
            s("[RD⚡] Comet 1080p", "Film.2023.1080p.WEB-DL.x264\n💾 2 GB"),
            s("[RD⚡] Comet 1080p", "Film.2023.1080p.BluRay.REMUX.AVC\n💾 8 GB"),
        ))
        val fast = Context("movie", 120.0, 100.0)
        assertTrue(StreamRanking.rank(listOf(group), defaults.copy(remux = 1), fast).ranked[0].info.remux)
        assertEquals(false, StreamRanking.rank(listOf(group), defaults.copy(remux = 2), fast).ranked[0].info.remux)
    }

    @Test fun sinksCodecsTheTvCannotDecodeAndPrefersBetterAudio() {
        val group = Group("Comet", listOf(
            s("[RD⚡] Comet 1080p", "Film.2023.1080p.WEB-DL.AV1.AAC\n💾 1 GB"),
            s("[RD⚡] Comet 1080p", "Film.2023.1080p.WEB-DL.x264.AAC\n💾 2 GB"),
            s("[RD⚡] Comet 1080p", "Film.2023.1080p.WEB-DL.x264.DDP5.1\n💾 2.2 GB"),
        ))
        val ranked = StreamRanking.rank(listOf(group), defaults, Context("movie", 120.0, 100.0, unsupportedCodecs = setOf("AV1"))).ranked
        assertEquals("AV1", ranked.last().info.codec)
        assertEquals("DD+", ranked[0].info.audio)
        assertTrue(StreamRanking.describeAll(ranked)[0].detail.contains("H.264"))
    }

    @Test fun dropsOnlyStreamsForAnotherEpisode() {
        assertTrue(StreamRanking.wrongEpisode("Show.S02E05.1080p", 2, 4))
        assertTrue(StreamRanking.wrongEpisode("Show.S01E04.1080p", 2, 4))
        assertEquals(false, StreamRanking.wrongEpisode("Show.S02E04.1080p", 2, 4))
        assertEquals(false, StreamRanking.wrongEpisode("Show.S02E03-E05.1080p", 2, 4))
        assertEquals(false, StreamRanking.wrongEpisode("Show.Season.2.Complete.1080p", 2, 4))
        assertEquals(false, StreamRanking.wrongEpisode("Show.S01-S03.COMPLETE", 2, 4))
        assertTrue(StreamRanking.wrongEpisode("Show.S03.COMPLETE", 2, 4))
        assertEquals(false, StreamRanking.wrongEpisode("Show 1080p WEB", 2, 4))
    }

    @Test fun dropsOnlyAnotherFilmsYear() {
        assertTrue(StreamRanking.wrongYear("Dune.1984.1080p.BluRay", 2021, "Dune"))
        assertEquals(false, StreamRanking.wrongYear("Dune.2021.1080p", 2021, "Dune"))
        assertEquals(false, StreamRanking.wrongYear("1917.2019.1080p", 2019, "1917"))
        assertEquals(false, StreamRanking.wrongYear("2012.1080p.BluRay", 2009, "2012"))
        assertEquals(false, StreamRanking.wrongYear("Movie.1080p", 2009, "Movie"))
    }
}
