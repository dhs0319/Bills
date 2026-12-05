package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.model.PlayerInteractionPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlayerGesturesTest {
    @get:Rule val compose = createComposeRule()
    private val state = PlayerGestureState()
    private val seeks = mutableListOf<Long>()
    private val speeds = mutableListOf<Float>()
    private var positionMs = 30_000L
    private var durationMs = 120_000L
    private var visible by mutableStateOf(true)
    private var controlsToggled = 0

    private fun showPlayer() {
        compose.setContent {
            if (visible) {
                Box(Modifier.size(300.dp, 200.dp).testTag("player").playerGestures(
                    state = state,
                    interaction = PlayerInteractionPrefs(),
                    onToggleControls = { controlsToggled++ },
                    onTogglePlay = {},
                    onSeekTo = { seeks += it; positionMs = it },
                    onStartSpeedUp = { speeds += 2f; "2x" },
                    onStopSpeedUp = { speeds += 1f },
                    onBrightnessDelta = { it },
                    onVolumeDelta = { it },
                    isPlayRequested = { true },
                    positionMs = { positionMs },
                    durationMs = { durationMs }
                ))
            }
        }
    }

    @Test
    fun dragPreviewsWithoutSeekingAndCommitsOnceOnRelease() {
        showPlayer()
        compose.onNodeWithTag("player").performTouchInput {
            down(center)
            moveTo(center + Offset(width * 0.3f, 0f))
        }
        compose.runOnIdle {
            assertTrue(seeks.isEmpty())
            assertEquals(DragType.Seek, state.dragType)
            assertEquals(60_000L, state.dragSeekPosMs)
        }
        compose.onNodeWithTag("player").performTouchInput { up() }
        compose.runOnIdle {
            assertEquals(listOf(60_000L), seeks)
            assertEquals(DragType.None, state.dragType)
            assertEquals(null, state.dragSeekPosMs)
        }
    }

    @Test
    fun canceledDragClearsThePreviewWithoutSeeking() {
        showPlayer()
        compose.onNodeWithTag("player").performTouchInput {
            down(center)
            moveTo(center + Offset(width * 0.3f, 0f))
            cancel()
        }
        compose.runOnIdle {
            assertTrue(seeks.isEmpty())
            assertEquals(DragType.None, state.dragType)
            assertEquals(null, state.dragSeekPosMs)
        }
    }

    @Test
    fun removingThePlayerDuringALongPressRestoresTheSpeed() {
        showPlayer()
        compose.onNodeWithTag("player").performTouchInput { down(center) }
        compose.waitUntil(3_000) { state.showSpeedBadge }
        compose.runOnIdle { visible = false }
        compose.runOnIdle {
            assertEquals(listOf(2f, 1f), speeds)
            assertFalse(state.showSpeedBadge)
        }
    }

    @Test
    fun repeatedDoubleTapUsesTheCurrentSeekPosition() {
        showPlayer()
        repeat(2) {
            compose.onNodeWithTag("player").performTouchInput {
                doubleClick(Offset(width * 0.9f, height * 0.5f))
            }
        }
        compose.runOnIdle { assertEquals(listOf(40_000L, 50_000L), seeks) }
    }

    @Test
    fun rewindClampsAtTheBeginning() {
        positionMs = 5_000L
        showPlayer()
        compose.onNodeWithTag("player").performTouchInput {
            doubleClick(Offset(width * 0.1f, height * 0.5f))
        }
        compose.runOnIdle { assertEquals(listOf(0L), seeks) }
    }

    @Test
    fun unknownDurationDoesNotStartASeek() {
        durationMs = 0L
        showPlayer()
        compose.onNodeWithTag("player").performTouchInput {
            down(center)
            moveTo(center + Offset(width * 0.3f, 0f))
            up()
        }
        compose.runOnIdle {
            assertTrue(seeks.isEmpty())
            assertEquals(DragType.None, state.dragType)
        }
    }
}
