package com.dhs0319.bills.infra.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@UnstableApi
@RunWith(AndroidJUnit4::class)
class PlaybackDataSourcesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val noTransfers = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) = Unit
    }

    @Test
    fun aFailedOpenFallsBackWithoutChangingTheByteRangeOrHeaders() {
        val primary = "https://primary.test/media"
        val backup = "https://backup.test/media"
        val group = PlaybackUrls(primary, listOf(backup)) { 0 }
        val opened = mutableListOf<DataSpec>()
        val upstream = object : MemorySource(byteArrayOf(1, 2, 3, 4)) {
            override fun open(dataSpec: DataSpec): Long {
                opened.add(dataSpec)
                if (dataSpec.uri.toString() == primary) throw PlaybackHttpException(503)
                return super.open(dataSpec)
            }
        }
        val source = FallbackDataSource(upstream, mapOf(primary to group))
        val spec = DataSpec.Builder().setUri(primary).setPosition(2).setLength(2)
            .setHttpRequestHeaders(mapOf("Referer" to "fixture")).build()
        assertArrayEquals(byteArrayOf(3, 4), read(source, spec))
        read(source, spec)
        assertEquals(listOf(primary, backup, backup), opened.map { it.uri.toString() })
        assertTrue(opened.all { it.position == 2L && it.length == 2L && it.httpRequestHeaders == spec.httpRequestHeaders })
    }

    @Test
    fun aReadFailureMovesTheRetryToABackupAtTheCurrentOffset() {
        val primary = "https://primary.test/media"
        val backup = "https://backup.test/media"
        val group = PlaybackUrls(primary, listOf(backup)) { 0 }
        val opened = mutableListOf<DataSpec>()
        val upstream = object : MemorySource(byteArrayOf(1, 2, 3, 4)) {
            override fun open(dataSpec: DataSpec): Long { opened.add(dataSpec); return super.open(dataSpec) }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (uri.toString() == primary) throw IOException("connection lost")
                return super.read(buffer, offset, length)
            }
        }
        val source = FallbackDataSource(upstream, mapOf(primary to group), PlaybackMetricsRecorder({ 0 }))
        val spec = DataSpec.Builder().setUri(primary).setPosition(2).setLength(2).build()
        source.open(spec)
        try { source.read(ByteArray(2), 0, 2); throw AssertionError("Read should fail") } catch (_: IOException) { }
        source.close()
        assertArrayEquals(byteArrayOf(3, 4), read(source, spec))
        assertEquals(backup, opened.last().uri.toString())
        assertEquals(2L, opened.last().position)
    }

    @Test
    fun prefixesNeverTruncateUnboundedOrOverlappingRequests() {
        val url = "https://primary.test/media"
        val all = byteArrayOf(1, 2, 3, 4, 5, 6)
        val source = PrefixDataSource(MemorySource(all), mapOf(url to all.copyOf(3)))
        assertArrayEquals(all, read(source, DataSpec.Builder().setUri(url).build()))
        assertArrayEquals(byteArrayOf(2, 3, 4, 5), read(source, DataSpec.Builder().setUri(url).setPosition(1).setLength(4).build()))
        assertArrayEquals(byteArrayOf(2, 3), read(source, DataSpec.Builder().setUri(url).setPosition(1).setLength(2).build()))
    }

    @Test
    fun reopeningAVodRangeReadsTheDiskCacheWithoutAnotherNetworkRequest() = runBlocking {
        val url = "https://cache.test/${UUID.randomUUID()}.mp4"
        val bytes = ByteArray(4096) { (it % 256).toByte() }
        val calls = AtomicInteger()
        val client = client(bytes, calls)
        val first = PlaybackMetricsRecorder({ 0 })
        val engineSource = EngineSource.Progressive(listOf(EngineSource.ProgressiveSegment(url, 1_000)))
        val spec = DataSpec.Builder().setUri(url).setLength(bytes.size.toLong()).build()
        val one = PlaybackDataSources(context, client, engineSource, noTransfers, first).factory().createDataSource()
        assertArrayEquals(bytes, read(one, spec))
        assertEquals(4096L, first.snapshot().networkBytes)
        val second = PlaybackMetricsRecorder({ 0 })
        val two = PlaybackDataSources(context, client, engineSource, noTransfers, second).factory().createDataSource()
        assertArrayEquals(bytes, read(two, spec))
        assertEquals(1, calls.get())
        assertEquals(4096L, second.snapshot().diskCacheBytes)
        assertEquals(0L, second.snapshot().networkRequests)
        assertEquals(0L, second.snapshot().networkBytes)
        val unmeasured = PlaybackDataSources(context, client, engineSource, noTransfers).factory().createDataSource()
        assertArrayEquals(bytes, read(unmeasured, spec))
        assertEquals(1, calls.get())
    }

    @Test
    fun liveStreamsDoNotWriteOrReplayTheVodCache() = runBlocking {
        val url = "https://cache.test/${UUID.randomUUID()}.flv"
        val calls = AtomicInteger()
        val metrics = PlaybackMetricsRecorder({ 0 })
        val factory = PlaybackDataSources(context, client(ByteArray(32), calls), EngineSource.LiveFlv(url), noTransfers, metrics).factory()
        val spec = DataSpec.Builder().setUri(url).setLength(32).build()
        read(factory.createDataSource(), spec)
        read(factory.createDataSource(), spec)
        assertEquals(2, calls.get())
        assertEquals(64L, metrics.snapshot().networkBytes)
        assertEquals(0L, metrics.snapshot().diskCacheBytes)
    }

    private fun client(bytes: ByteArray, calls: AtomicInteger): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        calls.incrementAndGet()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("fixture")
            .body(bytes.toResponseBody()).build()
    }.build()

    private fun read(source: DataSource, spec: DataSpec): ByteArray {
        try {
            source.open(spec)
            val result = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(1024)
            while (true) {
                val count = source.read(buffer, 0, buffer.size)
                if (count == C.RESULT_END_OF_INPUT) break
                result.write(buffer, 0, count)
            }
            return result.toByteArray()
        } finally { source.close() }
    }

    private open class MemorySource(private val bytes: ByteArray) : DataSource {
        private var currentUri: Uri? = null
        private var position = 0
        private var end = 0
        override fun addTransferListener(transferListener: TransferListener) = Unit
        override fun open(dataSpec: DataSpec): Long {
            currentUri = dataSpec.uri
            position = dataSpec.position.toInt()
            end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) bytes.size else position + dataSpec.length.toInt()
            return (end - position).toLong()
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (position == end) return C.RESULT_END_OF_INPUT
            val count = minOf(length, end - position)
            bytes.copyInto(buffer, offset, position, position + count)
            position += count
            return count
        }
        override fun getUri(): Uri? = currentUri
        override fun close() { currentUri = null }
    }
}
