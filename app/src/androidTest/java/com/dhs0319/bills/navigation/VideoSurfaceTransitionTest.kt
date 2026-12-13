package com.dhs0319.bills.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.theme.AnimationSpeed
import com.dhs0319.bills.core.designsystem.theme.TransitionStyle
import com.dhs0319.bills.core.designsystem.theme.buildNavTransitions
import org.junit.Rule
import org.junit.Test

class VideoSurfaceTransitionTest {
    @get:Rule val compose = createComposeRule()
    private var detail by mutableStateOf(true)

    private fun showDetail(style: TransitionStyle) {
        val transitions = buildNavTransitions<Boolean>(style, AnimationSpeed.NORMAL)
        compose.setContent {
            AnimatedContent(
                targetState = detail,
                transitionSpec = { transitions.popEnter(this) togetherWith transitions.popExit(this) }
            ) { isDetail ->
                if (isDetail) {
                    val surfaceVisible by rememberPlaybackSurfaceVisible(transitions.exitFade)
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
    fun surfaceLeavesDuringFadeAndReturnsWhenReopened() {
        showDetail(TransitionStyle.SHARED_AXIS_Z)
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("surface").assertExists()
        compose.mainClock.advanceTimeBy(144)
        compose.onNodeWithTag("detail").assertExists()
        compose.onNodeWithTag("surface").assertDoesNotExist()
        compose.runOnIdle { detail = true }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("surface").assertExists()
    }

    @Test
    fun disabledTransitionsDoNotWaitForVideo() {
        showDetail(TransitionStyle.NONE)
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("list").assertExists()
        compose.onNodeWithTag("detail").assertDoesNotExist()
    }
}
