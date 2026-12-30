package com.dhs0319.bills.feature.video.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import com.dhs0319.bills.core.model.SegmentCategory
import com.dhs0319.bills.core.playback.SegmentPrompt
import com.dhs0319.bills.core.playback.SponsorSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SegmentSkipButtonTest {
    @get:Rule val compose = createComposeRule()

    private val segment = SponsorSegment(SegmentCategory.Sponsor, 1000, 3000)
    private val color = Color.Magenta.toArgb()

    private fun checkMargins(text: String, end: Float, bottom: Float) {
        val player = compose.onNodeWithTag("player").fetchSemanticsNode().boundsInRoot
        val button = compose.onNodeWithText(text).fetchSemanticsNode().touchBoundsInRoot
        with(compose.density) {
            assertEquals(end, (player.right - button.right).toDp().value, 1f)
            assertEquals(bottom, (player.bottom - button.bottom).toDp().value, 1f)
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    fun manualSkipAndWhiteCancelLabelStayCloseWithSeparateTargets() {
        val prompt = SegmentPrompt(segment, color)
        var clicked: SegmentPrompt? = null
        var dismissed: SegmentPrompt? = null
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color.Blue)) {
                Box(Modifier.size(320.dp, 180.dp).background(Color.Gray).testTag("player")) {
                    VideoSegmentPrompt(
                        prompt, onActivate = { clicked = it }, onDismiss = { dismissed = it },
                        aspect = 4f / 3f, isFull = false, controlsHeightPx = 0
                    )
                }
            }
        }
        val button = compose.onNodeWithText("跳过广告/恰饭").assertIsDisplayed()
        val cancel = compose.onNodeWithText("取消").assertIsDisplayed()
        checkMargins("取消", end = 72f, bottom = 56f)
        val skip = button.fetchSemanticsNode()
        val target = cancel.fetchSemanticsNode().touchBoundsInRoot
        val label = compose.onNodeWithText("取消", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(skip.touchBoundsInRoot.right < target.left)
        with(compose.density) {
            assertEquals(8f, (label.left - skip.boundsInRoot.right).toDp().value, 1f)
            assertTrue(target.width >= 48.dp.roundToPx() && target.height >= 48.dp.roundToPx())
        }
        val pixels = button.captureToImage().toPixelMap()
        assertTrue(pixels[pixels.width / 2, pixels.height / 6].red < 0.4f)
        assertTrue((0 until pixels.width).any { pixels[it, pixels.height / 2].toArgb() == color })
        val action = cancel.captureToImage().toPixelMap()
        assertEquals(Color.Gray, action[1, action.height / 2])
        assertTrue((0 until action.width).any { x ->
            (0 until action.height).any { y -> action[x, y].toArgb() == Color.White.toArgb() }
        })
        cancel.performClick()
        compose.runOnIdle {
            assertSame(prompt, dismissed)
            assertNull(clicked)
            dismissed = null
        }
        button.performClick()
        compose.runOnIdle {
            assertSame(prompt, clicked)
            assertNull(dismissed)
        }
    }

    @Test fun portraitVideoCanUseTheSideBarsForTheFullPrompt() {
        val undo = SegmentPrompt(segment, color, resumePositionMs = 1200)
        val aspect = mutableStateOf<Float?>(null)
        compose.setContent {
            Box(Modifier.size(320.dp, 180.dp).testTag("player")) {
                VideoSegmentPrompt(undo, {}, {}, aspect.value, isFull = false, controlsHeightPx = 0)
            }
        }
        val player = compose.onNodeWithTag("player").fetchSemanticsNode().boundsInRoot
        val label = compose.onNodeWithText("已跳过广告/恰饭")
        val fullWidth = label.fetchSemanticsNode().boundsInRoot.width
        aspect.value = 9f / 16f
        val narrowLabel = label.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val action = compose.onNodeWithText("撤销").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(fullWidth, narrowLabel.width, 1f)
        assertTrue(narrowLabel.right < action.left)
        assertTrue(narrowLabel.left > player.left && action.right < player.right)
    }

    @Test fun onlyUndoButtonRewindsAndMovesAboveControls() {
        val undo = SegmentPrompt(segment, color, resumePositionMs = 1200)
        val controls = mutableStateOf(0)
        var clicked: SegmentPrompt? = null
        compose.setContent {
            Box(Modifier.size(320.dp, 180.dp).testTag("player")) {
                VideoSegmentPrompt(
                    undo, onActivate = { clicked = it }, onDismiss = { error("自动跳过仅允许撤销") },
                    aspect = null, isFull = false, controlsHeightPx = controls.value
                )
            }
        }
        compose.onNodeWithText("已跳过广告/恰饭").assertIsDisplayed().assertHasNoClickAction()
        val button = compose.onNodeWithText("撤销").assertIsDisplayed()
        checkMargins("撤销", end = 32f, bottom = 56f)
        controls.value = with(compose.density) { 88.dp.roundToPx() }
        checkMargins("撤销", end = 32f, bottom = 100f)
        button.performClick()
        compose.runOnIdle { assertSame(undo, clicked) }
    }
}
