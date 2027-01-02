package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.SegmentCategory
import com.dhs0319.bills.core.model.SponsorBlockServer
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SponsorBlockRepositoryTest {
    @Test
    fun parsesOnlyCurrentPartAndPreservesPointMarkers() {
        val data = """[
            {"cid":7,"category":"intro","actionType":"skip","segment":[3.001,8]},
            {"cid":"7","category":"poi_highlight","actionType":"poi","segment":[1.5555,1.5555]},
            {"cid":"8","category":"sponsor","actionType":"skip","segment":[1,3]},
            {"category":"sponsor","actionType":"skip","segment":[1,3]},
            {"cid":7,"category":"sponsor","actionType":"full","segment":[0,0]},
            {"cid":7,"category":"sponsor","actionType":"mute","segment":[0,2]},
            {"cid":7,"category":"sponsor","actionType":"skip","segment":[2,1]},
            {"cid":7,"category":"intro","actionType":"skip","segment":[3.001,8]},
            {"cid":7,"category":"intro","actionType":"skip","segment":[-1,2]},
            {"cid":7,"category":"other","actionType":"skip","segment":[0,3]},
            {"cid":7,"category":"intro","actionType":"skip","segment":[0,"NaN"]},
            {"cid":7,"category":"intro","actionType":"skip","segment":[0,1],"votes":-1},
            {"cid":7,"category":"intro","actionType":"skip","segment":[0,{}]},null
        ]"""
        assertEquals(listOf(
            SponsorSegment(SegmentCategory.Highlight, 1556, 1556),
            SponsorSegment(SegmentCategory.Intro, 3001, 8000)
        ), parseSponsorSegments(data, 7))
    }

    @Test
    fun catalogRequestsRejectOversizedAndUnsuccessfulResponses() = runTest {
        var content = "{}"
        var status = 200
        val repository = SponsorBlockRepository(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("no-cache", request.header("Cache-Control"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("test").code(status)
                .body(content.toResponseBody("application/json".toMediaType())).build()
        }.build())
        val url = "https://example.org/servers.json"
        assertEquals(content, repository.fetchServerList(url))
        status = 503
        assertNull(repository.fetchServerList(url))
        status = 200
        content = "x".repeat(MAX_CATALOG_BYTES.toInt() + 1)
        assertNull(repository.fetchServerList(url))
    }

    @Test
    fun segmentCacheSeparatesServersVideosAndPartsAndExpiresAfterFiveMinutes() = runTest {
        var time = 0L
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            val request = chain.request()
            val cid = request.url.queryParameter("cid")
            val body = """[{"cid":$cid,"category":"intro","actionType":"skip","segment":[1,3]}]"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("test").code(200)
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val repository = SponsorBlockRepository(client) { time }
        val server = SponsorBlockServer.Primary
        val result = repository.segments(server, "BVtest", 1)
        assertEquals(1, result.size)
        repository.segments(server, "BVtest", 2)
        repository.segments(server, "BVother", 1)
        repository.segments(SponsorBlockServer.Cloudflare, "BVtest", 1)
        time = 299_999L
        assertEquals(result, repository.segments(server, "BVtest", 1))
        assertEquals(4, calls)
        time++
        assertEquals(result, repository.segments(server, "BVtest", 1))
        assertEquals(5, calls)
    }

    @Test
    fun onlyValidEmptyResponsesAreCached() = runTest {
        val responses = ArrayDeque(listOf("{}", "not json", "[]"))
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("test").code(200)
                .body(responses.removeFirst().toResponseBody("application/json".toMediaType())).build()
        }.build()
        val repository = SponsorBlockRepository(client) { 0L }
        repeat(4) { assertTrue(repository.segments(SponsorBlockServer.Primary, "BVtest", 1).isEmpty()) }
        assertTrue(responses.isEmpty())
    }

    @Test
    fun connectionCheckValidatesResponseAndPlaybackToleratesFailures() = runTest {
        var body = """{"uptime":1}"""
        var code = 200
        var server = SponsorBlockServer.Primary
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertTrue(request.url.isHttps)
            assertEquals(server.host, request.url.host)
            if (request.url.encodedPath == "/api/skipSegments") {
                assertEquals("BVtest", request.url.queryParameter("videoID"))
                assertEquals("7", request.url.queryParameter("cid"))
            } else assertEquals("/api/status", request.url.encodedPath)
            if (code == 0) throw IOException()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("test").code(code)
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val repository = SponsorBlockRepository(client) { 0L }
        val mirror = requireNotNull(SponsorBlockServer.fromHost("mirror.example.org"))
        for (option in listOf(SponsorBlockServer.Primary, SponsorBlockServer.Cloudflare, mirror)) {
            server = option
            body = """{"uptime":1}"""
            assertTrue(repository.checkConnection(server) != null)
            body = """[{"cid":7,"category":"intro","actionType":"skip","segment":[1,3]}]"""
            assertEquals(listOf(SponsorSegment(SegmentCategory.Intro, 1000, 3000)), repository.segments(server, "BVtest", 7))
        }
        server = requireNotNull(SponsorBlockServer.fromHost("failure.example.org"))
        body = """{"uptime":1}""" + " ".repeat(64 * 1024)
        assertNull(repository.checkConnection(server))
        body = """[{"cid":7,"category":"intro","actionType":"skip","segment":[1,3]}]""" + " ".repeat(1024 * 1024)
        assertTrue(repository.segments(server, "BVtest", 7).isEmpty())
        body = "<html>error</html>"
        for (status in listOf(200, 404, 503, 0)) {
            code = status
            assertNull(repository.checkConnection(server))
            assertTrue(repository.segments(server, "BVtest", 7).isEmpty())
        }
    }
}
