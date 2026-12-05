package com.dhs0319.bills.infra.player

import androidx.media3.common.AudioAttributes
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.infra.network.NetworkFailureEvents
import java.io.File
import java.net.ConnectException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@UnstableApi
@RunWith(AndroidJUnit4::class)
class Media3PlayerEngineTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var engine: Media3PlayerEngine
    private lateinit var media: File

    @Before
    fun setUp() {
        media = File(context.cacheDir, "playback-test.wav")
        val dataSize = 8_000 * 2 * 10
        val bytes = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(dataSize)
        media.writeBytes(bytes.array())
        onMain { engine = Media3PlayerEngine(context, OkHttpClient()) }
    }

    @After
    fun tearDown() {
        scope.cancel()
        onMain { engine.release() }
        media.delete()
    }

    private fun localSource() = EngineSource.Progressive(
        listOf(EngineSource.ProgressiveSegment(media.toURI().toString(), 10_000L))
    )

    private fun open(playWhenReady: Boolean = false, source: EngineSource = localSource()) {
        onMain {
            runBlocking { engine.setSource(source, playWhenReady = playWhenReady) }
            // The library test has no foreground activity to own audio focus.
            (engine.player.value as ExoPlayer).setAudioAttributes(AudioAttributes.DEFAULT, false)
            if (playWhenReady) engine.play()
        }
    }

    @Test
    fun pauseDuringPreparationAndExternalSpeedChangesReachTheState() {
        onMain {
            runBlocking { engine.setSource(localSource(), playWhenReady = true) }
            engine.pause()
            assertFalse(engine.playbackState.value.playWhenReady)
        }
        await { engine.playbackState.value.playbackState == PlaybackState.Ready }
        onMain { engine.player.value!!.setPlaybackSpeed(1.5f) }
        await { engine.playbackState.value.speed == 1.5f }
        onMain { assertFalse(engine.playbackState.value.isPlaying) }
    }

    @Test
    fun durationAndFinalPositionArePublishedAndEndedPlaybackCanRestart() {
        open()
        await { engine.playbackState.value.playbackState == PlaybackState.Ready }
        onMain {
            assertEquals(10_000L, engine.playbackProgress.value.durationMs)
            engine.seekTo(Long.MAX_VALUE)
            engine.play()
        }
        await { engine.playbackState.value.playbackState == PlaybackState.Ended }
        onMain {
            assertEquals(10_000L, engine.playbackProgress.value.positionMs)
            engine.play()
        }
        await { engine.playbackState.value.isPlaying }
        onMain { assertTrue(engine.playbackProgress.value.positionMs < 10_000L) }
    }

    @Test
    fun configReuseAndRecreationPreserveSpeedAndReleaseState() {
        onMain {
            engine.updateConfig(PlayerConfig())
            val first = engine.player.value
            engine.setSpeed(1.5f)
            engine.updateConfig(PlayerConfig())
            assertSame(first, engine.player.value)
            engine.updateConfig(PlayerConfig(decoderMode = DecoderMode.Soft))
            assertNotSame(first, engine.player.value)
            assertEquals(1.5f, engine.playbackState.value.speed)
            engine.release()
            assertEquals(null, engine.player.value)
            assertEquals(null, engine.currentSource.value)
            assertEquals(PlaybackState.Idle, engine.playbackState.value.playbackState)
            assertEquals(0L, engine.downloadSpeedBytesPerSecond.value)
            engine.setSpeed(2f)
            assertEquals(null, engine.player.value)
        }
    }

    @Test
    fun nonFiniteSpeedIsIgnoredAndSeeksAreClamped() {
        open()
        await { engine.playbackState.value.playbackState == PlaybackState.Ready }
        onMain {
            engine.setSpeed(Float.NaN)
            assertEquals(1f, engine.playbackState.value.speed)
            engine.setSpeed(100f)
            assertEquals(3f, engine.playbackState.value.speed)
            engine.seekTo(-1L)
            assertEquals(0L, engine.playbackProgress.value.positionMs)
            engine.seekTo(Long.MAX_VALUE)
            // Media3 may mask a seek to the end as duration - 1 ms.
            assertTrue(engine.playbackProgress.value.positionMs in 9_999L..10_000L)
        }
    }

    @Test
    fun aSlowPreviousSourceCannotReplaceNewPlayback() {
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val client = delayedIndexClient(entered, finish)
        onMain { engine.release(); engine = Media3PlayerEngine(context, client) }
        val pending = scope.async {
            engine.setSource(EngineSource.SingleFileDash(
                videoUrl = "https://example.invalid/video.m4s", durationMs = 10_000L
            ))
        }
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            open()
            finish.countDown()
            runBlocking {
                try {
                    withTimeout(5_000L) { pending.await() }
                    throw AssertionError("Old source was accepted")
                } catch (_: CancellationException) {
                    assertTrue(pending.isCancelled)
                }
            }
            onMain {
                assertEquals(localSource(), engine.currentSource.value)
                assertEquals(null, engine.playbackState.value.errorMessage)
            }
        } finally {
            finish.countDown()
        }
    }

    @Test
    fun pauseWhileTheSourceIndexLoadsOverridesAutoplay() {
        verifyPauseDuringIndexLoading(external = false)
    }

    @Test
    fun externalPauseWhileTheSourceIndexLoadsOverridesAutoplay() {
        verifyPauseDuringIndexLoading(external = true)
    }

    @Test
    fun aRecoveredMediaRequestDoesNotReportAGlobalNetworkFailure() {
        verifyMediaNetworkFailure(hasBackup = true)
    }

    @Test
    fun exhaustedMediaRetriesStillPublishAPlayerError() {
        verifyMediaNetworkFailure(hasBackup = false)
    }

    @Test
    fun bufferedPlaybackCanRecoverBeyondTwoConsecutiveRetries() {
        val calls = AtomicInteger()
        val bytes = media.readBytes()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val attempt = calls.incrementAndGet()
            if (attempt in 2..4) throw ConnectException("temporary outage")
            val start = chain.request().header("Range")?.substringAfter("bytes=")?.substringBefore('-')?.toInt() ?: 0
            val body = if (attempt == 1) object : ResponseBody() {
                private val input = object : ForwardingSource(Buffer().write(bytes)) {
                    private var remaining = 128_000L
                    override fun read(sink: Buffer, byteCount: Long): Long {
                        if (remaining == 0L) throw ConnectException("connection interrupted")
                        return super.read(sink, minOf(byteCount, remaining)).also { if (it > 0) remaining -= it }
                    }
                }.buffer()
                override fun contentType() = null
                override fun contentLength() = bytes.size.toLong()
                override fun source(): BufferedSource = input
            } else bytes.copyOfRange(start, bytes.size).toResponseBody()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (start > 0) 206 else 200).message("OK")
                .apply { if (start > 0) header("Content-Range", "bytes $start-${bytes.lastIndex}/${bytes.size}") }
                .body(body).build()
        }.build()
        onMain { engine.release(); engine = Media3PlayerEngine(context, client) }
        open(playWhenReady = true, source = EngineSource.Progressive(listOf(
            EngineSource.ProgressiveSegment("https://recovery.invalid/${UUID.randomUUID()}.wav", 10_000L)
        )))
        await { engine.playbackState.value.isPlaying }
        try {
            await(15) { calls.get() >= 5 && engine.playbackState.value.isPlaying }
        } catch (error: AssertionError) {
            throw AssertionError("requests=${calls.get()} state=${engine.playbackState.value} progress=${engine.playbackProgress.value}", error)
        }
        onMain { assertEquals(null, engine.playbackState.value.errorMessage) }
    }

    private fun verifyMediaNetworkFailure(hasBackup: Boolean) {
        val events = NetworkFailureEvents()
        val popup = scope.async(start = CoroutineStart.UNDISPATCHED) { events.failures.first() }
        val visited = Collections.synchronizedList(mutableListOf<String>())
        val primary = "https://primary.invalid/${UUID.randomUUID()}.wav"
        val backup = primary.replace("primary.invalid", "backup.invalid")
        val bytes = media.readBytes()
        val client = OkHttpClient.Builder().eventListener(events).addInterceptor { chain ->
            visited.add(chain.request().url.host)
            if (chain.request().url.host == "primary.invalid") throw ConnectException("primary unavailable")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(bytes.toResponseBody()).build()
        }.build()
        onMain { engine.release(); engine = Media3PlayerEngine(context, client) }
        open(
            playWhenReady = hasBackup,
            source = EngineSource.Progressive(listOf(EngineSource.ProgressiveSegment(
                primary, 10_000L, if (hasBackup) listOf(backup) else emptyList()
            )))
        )
        await {
            if (hasBackup) engine.playbackState.value.isPlaying
            else engine.playbackState.value.errorMessage != null
        }
        onMain {
            assertTrue(visited.contains("primary.invalid"))
            if (hasBackup) {
                assertTrue(visited.contains("backup.invalid"))
                assertEquals(null, engine.playbackState.value.errorMessage)
            } else {
                assertFalse(engine.playbackState.value.isPlaying)
            }
            assertFalse("Media request failures must not trigger the global network popup", popup.isCompleted)
        }
    }

    private fun verifyPauseDuringIndexLoading(external: Boolean) {
        val entered = CountDownLatch(1)
        val finish = CountDownLatch(1)
        onMain { engine.release(); engine = Media3PlayerEngine(context, delayedIndexClient(entered, finish)) }
        if (external) {
            open(playWhenReady = true)
            await { engine.playbackState.value.isPlaying }
        }
        val pending = scope.async {
            engine.setSource(EngineSource.SingleFileDash(
                videoUrl = "https://example.invalid/video.m4s", durationMs = 10_000L
            ), playWhenReady = true)
        }
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            onMain { if (external) engine.player.value!!.pause() else engine.pause() }
            finish.countDown()
            runBlocking { withTimeout(5_000L) { pending.await() } }
            onMain { assertFalse(engine.player.value!!.playWhenReady) }
        } finally {
            finish.countDown()
        }
    }

    private fun delayedIndexClient(entered: CountDownLatch, finish: CountDownLatch): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            entered.countDown()
            check(finish.await(5, TimeUnit.SECONDS))
            val boxes = byteArrayOf(0, 0, 0, 8) + "moov".toByteArray() +
                byteArrayOf(0, 0, 0, 8) + "sidx".toByteArray()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(boxes.toResponseBody()).build()
        }.build()

    private fun await(timeoutSeconds: Long = 5, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds)
        while (!onMain(condition)) {
            if (System.nanoTime() >= deadline) throw AssertionError("Timed out waiting for playback state")
            Thread.sleep(20)
        }
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }
}
