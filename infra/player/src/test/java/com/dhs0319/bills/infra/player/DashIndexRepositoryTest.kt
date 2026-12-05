package com.dhs0319.bills.infra.player

import java.io.IOException
import java.util.Collections
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DashIndexRepositoryTest {
    private val spec = PlaybackRequestSpec("test-agent", mapOf("Referer" to "https://example.test"))
    private val url = "https://primary.test/video.m4s?token=one"

    @Test
    fun smallIndexesRead16KiBAndRepeatedOpensUseTheCache() = runBlocking {
        val ranges = Collections.synchronizedList(mutableListOf<String>())
        val bytes = mp4Box("moov", 1024) + mp4Box("sidx", 32) + mp4Box("mdat", 200_000)
        val repository = repository(bytes, ranges)
        val metrics = PlaybackMetricsRecorder({ 0 })
        val urls = PlaybackUrls(url, emptyList()) { 0 }
        val first = repository.read(urls, spec, metrics)
        assertSame(first, repository.read(urls, spec, metrics))
        assertSame(first, repository.read(urls, spec))
        assertEquals(listOf("bytes=0-16383"), ranges)
        assertEquals(16_384L, metrics.snapshot().networkBytes)
        assertEquals(1L, metrics.snapshot().indexCacheHits)
    }

    @Test
    fun extendsTheRangeForLargeIndexesWithoutDownloadingThePrefixAgain() = runBlocking {
        val ranges = Collections.synchronizedList(mutableListOf<String>())
        val bytes = mp4Box("moov", 100_000) + mp4Box("sidx", 32) + mp4Box("mdat", 200_000)
        val metrics = PlaybackMetricsRecorder({ 0 })
        val index = repository(bytes, ranges).read(PlaybackUrls(url, emptyList()) { 0 }, spec, metrics)
        assertEquals(100_008L, index.index.initLength)
        assertEquals(listOf("bytes=0-16383", "bytes=16384-114687"), ranges)
        assertEquals(114_688L, metrics.snapshot().networkBytes)
    }

    @Test
    fun handlesServersWhichIgnoreRangeAndKeepsTokensIsolated() = runBlocking {
        val ranges = Collections.synchronizedList(mutableListOf<String>())
        val bytes = mp4Box("moov", 30_000) + mp4Box("sidx", 32) + mp4Box("mdat", 80_000)
        val repository = repository(bytes, ranges, ignoreRange = true)
        val metrics = PlaybackMetricsRecorder({ 0 })
        repository.read(PlaybackUrls(url, emptyList()) { 0 }, spec, metrics)
        repository.read(PlaybackUrls(url.replace("one", "two"), emptyList()) { 0 }, spec, metrics)
        assertEquals(4, ranges.size)
        assertEquals(0L, metrics.snapshot().indexCacheHits)
    }

    @Test
    fun aForbiddenPrimaryFallsBackAndTheSuccessfulUrlIsPreferredForMedia() = runBlocking {
        val bytes = mp4Box("moov") + mp4Box("sidx")
        val metrics = PlaybackMetricsRecorder({ 0 })
        val backup = "https://backup.test/video.m4s"
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val failed = chain.request().url.host == "primary.test"
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (failed) 403 else 200).message("fixture").body(bytes.toResponseBody()).build()
        }.build()
        val urls = PlaybackUrls(url, listOf(backup)) { 0 }
        DashIndexRepository(client, DashIndexCache({ 0 })).read(urls, spec, metrics)
        assertEquals(backup, urls.candidates().first())
        assertEquals(2L, metrics.snapshot().networkRequests)
        assertEquals(1L, metrics.snapshot().cdnFallbackCount)
    }

    @Test
    fun mismatchedContentRangesAreRejected() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(206).message("fixture")
                .header("Content-Range", "bytes 8-23/24").body((mp4Box("moov") + mp4Box("sidx")).toResponseBody()).build()
        }.build()
        try {
            DashIndexRepository(client, DashIndexCache({ 0 })).read(PlaybackUrls(url, emptyList()) { 0 }, spec)
            throw AssertionError("Mismatched range accepted")
        } catch (error: IOException) { assertTrue(error.message!!.contains("Range")) }
    }

    @Test
    fun invalidRangeEndsAndTruncatedBodiesFallBackWithoutCachingTheInvalidResponse() = runBlocking {
        val bytes = mp4Box("moov") + mp4Box("sidx")
        val backup = "https://backup.test/video.m4s"
        for (knownLength in listOf(true, false)) {
            for ((range, body) in listOf(
                "bytes 0-7/16" to bytes,
                "bytes 0-15/8" to bytes,
                "bytes 0-16384/20000" to bytes,
                "bytes 0-31/64" to bytes,
                "bytes 0-15/16" to bytes.copyOf(8)
            )) {
                val visited = Collections.synchronizedList(mutableListOf<String>())
                val client = OkHttpClient.Builder().addInterceptor { chain ->
                    val primary = chain.request().url.host == "primary.test"
                    visited.add(chain.request().url.host)
                    val payload = (if (primary) body else bytes).toResponseBody()
                    val responseBody = if (primary && !knownLength) object : ResponseBody() {
                        override fun contentType() = payload.contentType()
                        override fun contentLength() = -1L
                        override fun source() = payload.source()
                    } else payload
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                        .code(if (primary) 206 else 200).message("fixture")
                        .apply { if (primary) header("Content-Range", range) }
                        .body(responseBody).build()
                }.build()
                val repository = DashIndexRepository(client, DashIndexCache({ 0 }))
                repeat(2) {
                    assertEquals(8L, repository.read(PlaybackUrls(url, listOf(backup)) { 0 }, spec).index.initLength)
                }
                assertEquals("Invalid Range response was cached: $range", listOf("primary.test", "backup.test", "primary.test"), visited)
            }
        }
    }

    private fun repository(bytes: ByteArray, ranges: MutableList<String>, ignoreRange: Boolean = false): DashIndexRepository {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals(spec.userAgent, request.header("User-Agent"))
            assertEquals(spec.headers["Referer"], request.header("Referer"))
            val range = request.header("Range")!!
            ranges.add(range)
            val (start, end) = range.removePrefix("bytes=").split('-').map(String::toInt)
            val actualEnd = minOf(end + 1, bytes.size)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("fixture")
                .code(if (ignoreRange) 200 else 206)
                .apply { if (!ignoreRange) header("Content-Range", "bytes $start-${actualEnd - 1}/${bytes.size}") }
                .body((if (ignoreRange) bytes else bytes.copyOfRange(start, actualEnd)).toResponseBody()).build()
        }.build()
        return DashIndexRepository(client, DashIndexCache({ 0 }))
    }
}
