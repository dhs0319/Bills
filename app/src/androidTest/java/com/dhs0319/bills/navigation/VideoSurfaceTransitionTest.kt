package com.dhs0319.bills.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.theme.AnimationSpeed
import com.dhs0319.bills.core.designsystem.theme.TransitionStyle
import com.dhs0319.bills.core.designsystem.theme.buildNavTransitions
import com.dhs0319.bills.core.designsystem.theme.createAnimations
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class VideoSurfaceTransitionTest {
    @get:Rule val compose = createComposeRule()
    private var detail by mutableStateOf(true)

    private fun showDetail(style: TransitionStyle, speed: AnimationSpeed = AnimationSpeed.NORMAL) {
        val transitions = buildNavTransitions(style, createAnimations(speed))
        compose.setContent {
            AnimatedContent(
                targetState = detail,
                transitionSpec = { EnterTransition.None togetherWith transitions.popExit }
            ) { isDetail ->
                if (isDetail) {
                    val surfaceVisible = isPlaybackSurfaceVisible(transitions.exitFade)
                    Box(Modifier.size(100.dp).testTag("detail")) {
                        if (surfaceVisible) {
                            Box(Modifier.size(50.dp).testTag("surface"))
                        }
                    }
                } else {
                    Box(Modifier.size(100.dp).testTag("list"))
                }
            }
        }
        compose.onNodeWithTag("surface").assertExists()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { detail = false }
    }

    @Test
    fun standardZoomIsOpaqueBeforeItFinishesScaling() {
        startEntry(TransitionStyle.SHARED_AXIS_Z)
        val page = compose.onNodeWithTag("page")
        val clock = compose.mainClock
        clock.advanceTimeBy(32)
        val start = page.fetchSemanticsNode().boundsInRoot.width
        clock.advanceTimeBy(80)
        val early = page.fetchSemanticsNode().boundsInRoot.width
        assertTrue(centerBrightness() > 0.98f)
        clock.advanceTimeBy(64)
        val late = page.fetchSemanticsNode().boundsInRoot.width
        clock.advanceTimeBy(176)
        val full = page.fetchSemanticsNode().boundsInRoot.width
        assertTrue("Start scale ${start / full}", start / full in 0.849f..0.89f)
        assertTrue("Early scale ${early / full}", early / full in 0.95f..0.98f)
        assertTrue("Late scale ${late / full}", late / full in 0.985f..0.999f)
    }

    @Test
    fun pureFadeUsesTheFullDuration() {
        startEntry(TransitionStyle.FADE_THROUGH)
        compose.mainClock.advanceTimeBy(112)
        assertTrue(centerBrightness() in 0.1f..0.9f)
        compose.mainClock.advanceTimeBy(240)
        assertTrue(centerBrightness() > 0.98f)
    }

    private fun startEntry(style: TransitionStyle) {
        val transitions = buildNavTransitions(style, createAnimations(AnimationSpeed.NORMAL))
        var visible by mutableStateOf(false)
        compose.setContent {
            Box(Modifier.size(200.dp).background(Color.Black).testTag("stack")) {
                AnimatedVisibility(visible, enter = transitions.enter) {
                    Box(Modifier.fillMaxSize().background(Color.White).testTag("page"))
                }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { visible = true }
    }

    private fun centerBrightness(): Float {
        val image = compose.onNodeWithTag("stack").captureToImage()
        return image.toPixelMap()[image.width / 2, image.height / 2].red
    }

    @Test
    fun surfaceLeavesDuringFadeAndReturnsWhenReopened() {
        showDetail(TransitionStyle.SHARED_AXIS_Z)
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("surface").assertExists()
        compose.mainClock.advanceTimeBy(96)
        compose.onNodeWithTag("detail").assertExists()
        compose.onNodeWithTag("surface").assertDoesNotExist()
        compose.runOnIdle { detail = true }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("surface").assertExists()
    }

    @Test
    fun zoomReleasesThePageOnceTheFadeFinishes() = checkExitDuration(TransitionStyle.SHARED_AXIS_Z)

    @Test
    fun horizontalSlideReleasesThePageOnceTheFadeFinishes() = checkExitDuration(TransitionStyle.SHARED_AXIS_X)

    @Test
    fun verticalSlideReleasesThePageOnceTheFadeFinishes() = checkExitDuration(TransitionStyle.SHARED_AXIS_Y)

    @Test
    fun pureFadeKeepsThePageForTheLongerExit() = checkExitDuration(TransitionStyle.FADE_THROUGH)

    private fun checkExitDuration(style: TransitionStyle) {
        showDetail(style)
        val page = compose.onNodeWithTag("detail")
        compose.mainClock.advanceTimeBy(96)
        page.assertExists()
        compose.mainClock.advanceTimeBy(112)
        if (style == TransitionStyle.FADE_THROUGH) {
            page.assertExists()
            compose.mainClock.advanceTimeBy(128)
        }
        page.assertDoesNotExist()
    }

    @Test
    fun disabledSpeedSkipsEvenTheSelectedZoom() {
        showDetail(TransitionStyle.SHARED_AXIS_Z, AnimationSpeed.OFF)
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("list").assertExists()
        compose.onNodeWithTag("detail").assertDoesNotExist()
    }

    @Test
    fun disabledTransitionsDoNotWaitForVideo() {
        showDetail(TransitionStyle.NONE)
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("list").assertExists()
        compose.onNodeWithTag("detail").assertDoesNotExist()
    }
}
