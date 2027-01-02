package com.dhs0319.bills.feature.live

import android.content.pm.ActivityInfo
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.descendants
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.dhs0319.bills.core.designsystem.component.PlayerFullscreenSystemBarsEffect
import com.dhs0319.bills.core.model.LivePlaybackSource
import com.dhs0319.bills.core.model.LivePlaybackViewState
import com.dhs0319.bills.core.model.LiveRoomMessage
import com.dhs0319.bills.core.model.LiveRoomSessionState
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.LiveStatus
import com.dhs0319.bills.core.model.PlayerSettingsState
import com.dhs0319.bills.feature.live.component.LivePlaybackBody
import com.dhs0319.bills.infra.player.danmaku.CanvasDanmakuView
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test

@UnstableApi
class LiveFullscreenTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private lateinit var player: ExoPlayer
    private var full by mutableStateOf(false)
    private var wide by mutableStateOf(false)
    private var route by mutableStateOf(LiveRoute(roomId = 1))
    private val session = MutableStateFlow(LiveRoomSessionState(roomId = 1))
    private val source = LivePlaybackSource(
        roomId = 1, liveStatus = LiveStatus.Living, currentQn = 80, currentDescription = "高清",
        qualityOptions = emptyList(), protocol = "http", format = "flv", codec = "avc",
        primaryUrl = "", backupUrls = emptyList(), session = null
    )
    private var state by mutableStateOf(LivePlaybackViewState(playbackSource = source))

    private fun mount() {
        player = ui.runOnUiThread { ExoPlayer.Builder(ui.activity).build() }
        val settings = PlayerSettingsState()
        ui.setContent {
            if (full) PlayerFullscreenSystemBarsEffect()
            LivePlaybackBody(
                route = route, playbackState = state, roomSessionState = session,
                player = player, isExpanded = wide, isFull = full,
                onToggleFull = { full = !full }, onTogglePlay = {}, onToggleDanmaku = {},
                onRetry = {}, onSwitchQuality = {}, onSendDanmaku = {},
                settingsState = settings, modifier = Modifier.fillMaxSize()
            )
        }
    }

    @After fun release() {
        if (::player.isInitialized) ui.runOnUiThread { player.release() }
    }

    private fun playerView() = (ui.activity.window.decorView as ViewGroup)
        .descendants.filterIsInstance<PlayerView>().single()

    @Test fun layoutChangesKeepPlayerSurfaceAndDanmakuAttached() {
        mount()
        val view = ui.runOnIdle { playerView() }
        val surface = ui.runOnIdle { checkNotNull(view.videoSurfaceView) }
        val overlay = ui.runOnIdle { checkNotNull(view.overlayFrameLayout?.getChildAt(0)) }
        fun checkLayout() = ui.runOnIdle {
            assertSame(view, playerView())
            assertSame(player, view.player)
            assertSame(surface, view.videoSurfaceView)
            assertSame(overlay, view.overlayFrameLayout?.getChildAt(0))
            assertTrue(overlay.isAttachedToWindow)
            assertTrue(view.width > 0 && view.height > 0)
        }
        repeat(2) {
            ui.runOnIdle { full = true }
            checkLayout()
            ui.runOnIdle {
                full = false
                wide = true
            }
            checkLayout()
            ui.runOnIdle { wide = false }
            checkLayout()
        }
    }

    @Test fun qualityChangeKeepsLandscapeUntilValidSizeOrRoomChange() {
        val activity = ui.activity
        assumeFalse(activity.isInMultiWindowMode)
        val original = ui.runOnUiThread { activity.requestedOrientation }
        val target = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val landscape = state.copy(videoWidth = 1280, videoHeight = 720)
        val loading = LivePlaybackViewState(isPreparing = true)
        mount()
        fun expectOrientation(expected: Int) = ui.runOnIdle {
            assertEquals(expected, activity.requestedOrientation)
        }
        ui.runOnIdle { full = true }
        expectOrientation(original)
        ui.runOnIdle { state = landscape }
        expectOrientation(target)
        ui.runOnIdle { state = loading }
        expectOrientation(target)
        ui.runOnIdle { state = LivePlaybackViewState(playbackSource = source.copy(currentQn = 64)) }
        expectOrientation(target)
        ui.runOnIdle { state = state.copy(videoWidth = 720, videoHeight = 1280) }
        expectOrientation(original)
        ui.runOnIdle { state = landscape }
        expectOrientation(target)
        ui.runOnIdle {
            state = loading
            route = LiveRoute(roomId = 2)
        }
        expectOrientation(original)
    }

    @Test fun messagesDuringQualityChangeAreNotReplayed() {
        full = true
        val playing = state.copy(isPlaying = true, playWhenReady = true)
        state = playing
        mount()
        val overlay = ui.runOnIdle { playerView().overlayFrameLayout!!.getChildAt(0) as CanvasDanmakuView }
        fun visible() = overlay.currentVisibleDanmakus?.collection.orEmpty().map { it.text.toString() }
        fun send(id: Long) {
            val message = LiveRoomMessage(localId = id, cmd = "DANMU_MSG", content = "测试$id")
            session.value = session.value.copy(messages = session.value.messages + message)
        }
        ui.waitUntil(5_000) { overlay.isPrepared && !overlay.isPaused }
        ui.runOnUiThread { state = LivePlaybackViewState(isPreparing = true) }
        ui.waitUntil(5_000) { overlay.isPaused }
        ui.runOnIdle { send(1) }
        ui.runOnIdle { state = playing.copy(playbackSource = source.copy(currentQn = 64)) }
        ui.waitUntil(5_000) { !overlay.isPaused }
        ui.runOnUiThread { send(2) }
        ui.waitUntil(5_000) { "测试2" in visible() }
        assertEquals(listOf("测试2"), visible())
    }
}
