package com.dhs0319.bills.infra.player.danmaku

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.widget.FrameLayout
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.dhs0319.bills.core.model.DanmakuConfig
import com.dhs0319.bills.core.model.DanmakuItem
import com.dhs0319.bills.core.model.DanmakuSessionState
import com.dhs0319.bills.core.model.DanmakuWindow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import master.flame.danmaku.controller.IDanmakuView
import master.flame.danmaku.danmaku.model.BaseDanmaku
import master.flame.danmaku.danmaku.model.DanmakuTimer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 26)
@androidx.annotation.OptIn(UnstableApi::class)
class DanmakuRenderingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun softwareCanvasDrawsClearsAndRetainsItemsOnToggle() = toggle(false)
    @Test fun hardwareCanvasDrawsClearsAndRetainsItemsOnToggle() = toggle(true)
    @Test fun softwareCanvasResumesAfterSurfaceRecreation() = recreate(false)
    @Test fun hardwareCanvasResumesAfterSurfaceRecreation() = recreate(true)
    @Test fun softwarePausedCanvasRedrawsAfterSurfaceRecreation() = recreate(false, paused = true)
    @Test fun hardwarePausedCanvasRedrawsAfterSurfaceRecreation() = recreate(true, paused = true)
    @Test fun softwarePausedResizeRedrawsBeforeResuming() = pausedResize(false)
    @Test fun hardwarePausedResizeRedrawsBeforeResuming() = pausedResize(true)
    @Test fun softwarePauseAndResumeDoNotMoveCommentsBackwards() = pauseContinuity(false)
    @Test fun hardwarePauseAndResumeDoNotMoveCommentsBackwards() = pauseContinuity(true)
    @Test fun softwareSeekAndSourceChangeDropStaleItems() = seekAndSource(false)
    @Test fun hardwareSeekAndSourceChangeDropStaleItems() = seekAndSource(true)
    @Test fun softwareCachedSeeksRestoreActiveCommentsPromptly() = cachedSeeks(false)
    @Test fun hardwareCachedSeeksRestoreActiveCommentsPromptly() = cachedSeeks(true)
    @Test fun softwareLateSeekWindowDrawsWithoutAnotherPlaybackEvent() = lateSeekWindow(false)
    @Test fun hardwareLateSeekWindowDrawsWithoutAnotherPlaybackEvent() = lateSeekWindow(true)

    @Test fun releasingSoftwareOverlayStopsItsDrawingAndCacheThreads() = releasingOverlay(false)
    @Test fun releasingHardwareOverlayStopsItsDrawingAndCacheThreads() = releasingOverlay(true)

    private fun releasingOverlay(hardware: Boolean) = repeat(3) {
        val before = dfmThreads()
        fixture(hardware) { f ->
            await { f.view.isPrepared && hasInk(f.view) }
            val owned = dfmThreads() - before
            assertTrue("Expected both DFM drawing and cache threads", owned.size >= 2)
            // Keep the drawing thread busy so release must enqueue DFM's cleanup.
            val entered = CountDownLatch(1)
            val unblock = CountDownLatch(1)
            f.view.dispatch {
                entered.countDown()
                check(unblock.await(5, TimeUnit.SECONDS))
            }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            try {
                f.onMain { f.overlay.release() }
                await { !f.view.isPrepared }
                SystemClock.sleep(100)
            } finally {
                unblock.countDown()
            }
            await(timeoutMs = 5_000) { owned.none(Thread::isAlive) }
        }
    }

    @Test fun softwareLateWindowUsesPlayerPositionWhenProgressSnapshotLags() = lateWindowWithStaleProgress(false)
    @Test fun hardwareLateWindowUsesPlayerPositionWhenProgressSnapshotLags() = lateWindowWithStaleProgress(true)

    private fun lateWindowWithStaleProgress(hardware: Boolean) = fixture(hardware, initiallyEnabled = false) { f ->
        withPlayerView(f) { playerView, data ->
            await { f.view.parent === playerView.overlayFrameLayout && f.view.isViewReady }
            assertFalse(f.view.isPrepared)
            f.onMain {
                data.value = data.value.copy(window = DanmakuWindow(3, listOf(item(900, 739_500))))
                Snapshot.sendApplyNotifications()
            }
            await(timeoutMs = 1_000) { visible(f.view).any { it.text.toString() == "comment-900" } }
            assertTrue(hasInk(f.view))
        }
    }

    @Test fun softwareLetterboxSurvivesSurfaceRecreation() = letterbox(false)
    @Test fun hardwareLetterboxSurvivesSurfaceRecreation() = letterbox(true)

    private fun letterbox(hardware: Boolean) = fixture(hardware, initiallyEnabled = false) { f ->
        withPlayerView(f) { playerView, _ ->
            lateinit var frame: AspectRatioFrameLayout
            f.onMain {
                playerView.layoutParams = FrameLayout.LayoutParams(640, 360)
                frame = playerView.findViewById(androidx.media3.ui.R.id.exo_content_frame)
                frame.setAspectRatio(9f / 16f)
            }
            await { f.view.isViewReady && f.view.width == 640 && frame.width in 201..203 }
            fun hasBars(pixels: IntArray = pixels(f.view)): Boolean {
                val row = 320 * 640
                return pixels[row + frame.left - 1] == Color.BLACK && pixels[row + frame.left] == 0 &&
                    pixels[row + frame.right - 1] == 0 && pixels[row + frame.right] == Color.BLACK
            }
            await(2_000) { hasBars() }
            f.sync(true)
            await {
                val pixels = pixels(f.view)
                // Scrolling text must remain visible on the opaque right bar.
                hasBars(pixels) && pixels.indices.any { i ->
                    i % 640 >= frame.right && Color.alpha(pixels[i]) == 255 && Color.red(pixels[i]) > 0
                }
            }
            f.sync(false)
            await { f.view.isPaused && hasBars() && pixels(f.view).all { it == Color.BLACK || it == 0 } }
            f.scenario.onActivity { it.host.removeView(playerView) }
            await { !f.view.isViewReady }
            f.scenario.onActivity { it.host.addView(playerView) }
            await { f.view.isViewReady && hasBars() }
            f.onMain { frame.setAspectRatio(32f / 9f) }
            await {
                val pixels = pixels(f.view)
                pixels[320] == Color.BLACK && pixels[pixels.lastIndex - 320] == Color.BLACK && pixels[180 * 640] == 0
            }
            f.onMain { frame.setAspectRatio(16f / 9f) }
            await { !hasInk(f.view) }
            assertBackend(f.view, hardware)
        }
    }

    private fun withPlayerView(f: Fixture, block: (PlayerView, MutableState<DanmakuSessionState>) -> Unit) {
        val data = mutableStateOf(DanmakuSessionState(sourceKey = "test-source"))
        lateinit var playerView: PlayerView
        lateinit var composition: Composition
        lateinit var scope: CoroutineScope
        f.scenario.onActivity { activity ->
            playerView = PlayerView(activity).apply {
                useController = false
                player = PositionPlayer(740_000)
            }
            activity.host.addView(playerView, FrameLayout.LayoutParams(-1, -1))
            val owner = object : LifecycleOwner {
                override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
            }
            scope = CoroutineScope(SupervisorJob() + AndroidUiDispatcher.CurrentThread)
            val recomposer = Recomposer(scope.coroutineContext)
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            composition = Composition(object : AbstractApplier<Unit>(Unit) {
                override fun insertBottomUp(index: Int, instance: Unit) = Unit
                override fun insertTopDown(index: Int, instance: Unit) = Unit
                override fun move(from: Int, to: Int, count: Int) = Unit
                override fun remove(index: Int, count: Int) = Unit
                override fun onClear() = Unit
            }, recomposer)
            composition.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    DanmakuLayer(playerView, f.overlay, data.value, DanmakuConfig(),
                        positionMs = 0, isPlaying = false, speed = 1f, seekEventId = 1, hasSource = true)
                }
            }
        }
        try {
            block(playerView, data)
        } finally {
            f.onMain { composition.dispose(); scope.cancel() }
        }
    }

    @Test fun disabledOverlayDoesNotPrepareOrDraw() = fixture(false, initiallyEnabled = false) { f ->
        SystemClock.sleep(250)
        assertFalse(f.view.isPrepared)
        assertEquals(0L, f.view.draws.get())
        f.sync(enabled = true)
        await { f.view.isPrepared && f.view.draws.get() > 2 }
    }

    @Test fun emptyVodDefersWorkersAndWakesOnLateData() = fixture(true, initiallyEnabled = false) { f ->
        await { f.view.isViewReady }
        f.data = DanmakuWindow(1, emptyList())
        f.prefetch = DanmakuWindow(2, emptyList())
        f.sync(true)
        SystemClock.sleep(500)
        assertFalse(f.view.isPrepared)
        assertEquals(0L, f.view.draws.get())
        f.position = 2_000
        f.seekId++
        f.sync(true, playing = false)
        f.data = DanmakuWindow(1, listOf(item(975, 1_500)))
        f.sync(true, playing = false)
        await { f.view.isPaused && visible(f.view).any { it.text.toString() == "comment-975" } }
        assertTrue(hasInk(f.view))
    }

    @Test fun emptyReplacementSleepsUntilDataReturns() = fixture(false) { f ->
        await { visible(f.view).isNotEmpty() && hasInk(f.view) }
        f.source = "empty"
        f.data = DanmakuWindow(1, emptyList())
        f.sync(true)
        await(1_000) { f.view.isPaused && !hasInk(f.view) }
        val locks = f.view.softwareCanvases.get()
        repeat(5) {
            f.seekId++
            f.sync(true)
        }
        SystemClock.sleep(300)
        assertEquals(locks, f.view.softwareCanvases.get())
        f.data = DanmakuWindow(1, listOf(item(976, f.position.toInt())))
        f.sync(true)
        await { !f.view.isPaused && visible(f.view).any { it.text.toString() == "comment-976" } }
    }

    @Test fun hiddenSeeksDoNotRepaintClearedSurface() = fixture(true) { f ->
        await { hasInk(f.view) }
        f.sync(false)
        await { f.view.isPaused && !hasInk(f.view) }
        val locks = f.view.hardwareCanvases.get()
        val updates = f.view.renderingUpdates.get()
        repeat(5) {
            f.seekId++
            f.sync(false)
        }
        f.sync(false, speed = 2f)
        f.sync(false, playing = false)
        SystemClock.sleep(300)
        assertEquals(locks, f.view.hardwareCanvases.get())
        assertEquals(updates, f.view.renderingUpdates.get())
        f.sync(true)
        await { !f.view.isPaused && hasInk(f.view) }
    }

    @Test fun hardwareFailureRequestsOneReplacementWithoutSoftwareOnSameSurface() {
        fixture(true, failHardware = true) { f ->
            await { f.fallbacks.get() == 1 }
            SystemClock.sleep(200)
            assertEquals(1, f.fallbacks.get())
            assertEquals(0L, f.view.softwareCanvases.get())
        }
    }

    @Test fun liveToggleRetainsCurrentItemsAndDoesNotReplayHiddenMessages() = fixture(false) { f ->
        f.syncLive(true)
        f.onMain { f.overlay.appendDanmaku(item(30, 0)) }
        await { visible(f.view).any { it.text.toString() == "comment-30" } }
        val before = visible(f.view).first { it.text.toString() == "comment-30" }
        f.syncLive(false)
        await { f.view.isPaused }
        val frames = f.view.draws.get()
        f.onMain { f.overlay.appendDanmaku(item(31, 0)) }
        SystemClock.sleep(200)
        assertEquals(frames, f.view.draws.get())
        f.syncLive(true)
        await { visible(f.view).any { it === before } }
        assertFalse(visible(f.view).any { it.text.toString() == "comment-31" })
    }

    @Test fun rapidToggleRetainsTheSameCommentsAndFinalPlaybackState() = fixture(false) { f ->
        await { hasInk(f.view) && visible(f.view).isNotEmpty() }
        val before = visible(f.view).first()
        val surface = f.view.holder.surface
        repeat(5) {
            f.sync(false)
            f.sync(true)
        }
        await { !f.view.isPaused && hasInk(f.view) && visible(f.view).any { it === before } }
        assertSame(surface, f.view.holder.surface)
        assertEquals(0, f.fallbacks.get())
    }

    @Test fun hiddenSeekClearsStaleItemsAndEmptySourceClearsTheSurface() = fixture(false) { f ->
        await { hasInk(f.view) && visible(f.view).isNotEmpty() }
        val old = visible(f.view).first()
        f.sync(false)
        f.position = 12_000
        f.seekId++
        f.sync(false)
        f.sync(true)
        await { visible(f.view).isNotEmpty() && visible(f.view).none { it === old } }
        f.source = "empty-source"
        f.data = DanmakuWindow(1, emptyList())
        f.sync(true)
        await { visible(f.view).isEmpty() && pixels(f.view).all { Color.alpha(it) == 0 } }
    }

    @Test fun prefetchedBoundaryRetainsAnAlreadyVisibleComment() = crossBoundary(emptyNext = false)
    @Test fun emptyNextWindowRetainsAnAlreadyVisibleComment() = crossBoundary(emptyNext = true)

    private fun crossBoundary(emptyNext: Boolean) = fixture(false) { f ->
        f.position = 359_500
        f.seekId++
        f.data = DanmakuWindow(1, listOf(item(600, 359_000)))
        val next = DanmakuWindow(2, if (emptyNext) emptyList() else listOf(item(601, 360_100)))
        f.prefetch = next
        f.sync(true)
        await { hasInk(f.view) && visible(f.view).any { it.text.toString() == "comment-600" } }
        val before = visible(f.view).first { it.text.toString() == "comment-600" }
        f.position = 360_200
        f.data = next
        f.prefetch = DanmakuWindow(3, emptyList())
        val draws = f.view.draws.get()
        f.sync(true)
        await { f.view.draws.get() > draws + 3 }
        if (!emptyNext) await { visible(f.view).any { it.text.toString() == "comment-601" } }
        assertTrue(visible(f.view).any { it === before })
    }

    private fun toggle(hardware: Boolean) = fixture(hardware) { f ->
        await { visible(f.view).isNotEmpty() && hasInk(f.view) }
        val before = visible(f.view).first()
        val oldLeft = before.left
        val surface = f.view.holder.surface
        f.sync(enabled = false)
        await { f.view.isPaused }
        SystemClock.sleep(100)
        val frames = f.view.draws.get()
        assertTrue(pixels(f.view).all { Color.alpha(it) == 0 })
        SystemClock.sleep(200)
        assertEquals("Hidden overlay kept drawing", frames, f.view.draws.get())
        f.sync(enabled = true)
        await { f.view.draws.get() > frames && visible(f.view).any { it === before } }
        assertSame("Toggling replaced the Surface", surface, f.view.holder.surface)
        assertTrue("Old comment restarted at right edge", before.left < oldLeft)
        assertBackend(f.view, hardware)

        // Pausing then toggling must restore precisely the same comment/position.
        f.sync(enabled = true, playing = false)
        await { f.view.isPaused }
        SystemClock.sleep(100)
        val paused = visible(f.view).first()
        val pausedLeft = paused.left
        f.sync(enabled = false, playing = false)
        SystemClock.sleep(120)
        f.sync(enabled = true, playing = false)
        await { hasInk(f.view) }
        assertTrue(visible(f.view).any { it === paused })
        assertEquals(pausedLeft, paused.left, 2f)
    }

    private fun recreate(hardware: Boolean, paused: Boolean = false) = fixture(hardware) { f ->
        await { hasInk(f.view) }
        if (paused) {
            f.sync(true, playing = false)
            await { f.view.isPaused }
            SystemClock.sleep(150)
        }
        val oldDraws = f.view.draws.get()
        f.scenario.onActivity { it.host.removeView(f.view) }
        await { !f.view.isViewReady }
        f.scenario.onActivity { it.host.addView(f.view, FrameLayout.LayoutParams(-1, -1)) }
        await { f.view.isViewReady && f.view.draws.get() > oldDraws && hasInk(f.view) }
        assertBackend(f.view, hardware)
        if (paused) assertTrue(f.view.isPaused)
    }

    private fun pauseContinuity(hardware: Boolean) = fixture(hardware, initiallyEnabled = false) { f ->
        // Start with one comment rather than seek an already-running engine;
        // this test isolates the pause/resume transition from seek scheduling.
        f.position = 4_000
        f.seekId++
        f.data = DanmakuWindow(1, listOf(item(960, 2_000)))
        f.sync(true)
        await { visible(f.view).any { it.text.toString() == "comment-960" } && hasInk(f.view) }
        val scroll = visible(f.view).first { it.text.toString() == "comment-960" }
        val frames = java.util.Collections.synchronizedList(mutableListOf<Float>())
        f.view.afterFrame = { frames.add(scroll.left) }
        try {
            repeat(3) {
                SystemClock.sleep(150)
                // A player's sampled pause position can trail the extrapolated
                // danmaku clock. Neither pausing nor resuming may reverse a frame.
                f.sync(true, playing = false, positionOffsetMs = -80)
                await { f.view.isPaused }
                SystemClock.sleep(200)
                val pausedLeft = scroll.left
                val draws = f.view.draws.get()
                val pausedTime = f.view.currentTime
                val renderingUpdates = f.view.renderingUpdates.get()
                val resets = f.view.resets.get()
                val canvasLocks = f.view.hardwareCanvases.get() + f.view.softwareCanvases.get()
                repeat(5) { f.sync(true, playing = false, positionOffsetMs = -80) }
                SystemClock.sleep(1_000)
                assertEquals("Paused clock kept moving", pausedLeft, scroll.left, 0.1f)
                assertEquals("Paused timer kept advancing", pausedTime, f.view.currentTime)
                assertEquals("Pause started a drawing loop", draws, f.view.draws.get())
                assertEquals("Repeated paused state enqueued rendering updates", renderingUpdates, f.view.renderingUpdates.get())
                assertEquals("Pause reset the renderer", resets, f.view.resets.get())
                assertEquals("Pause kept acquiring Canvas", canvasLocks,
                    f.view.hardwareCanvases.get() + f.view.softwareCanvases.get())
                f.sync(false, playing = false, positionOffsetMs = -80)
                await { pixels(f.view).all { Color.alpha(it) == 0 } }
                SystemClock.sleep(150)
                val hiddenDraws = f.view.draws.get()
                val hiddenUpdates = f.view.renderingUpdates.get()
                val hiddenLocks = f.view.hardwareCanvases.get() + f.view.softwareCanvases.get()
                repeat(5) { f.sync(false, playing = false, positionOffsetMs = -80) }
                SystemClock.sleep(1_000)
                assertEquals("Hidden pause kept drawing", hiddenDraws, f.view.draws.get())
                assertEquals("Repeated hidden state enqueued rendering updates", hiddenUpdates, f.view.renderingUpdates.get())
                assertEquals("Hidden pause kept acquiring Canvas", hiddenLocks,
                    f.view.hardwareCanvases.get() + f.view.softwareCanvases.get())
                f.sync(true, playing = false, positionOffsetMs = -80)
                await { hasInk(f.view) }
                assertEquals("Paused toggle rewound the comment", pausedLeft, scroll.left, 0.5f)
                f.sync(true, playing = true, positionOffsetMs = -80)
                await { !f.view.isPaused && f.view.draws.get() > draws + 3 }
            }
            val positions = synchronized(frames) { frames.toList() }
            assertTrue("Expected frames on both sides of pause", positions.size > 12)
            val largestBackstep = positions.zipWithNext { before, after -> after - before }.max()
            assertTrue("Pause/resume moved a comment backwards by $largestBackstep px",
                largestBackstep <= 0.5f)
            assertBackend(f.view, hardware)
        } finally {
            f.view.afterFrame = null
        }
    }

    private fun pausedResize(hardware: Boolean) = fixture(hardware) { f ->
        await { f.view.isPrepared && hasInk(f.view) }
        fun resize(width: Int, height: Int) {
            f.scenario.onActivity { f.view.layoutParams = FrameLayout.LayoutParams(width, height) }
            await { f.view.width == width && f.view.height == height }
        }
        resize(640, 360)
        f.position = 4_000
        f.seekId++
        f.data = DanmakuWindow(1, listOf(
            item(950, 2_000),
            item(951, 2_000).copy(mode = BaseDanmaku.TYPE_FIX_TOP)
        ))
        f.sync(true, playing = false)
        await { f.view.isPaused && visible(f.view).size == 2 && hasInk(f.view) }
        val scroll = visible(f.view).first { it.text.toString() == "comment-950" }
        val fixed = visible(f.view).first { it.text.toString() == "comment-951" }

        for ((width, height) in listOf(1_280 to 720, 640 to 360, 1_280 to 720)) {
            val draws = f.view.draws.get()
            resize(width, height)
            await(timeoutMs = 1_000) {
                f.view.draws.get() > draws && fixed.isShown &&
                    kotlin.math.abs(fixed.left - (width - fixed.paintWidth) / 2f) < 2f
            }
            assertTrue("Resize resumed paused playback", f.view.isPaused)
            assertTrue("Resize replaced the active comment", visible(f.view).any { it === scroll })
            val expectedLeft = width - (f.view.currentTime - scroll.actualTime) *
                (width + scroll.paintWidth) / scroll.duration.value
            assertEquals("Scroll position still uses the old viewport", expectedLeft, scroll.left, 2f)
            val frame = pixels(f.view)
            assertTrue("Resized Surface is empty", frame.any { Color.alpha(it) != 0 })
            if (width > 640) {
                assertTrue("The enlarged Surface still contains only the small frame",
                    frame.indices.any { it % width >= 640 && Color.alpha(frame[it]) != 0 })
            }
            // Allow queued resize/cache notifications to settle, then verify that
            // requesting a paused frame did not start a rendering loop or clock.
            SystemClock.sleep(150)
            val settledFrames = f.view.draws.get()
            val settledPosition = f.view.currentTime
            SystemClock.sleep(1_000)
            assertEquals("Paused resize kept drawing at ${width}x$height", settledFrames, f.view.draws.get())
            assertEquals("Paused resize advanced the clock", settledPosition, f.view.currentTime)
        }
        f.sync(false, playing = false)
        await { pixels(f.view).all { Color.alpha(it) == 0 } }
        val hiddenDraws = f.view.draws.get()
        resize(640, 360)
        SystemClock.sleep(1_000)
        assertEquals("Hidden resize restarted drawing", hiddenDraws, f.view.draws.get())
        f.sync(true, playing = false)
        await { hasInk(f.view) && fixed.isShown && kotlin.math.abs(fixed.left - (640 - fixed.paintWidth) / 2f) < 2f }
        SystemClock.sleep(150)
        val pausedLeft = scroll.left
        val frames = f.view.draws.get()
        SystemClock.sleep(150)
        assertEquals("Paused resize kept drawing continuously", frames, f.view.draws.get())
        f.sync(true, playing = true)
        await { !f.view.isPaused && f.view.draws.get() > frames }
        assertTrue("Resuming moved the comment right", scroll.left <= pausedLeft + 2f)
        assertBackend(f.view, hardware)
    }

    private fun seekAndSource(hardware: Boolean) = fixture(hardware) { f ->
        await { visible(f.view).isNotEmpty() }
        val old = visible(f.view).first()
        f.position = 12_000
        f.seekId++
        f.sync(true)
        await { visible(f.view).isNotEmpty() && visible(f.view).none { it === old } }
        f.source = "other-source"
        f.data = DanmakuWindow(1, listOf(item(500, 12_000)))
        f.sync(true)
        await { visible(f.view).any { it.text.toString() == "comment-500" } }
        assertTrue(visible(f.view).all { it.text.toString() == "comment-500" })
        assertBackend(f.view, hardware)
    }

    private fun cachedSeeks(hardware: Boolean) = fixture(hardware) { f ->
        await { hasInk(f.view) }
        val targets = listOf(12_000, 4_000, 18_000, 8_000)
        f.data = DanmakuWindow(1, targets.mapIndexed { index, target -> item(700L + index, target - 500) })
        repeat(5) {
            for ((index, target) in targets.withIndex()) {
                val old = visible(f.view).toSet()
                val resets = f.view.resets.get()
                f.position = target.toLong()
                f.seekId++
                f.sync(true)
                await(timeoutMs = 500) {
                    visible(f.view).any { it !in old && it.text.toString() == "comment-${700 + index}" }
                }
                assertEquals("A ready seek should reset the engine only once", resets + 1, f.view.resets.get())
            }
        }
    }

    private fun lateSeekWindow(hardware: Boolean) = fixture(hardware) { f ->
        await { hasInk(f.view) }
        for (playing in listOf(true, false)) {
            f.position = 740_000
            f.seekId++
            f.data = DanmakuWindow(1, emptyList())
            f.sync(true, playing)
            await { visible(f.view).isEmpty() }
            SystemClock.sleep(200)
            f.data = DanmakuWindow(3, listOf(item(800, 739_500)))
            f.sync(true, playing)
            await(timeoutMs = 500) { visible(f.view).any { it.text.toString() == "comment-800" } }
            assertTrue(hasInk(f.view))
        }
    }

    private fun fixture(
        hardware: Boolean,
        initiallyEnabled: Boolean = true,
        failHardware: Boolean = false,
        block: (Fixture) -> Unit
    ) {
        val component = "${instrumentation.context.packageName}/${DanmakuTestActivity::class.java.name}"
        instrumentation.uiAutomation.executeShellCommand("am start -W -f 0x10008000 -n $component")
            .use { java.io.FileInputStream(it.fileDescriptor).use { stream -> stream.readBytes() } }
        val intent = android.content.Intent(instrumentation.context, DanmakuTestActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val scenario = ActivityScenario.launch<DanmakuTestActivity>(intent)
        lateinit var fixture: Fixture
        var cleanup: Fixture? = null
        try {
            scenario.onActivity { activity ->
                val view = ProbeView(activity, hardware, failHardware).apply {
                    enableDanmakuDrawingCache(true)
                    setDrawingThreadType(IDanmakuView.THREAD_TYPE_LOW_PRIORITY)
                }
                val context = createDanmakuContext(activity.resources.displayMetrics.density)
                val clock = DanmakuPlayerTimeProvider()
                val overlay = DanmakuOverlayState(view, context, clock, DanmakuRenderSession(view, context, clock))
                val fallbacks = AtomicInteger()
                view.setHardwareFailureListener { fallbacks.incrementAndGet() }
                activity.host.addView(view, FrameLayout.LayoutParams(-1, -1))
                fixture = Fixture(scenario, view, overlay, fallbacks)
            }
            cleanup = fixture
            fixture.sync(initiallyEnabled)
            block(fixture)
        } finally {
            cleanup?.let { f -> f.onMain { f.overlay.release() } }
            scenario.close()
        }
    }

    private inner class Fixture(
        val scenario: ActivityScenario<DanmakuTestActivity>,
        val view: ProbeView,
        val overlay: DanmakuOverlayState,
        val fallbacks: AtomicInteger
    ) {
        var position = 0L
        var seekId = 0L
        var source = "test-source"
        var data = DanmakuWindow(1, (1..200).map { item(it.toLong(), it * 100) })
        var prefetch: DanmakuWindow? = null
        private var playing = true
        private var anchor = SystemClock.elapsedRealtime()
        private var lastSeek = 0L

        fun sync(enabled: Boolean, playing: Boolean = true, positionOffsetMs: Long = 0, speed: Float = 1f) = onMain {
            val now = SystemClock.elapsedRealtime()
            if (this.playing && seekId == lastSeek) position += now - anchor
            lastSeek = seekId
            anchor = now
            this.playing = playing
            overlay.sync(DanmakuSessionState(source, data, prefetch), DanmakuConfig(enabled = enabled),
                position + positionOffsetMs, playing, speed, seekId, true)
        }

        fun syncLive(enabled: Boolean) = onMain {
            overlay.syncLive(DanmakuConfig(enabled = enabled), true, 1f, true)
        }

        fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)
    }

    private class ProbeView(context: android.content.Context, hardware: Boolean, private val fail: Boolean) :
        CanvasDanmakuView(context, hardware) {
        val draws = AtomicLong()
        val resets = AtomicInteger()
        val renderingUpdates = AtomicInteger()
        val hardwareCanvases = AtomicLong()
        val softwareCanvases = AtomicLong()
        @Volatile var afterFrame: (() -> Unit)? = null
        override fun lockSurfaceCanvas(): Canvas {
            if (fail) throw IllegalArgumentException("Injected hardware lock failure")
            return super.lockSurfaceCanvas().also {
                if (it.isHardwareAccelerated) hardwareCanvases.incrementAndGet() else softwareCanvases.incrementAndGet()
            }
        }
        override fun drawDanmakus(): Long = super.drawDanmakus().also {
            draws.incrementAndGet()
            afterFrame?.invoke()
        }
        override fun resetItems() {
            resets.incrementAndGet()
            super.resetItems()
        }
        override fun updateRendering(visible: Boolean, playing: Boolean, positionMs: Long, timer: DanmakuTimer) {
            renderingUpdates.incrementAndGet()
            super.updateRendering(visible, playing, positionMs, timer)
        }
    }

    private class PositionPlayer(private val positionMs: Long) : SimpleBasePlayer(Looper.getMainLooper()) {
        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM).build())
            .setPlaylist(listOf(MediaItemData.Builder("test").setDurationUs(1_000_000_000).build()))
            .setContentPositionMs(positionMs)
            .setPlaybackState(Player.STATE_READY)
            .build()
    }

    private fun assertBackend(view: ProbeView, hardware: Boolean) {
        assertTrue(if (hardware) view.hardwareCanvases.get() > 0 else view.softwareCanvases.get() > 0)
        assertEquals(0L, if (hardware) view.softwareCanvases.get() else view.hardwareCanvases.get())
    }

    private fun visible(view: CanvasDanmakuView): List<BaseDanmaku> =
        view.currentVisibleDanmakus?.collection?.toList().orEmpty()

    private fun dfmThreads(): Set<Thread> = Thread.getAllStackTraces().keys.filterTo(mutableSetOf()) {
        it.isAlive && it.name.startsWith("DFM ")
    }

    private fun hasInk(view: CanvasDanmakuView) = pixels(view).any { Color.alpha(it) != 0 }

    private fun pixels(view: CanvasDanmakuView): IntArray {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val latch = CountDownLatch(1)
        val result = AtomicInteger(-1)
        PixelCopy.request(view.holder.surface, bitmap, { result.set(it); latch.countDown() }, Handler(Looper.getMainLooper()))
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        assertEquals(PixelCopy.SUCCESS, result.get())
        return IntArray(bitmap.width * bitmap.height).also {
            bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            bitmap.recycle()
        }
    }

    private fun await(timeoutMs: Long = 10_000, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (!predicate()) {
            if (SystemClock.elapsedRealtime() >= deadline) error("Condition timed out")
            SystemClock.sleep(40)
        }
    }

    private fun item(id: Long, progress: Int) = DanmakuItem(
        id, id.toString(), progress, BaseDanmaku.TYPE_SCROLL_RL, 25, Color.WHITE, "", "comment-$id",
        0, 2, "", 0, 0, 0, "", "", 0, 0, 0, 0
    )
}
