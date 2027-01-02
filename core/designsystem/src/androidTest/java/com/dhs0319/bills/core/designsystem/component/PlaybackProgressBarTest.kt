package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import com.dhs0319.bills.core.model.PlaybackMarker
import com.dhs0319.bills.core.model.PlaybackProgress
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlaybackProgressBarTest {
    @get:Rule val compose = createComposeRule()
    private val scrubState = PlaybackScrubState()
    private var targetMs = 0L
    private var commits = 0

    private fun showBar(direction: LayoutDirection = LayoutDirection.Ltr) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PlaybackProgressBar(
                    positionMs = 2_000L,
                    durationMs = 10_000L,
                    bufferedPositionMs = 8_000L,
                    scrubState = scrubState,
                    onSeek = {
                        targetMs = it
                        commits++
                    },
                    modifier = Modifier.width(300.dp).testTag("progress")
                )
            }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun coloredSegmentsCoverPlayedBufferedAndRemainingTrackInRtl() {
        val markers = listOf(
            PlaybackMarker(200, 1_600, 0xFFFF0000.toInt()),
            PlaybackMarker(5_000, 5_000, 0xFF00FF00.toInt()),
            PlaybackMarker(8_400, 12_000, 0xFF0000FF.toInt())
        )
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(Modifier.width(300.dp).background(Color.Black).testTag("bar")) {
                    PlaybackProgressBar(2000L, 10000L, 8000L, scrubState, {}, markers = markers)
                }
            }
        }
        val pixels = compose.onNodeWithTag("bar").captureToImage().toPixelMap()
        val y = pixels.height / 2
        assertEquals(Color.Red, pixels[pixels.width * 9 / 10, y])
        val green = (0 until pixels.width).filter { pixels[it, y].green > 0.8f && pixels[it, y].red < 0.2f }
        assertEquals("width=${pixels.width} green=$green", pixels.width / 2.0, green.average(), 1.0)
        assertEquals(Color.Blue, pixels[pixels.width / 10, y])
    }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun thumbIsCenteredOnFourDpTrack() {
        compose.setContent {
            Box(Modifier.width(300.dp).background(Color.Black).testTag("bar")) {
                PlaybackProgressBar(5_000L, 10_000L, 8_000L, scrubState, {})
            }
        }
        val pixels = compose.onNodeWithTag("bar").captureToImage().toPixelMap()
        // 分别取圆心和已播放轨道处的白色像素，允许边缘抗锯齿带来一个像素的误差。
        fun whiteRows(x: Int) = (0 until pixels.height).filter { pixels[x, it].red > 0.5f }
        val thumb = whiteRows(pixels.width / 2)
        val track = whiteRows(pixels.width / 4)
        assertEquals(track.average(), thumb.average(), 0.5)
        val y = pixels.height / 2
        assertEquals(1f, pixels[pixels.width / 4, y].red, 0.02f)
        assertEquals(0.70f, pixels[pixels.width * 2 / 3, y].red, 0.02f)
        assertEquals(0.32f, pixels[pixels.width * 9 / 10, y].red, 0.02f)
        with(compose.density) {
            assertEquals(4.dp.toPx(), track.size.toFloat(), 1f)
            assertEquals(14.dp.roundToPx().toFloat(), thumb.size.toFloat(), 1f)
        }
    }

    @Test
    fun progressUpdatesLeaveActionsAloneAndPreviewWinsUntilRelease() {
        val progress = MutableStateFlow(PlaybackProgress(positionMs = 1_000L))
        val gestures = PlayerGestureState()
        var actionCompositions = 0
        compose.setContent {
            PlayerBottomControls(
                isPlaying = true,
                isFullscreen = true,
                fullscreenContentDescription = "还原",
                onTogglePlay = {},
                onToggleFullscreen = {},
                progress = { PlayerProgressRow(progress, 60_000L, gestures, {}) },
                optionActions = { SideEffect { actionCompositions++ } }
            )
        }
        compose.onNodeWithText("00:01 / 01:00").assertExists()
        val initialCount = compose.runOnIdle { actionCompositions }
        progress.value = PlaybackProgress(positionMs = 2_000L, durationMs = 3_601_000L)
        compose.onNodeWithText("00:02 / 1:00:01").assertExists()
        compose.runOnIdle { gestures.scrubState.preview(13_500L) }
        compose.onNodeWithText("00:13 / 1:00:01").assertExists()
        progress.value = progress.value.copy(positionMs = 3_000L)
        compose.onNodeWithText("00:13 / 1:00:01").assertExists()
        compose.runOnIdle {
            gestures.scrubState.finish(progress.value.durationMs) { targetMs = it }
            assertEquals(13_500L, targetMs)
        }
        compose.onNodeWithText("00:03 / 1:00:01").assertExists()
        compose.runOnIdle { assertEquals(initialCount, actionCompositions) }
    }

    @Test
    fun subsecondDragOnlyUpdatesTheSlider() {
        var labelCompositions = 0
        var displayedSeconds = 0L
        compose.setContent {
            val seconds = scrubState.displaySeconds(0L)
            SideEffect {
                displayedSeconds = seconds
                labelCompositions++
            }
            PlaybackProgressBar(0L, 60_000L, 0L, scrubState, {})
        }
        compose.runOnIdle { scrubState.preview(2_100L) }
        val initialCount = compose.runOnIdle {
            assertEquals(2L, displayedSeconds)
            labelCompositions
        }
        compose.runOnIdle { scrubState.preview(2_900L) }
        compose.runOnIdle {
            assertEquals(2_900L, scrubState.displayPositionMs(0L))
            assertEquals(initialCount, labelCompositions)
        }
        compose.runOnIdle { scrubState.preview(3_000L) }
        compose.runOnIdle { assertEquals(3L, displayedSeconds) }
    }

    @Test
    fun draggingTheTrackCommitsOnlyOnce() {
        showBar()
        compose.onNodeWithTag("progress").performTouchInput {
            swipe(centerLeft, centerRight)
        }
        compose.runOnIdle {
            assertTrue(targetMs > 9_000L)
            assertTrue(!scrubState.isScrubbing)
            assertEquals(1, commits)
        }
    }

    @Test
    fun tappingTheLeftOfAnRtlTrackSeeksForward() {
        showBar(LayoutDirection.Rtl)
        compose.onNodeWithTag("progress").performTouchInput { click(Offset(width * 0.1f, centerY)) }
        compose.runOnIdle {
            assertTrue("Expected RTL forward seek, got $targetMs", targetMs > 8_000L)
            assertEquals(1, commits)
        }
    }
}
