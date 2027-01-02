package com.dhs0319.bills.feature.video.player

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.test.platform.app.InstrumentationRegistry
import com.dhs0319.bills.core.model.PlayBiz
import com.dhs0319.bills.core.model.PlaybackStream
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.feature.video.detail.VideoDetailLayout
import com.dhs0319.bills.feature.video.videoFullscreen
import com.dhs0319.bills.feature.video.videoFullscreenReady
import java.io.File
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

@UnstableApi
class VideoPlaybackSurfaceTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val empty = VideoPlaybackState(PlayBiz.UGC)
    private var state by mutableStateOf(empty)
    private var full by mutableStateOf(false)
    private var landscape by mutableStateOf(false)
    private var compact by mutableStateOf(false)
    private var visible by mutableStateOf(true)
    private var mode by mutableStateOf(PlayerVideoResizeMode.Fit)
    private lateinit var player: ExoPlayer
    private lateinit var view: PlayerView
    private lateinit var media: File

    @After fun release() {
        if (::player.isInitialized) ui.runOnUiThread { player.release() }
        if (::media.isInitialized) media.delete()
    }

    @Test fun portraitVideoReopensAtSavedPositionAndSurvivesFullscreen() {
        mount(portrait = true)
        checkPicture(portrait = true)
        repeat(2) {
            val old = view
            ui.runOnIdle { visible = false }
            ui.runOnIdle {
                assertNull(old.player)
                player.stop()
                player.clearMediaItems()
                state = empty
                visible = true
            }
            ui.runOnIdle { assertSame(old, view) }
            start(144, 256, positionMs = 1_000)
            checkPicture(portrait = true)
            assertNotSame(old, view)
            val current = view
            ui.runOnIdle {
                assertTrue(player.currentPosition >= 1_000L)
                full = true
            }
            checkPicture(portrait = true)
            ui.runOnIdle { full = false }
            checkPicture(portrait = true)
            assertSame(current, view)
        }
    }

    @Test fun landscapeVideoKeepsSurfaceThroughRotationAndExit() {
        mount(portrait = false)
        checkPicture(portrait = false)
        val original = view
        repeat(2) {
            ui.runOnIdle {
                landscape = true
                full = true
            }
            checkPicture(portrait = false)
            ui.runOnIdle { full = false }
            checkPicture(portrait = false)
            ui.runOnIdle { landscape = false }
            checkPicture(portrait = false)
            assertSame(original, view)
        }
    }

    @Test fun fullscreenKeepsOrientationForUnknownSizeAndPortraitVideo() {
        val activity = ui.activity
        val original = ui.runOnUiThread { activity.requestedOrientation }
        var ready = false
        ui.setContent {
            val result = videoFullscreen(requested = true, pageActive = true, state = state)
            SideEffect { ready = result }
        }
        ui.runOnIdle {
            assertTrue(ready)
            assertEquals(original, activity.requestedOrientation)
            state = state.copy(videoWidth = 720, videoHeight = 1280)
        }
        ui.runOnIdle {
            assertTrue(ready)
            assertEquals(original, activity.requestedOrientation)
        }
    }

    @Test fun lateLandscapeSizeKeepsFullscreenAndLeavingPageRestoresOrientation() {
        val activity = ui.activity
        assumeTrue(!activity.isInMultiWindowMode)
        val original = ui.runOnUiThread { activity.requestedOrientation }
        var stayedFullscreen = true
        ui.setContent {
            val result = videoFullscreen(requested = true, pageActive = visible, state = state)
            SideEffect { stayedFullscreen = stayedFullscreen && result }
        }
        ui.runOnIdle { state = state.copy(videoWidth = 1280, videoHeight = 720) }
        ui.waitUntil(3_000) {
            ui.runOnUiThread { activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
        }
        ui.runOnIdle {
            assertTrue(stayedFullscreen)
            visible = false
        }
        ui.runOnIdle { assertEquals(original, activity.requestedOrientation) }
    }

    @Test fun phoneAutoRotationWaitsForLandscapeWhileKeepingThePlayerBound() {
        val config = ui.activity.resources.configuration
        assumeTrue(config.smallestScreenWidthDp < 600 && config.orientation == Configuration.ORIENTATION_PORTRAIT)
        mount(portrait = false, rotateDevice = true)
        checkPicture(portrait = false)
        val original = view
        repeat(2) {
            ui.runOnIdle { full = true }
            ui.waitUntil(5_000) { ui.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
            checkPicture(portrait = false)
            ui.runOnIdle { full = false }
            ui.waitUntil(5_000) { ui.activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT }
            checkPicture(portrait = false)
            assertSame(original, view)
        }
    }

    @Test fun rapidRotationRequestsRestoreOriginalOrientationAndOutput() {
        val activity = ui.activity
        val config = activity.resources.configuration
        assumeTrue(config.smallestScreenWidthDp < 600 && config.orientation == Configuration.ORIENTATION_PORTRAIT)
        val originalOrientation = ui.runOnUiThread { activity.requestedOrientation }
        mount(portrait = false, rotateDevice = true)
        checkPicture(portrait = false)
        val original = view.videoSurfaceView
        fun request(enter: Boolean) {
            val target = if (enter) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else originalOrientation
            ui.runOnUiThread { full = enter }
            // 在系统收到方向请求后立刻反向操作，不等待窗口完成旋转。
            ui.waitUntil(3_000) { ui.runOnUiThread { activity.requestedOrientation == target } }
        }
        repeat(3) {
            request(true)
            request(false)
        }
        request(true)
        ui.waitUntil(5_000) { activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
        checkPicture(portrait = false)
        request(false)
        ui.waitUntil(5_000) { activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT }
        checkPicture(portrait = false)
        assertSame(original, view.videoSurfaceView)
    }

    @Test fun decodedPortraitSizeWinsWhenStreamHasNoDimensionsOrMetadataArrivesLate() {
        mount(portrait = true, knownSize = false)
        checkPicture(portrait = true)
        ui.runOnIdle { state = state.copy(currentStream = stream(256, 144)) }
        checkPicture(portrait = true)
        ui.runOnIdle { visible = false }
        ui.runOnIdle { visible = true }
        checkPicture(portrait = true)
    }

    @Test fun zoomAndFillAreLimitedToFullscreen() {
        mount(portrait = true)
        checkPicture(portrait = true)
        ui.runOnIdle {
            full = true
            mode = PlayerVideoResizeMode.Zoom
        }
        ui.runOnIdle {
            val surface = view.videoSurfaceView!!
            assertTrue(surface.width >= view.width && surface.height >= view.height)
            assertEquals(9f / 16, surface.width.toFloat() / surface.height, 0.01f)
            mode = PlayerVideoResizeMode.Fill
        }
        ui.runOnIdle {
            assertEquals(view.width, view.videoSurfaceView!!.width)
            assertEquals(view.height, view.videoSurfaceView!!.height)
            full = false
        }
        checkPicture(portrait = true)
    }

    @Test fun pausedSurfaceRecoversLateBufferResizeWithoutAnotherFrame() {
        mount(portrait = true)
        checkPicture(portrait = true)
        val surface = ui.runOnIdle { view.videoSurfaceView as SurfaceView }
        var sawMismatch = false
        val observer = object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) = Unit
            override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                if (width > surface.width) sawMismatch = true
            }
        }
        ui.runOnIdle {
            surface.holder.addCallback(observer)
            surface.holder.setFixedSize(view.width, view.height)
        }
        ui.waitUntil(3_000) {
            ui.runOnUiThread { sawMismatch && surface.holder.surfaceFrame.width() == surface.width }
        }
        ui.runOnIdle { surface.holder.removeCallback(observer) }
        checkPicture(portrait = true)
        assertSame(surface, view.videoSurfaceView)
    }

    @Test fun pausedViewportResizesWithoutFullscreenOrVideoSizeEvents() {
        mount(portrait = true)
        checkPicture(portrait = true)
        val original = view
        val initialWidth = ui.runOnIdle { view.width }
        ui.runOnIdle { compact = true }
        checkPicture(portrait = true)
        ui.runOnIdle {
            assertTrue(view.width < initialWidth)
            compact = false
        }
        checkPicture(portrait = true)
        assertSame(original, view)
        assertEquals(initialWidth, view.width)
    }

    @Test fun rapidFullscreenChangesAndPausedSeekKeepSameOutput() {
        mount(portrait = true)
        checkPicture(portrait = true)
        val surface = view.videoSurfaceView
        repeat(8) { ui.runOnIdle { full = !full } }
        val previous = ui.runOnIdle {
            state.renderedFrameCount.also { player.seekTo(1_600) }
        }
        ui.waitUntil(5_000) { state.renderedFrameCount > previous }
        checkPicture(portrait = true)
        assertSame(surface, view.videoSurfaceView)
    }

    @Test fun pendingRotationCanBeCancelledAndDoesNotLeakIntoNextEntry() {
        var ready = false
        ui.mainClock.autoAdvance = false
        ui.setContent {
            val result = videoFullscreenReady(full, landscape, wideWindow = landscape)
            SideEffect { ready = result }
        }
        fun advance(ms: Long) {
            ui.mainClock.advanceTimeBy(ms)
            ui.waitForIdle()
        }
        full = true
        advance(300)
        assertFalse(ready)
        full = false
        advance(64)
        full = true
        advance(300)
        assertFalse(ready)
        landscape = true
        advance(64)
        assertTrue(ready)
        full = false
        landscape = false
        advance(64)
        assertFalse(ready)
        full = true
        advance(640)
        assertTrue(ready)
    }

    @Test fun exitWaitsForWindowAndCanBeReversedOrTimeOut() {
        var ready = false
        var wide by mutableStateOf(false)
        ui.mainClock.autoAdvance = false
        ui.setContent {
            val result = videoFullscreenReady(full, landscape, wide)
            SideEffect { ready = result }
        }
        fun step(expected: Boolean, ms: Long = 64) {
            ui.mainClock.advanceTimeBy(ms)
            ui.waitForIdle()
            assertEquals(expected, ready)
        }
        full = true
        step(false)
        landscape = true
        step(false)
        wide = true
        step(true)
        full = false
        step(true, 300)
        full = true
        step(true)
        landscape = false
        wide = false
        step(false, 300)
        landscape = true
        wide = true
        step(true)
        full = false
        step(true, 300)
        step(false, 340)
    }

    private fun mount(portrait: Boolean, knownSize: Boolean = true, rotateDevice: Boolean = false) {
        val name = if (portrait) "portrait.mp4" else "landscape.mp4"
        media = File(ui.activity.cacheDir, name)
        instrumentation.context.assets.open(name).use { input ->
            media.outputStream().use { input.copyTo(it) }
        }
        ui.runOnUiThread {
            player = ExoPlayer.Builder(ui.activity).build()
            player.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    state = state.copy(
                        videoWidth = player.videoSize.width, videoHeight = player.videoSize.height,
                        renderedFrameCount = state.renderedFrameCount + 1
                    )
                }
            })
        }
        ui.setContent {
            val wide = if (rotateDevice) {
                LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
            } else landscape
            val fullscreen = videoFullscreen(full, rotateDevice, state)
            val size = when {
                rotateDevice -> Modifier.fillMaxSize()
                wide -> Modifier.size(320.dp, 180.dp)
                compact -> Modifier.size(176.dp, 360.dp)
                else -> Modifier.size(224.dp, 360.dp)
            }
            Box(size.background(androidx.compose.ui.graphics.Color.Black)) {
                if (visible) VideoDetailLayout(
                    isLandscape = wide, isExpandedWidth = false, playerOnly = fullscreen,
                    audioOnly = false, exiting = false, animated = true,
                    player = { modifier ->
                        Box(modifier) {
                            VideoPlaybackSurface(player, state, fullscreen, mode) { SideEffect { view = it } }
                        }
                    }
                ) { summary, tabs ->
                    if (wide) Box(summary.fillMaxSize())
                    Box(tabs.fillMaxSize())
                }
            }
        }
        ui.runOnIdle { assertFalse(::view.isInitialized) }
        when {
            !knownSize -> start(null, null)
            portrait -> start(144, 256)
            else -> start(256, 144)
        }
    }

    private fun stream(width: Int?, height: Int?) = PlaybackStream.Progressive(
        80, "mp4", "", width, height, "video/mp4", false, false, false, emptyList()
    )

    private fun start(width: Int?, height: Int?, positionMs: Long = 0) {
        ui.runOnIdle {
            state = empty.copy(currentStream = stream(width, height))
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(media)), positionMs)
            player.prepare()
            player.play()
        }
    }

    // 四象限分别为黄、青、红、蓝。检查系统最终合成的颜色，捕获布局正确但视频被拉伸的情况。
    private fun checkPicture(portrait: Boolean) {
        ui.waitForIdle()
        ui.waitUntil(timeoutMillis = 8_000) {
            ui.runOnUiThread { ::view.isInitialized && view.player === player &&
                player.playbackState == Player.STATE_READY && state.hasRenderedFirstFrame }
        }
        val (bounds, sideBar, topBar) = ui.runOnIdle {
            player.pause()
            val surface = view.videoSurfaceView as SurfaceView
            assertEquals(view.width, view.overlayFrameLayout!!.width)
            assertEquals(view.height, view.overlayFrameLayout!!.height)
            assertEquals(surface.width, surface.holder.surfaceFrame.width())
            assertEquals(surface.height, surface.holder.surfaceFrame.height())
            val ratio = if (portrait) 9f / 16 else 16f / 9
            assertEquals(ratio, surface.width.toFloat() / surface.height, 0.02f)
            assertTrue(surface.width == view.width || surface.height == view.height)
            val frame = surface.parent as View
            assertTrue(abs(2 * frame.left + surface.width - view.width) <= 1)
            assertTrue(abs(2 * frame.top + surface.height - view.height) <= 1)
            val origin = IntArray(2)
            surface.getLocationOnScreen(origin)
            Triple(
                Rect(origin[0], origin[1], origin[0] + surface.width, origin[1] + surface.height),
                frame.left, frame.top
            )
        }
        ui.waitUntil(timeoutMillis = 3_000) {
            val image = instrumentation.uiAutomation.takeScreenshot() ?: return@waitUntil false
            try {
                fun matches(right: Boolean, bottom: Boolean): Boolean {
                    val x = bounds.left + bounds.width() * (if (right) 6 else 4) / 10
                    val y = bounds.top + bounds.height() * (if (bottom) 6 else 4) / 10
                    if (x !in 0 until image.width || y !in 0 until image.height) return false
                    val color = image.getPixel(x, y)
                    return (Color.red(color) > 128) == !right && (Color.green(color) > 128) == !bottom &&
                        (Color.blue(color) > 128) == right
                }
                fun black(x: Int, y: Int): Boolean {
                    if (x !in 0 until image.width || y !in 0 until image.height) return false
                    val color = image.getPixel(x, y)
                    return Color.red(color) < 32 && Color.green(color) < 32 && Color.blue(color) < 32
                }
                // 色块中线正确时仍可能向两侧对称拉伸，额外检查留黑区域。
                val sides = sideBar < 8 || (black(bounds.left - sideBar / 2, bounds.centerY()) &&
                    black(bounds.right + sideBar / 2, bounds.centerY()))
                val ends = topBar < 8 || (black(bounds.centerX(), bounds.top - topBar / 2) &&
                    black(bounds.centerX(), bounds.bottom + topBar / 2))
                sides && ends && matches(false, false) && matches(true, false) &&
                    matches(false, true) && matches(true, true)
            } finally {
                image.recycle()
            }
        }
    }
}
