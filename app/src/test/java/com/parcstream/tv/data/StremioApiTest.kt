package com.parcstream.tv.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StremioApiTest {
    private lateinit var server: MockWebServer
    private lateinit var api: StremioApi

    @Before fun setUp() {
        server = MockWebServer()
        server.start()
        api = StremioApi(server.url("/api").toString())
    }

    @After fun tearDown() = server.shutdown()

    @Test fun signsIn() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"result":{"authKey":"abc","user":{"_id":"u1","email":"me@example.com","extra":1}}}"""))
        val session = api.login("me@example.com", "pw")
        assertEquals("abc", session.authKey)
        val request = server.takeRequest()
        assertEquals("/api/login", request.path)
        assertTrue(request.body.readUtf8().contains("\"type\":\"Login\""))
    }

    @Test fun explainsAWrongPassword() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"error":{"message":"Wrong password","code":3}}"""))
        val error = runCatching { api.login("me@example.com", "nope") }.exceptionOrNull()
        assertTrue(error is StremioApiException)
        assertEquals("That email and password don't match a Stremio account.", error!!.message)
    }

    @Test fun readsAddonsAndSkipsBrokenOnes() = runBlocking {
        server.enqueue(MockResponse().setBody("""
            {"result":{"addons":[
              {"transportUrl":"https://comet.example/abc123/manifest.json","manifest":{"id":"comet","name":"Comet | ElfHosted","version":"1",
                "types":["movie","series"],"idPrefixes":["tt","kitsu"],"resources":[{"name":"stream","types":["movie","series"],"idPrefixes":["tt"]}],"catalogs":[]},
               "flags":{"official":false,"protected":false}},
              {"transportUrl":"https://broken/manifest.json"},
              {"transportUrl":"https://v3-cinemeta.strem.io/manifest.json","manifest":{"id":"com.linvo.cinemeta","name":"Cinemeta","version":"3",
                "types":["movie","series"],"resources":["catalog","meta"],
                "catalogs":[{"type":"movie","id":"top","extra":[{"name":"genre","options":["Action","Drama"]},{"name":"skip"}]},
                            {"type":"movie","id":"search","extra":[{"name":"search","isRequired":true}]}]}}
            ]}}
        """.trimIndent()))
        val addons = api.addons("abc")
        assertEquals(2, addons.size)
        val comet = addons[0]
        assertEquals("https://comet.example/abc123", comet.base)
        assertTrue(comet.manifest.provides("stream", "series", "tt123:1:2"))
        assertFalse(comet.manifest.provides("stream", "series", "kitsu:1"))
        assertFalse(comet.manifest.provides("meta", "movie", "tt1"))
        val cinemeta = addons[1]
        assertTrue(cinemeta.manifest.provides("meta", "movie", "tt1"))
        assertTrue(cinemeta.manifest.catalogs[0].isBoardCatalog)
        assertEquals(listOf("Action", "Drama"), cinemeta.manifest.catalogs[0].genres)
        assertFalse(cinemeta.manifest.catalogs[1].isBoardCatalog)
        assertTrue(cinemeta.manifest.catalogs[1].supportsSearch)
    }

    @Test fun readsAndWritesTheLibrary() = runBlocking {
        server.enqueue(MockResponse().setBody("""
            {"result":[{"_id":"tt1","name":"Show","type":"series","poster":"p","removed":false,"temp":false,"_ctime":"2026-01-01T00:00:00Z",
              "_mtime":"2026-01-02T00:00:00Z","state":{"lastWatched":"2026-01-02T00:00:00Z","timeWatched":1,"timeOffset":600000,
              "overallTimeWatched":5,"timesWatched":0,"flaggedWatched":0,"duration":2700000,"video_id":"tt1:2:4","watched":null,"noNotif":false},
              "behaviorHints":{"defaultVideoId":null,"featuredVideoId":null,"hasScheduledVideos":false}}]}
        """.trimIndent()))
        val items = api.library("abc")
        assertEquals("tt1:2:4", items[0].state.videoId)
        assertTrue(items[0].inContinueWatching)
        assertEquals(35, items[0].minutesLeft)
        server.takeRequest()

        server.enqueue(MockResponse().setBody("""{"result":{"success":true}}"""))
        api.putLibrary("abc", items)
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("\"collection\":\"libraryItem\""))
        assertTrue(body.contains("\"_id\":\"tt1\""))
        assertTrue(body.contains("\"video_id\":\"tt1:2:4\""))
    }
}
