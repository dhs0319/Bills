package com.dhs0319.bills.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.theme.AnimationSpeed
import com.dhs0319.bills.core.designsystem.theme.TransitionStyle
import com.dhs0319.bills.core.designsystem.theme.buildNavTransitions
import com.dhs0319.bills.core.designsystem.theme.createAnimations
import com.dhs0319.bills.playback.LivePlaybackVisibility
import com.dhs0319.bills.playback.PlaybackHostMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LivePlaybackVisibilityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun firstOpenWaitsForLiveSessionAndRestoringMiniSkipsSlide() {
        val enter = buildNavTransitions(TransitionStyle.SHARED_AXIS_X, createAnimations(AnimationSpeed.NORMAL)).enter
        var mode by mutableStateOf(PlaybackHostMode.Expanded)
        var live by mutableStateOf(false)
        compose.setContent {
            LivePlaybackVisibility(mode, live, enter) {
                Box(Modifier.size(200.dp).testTag("live"))
            }
        }
        val page = compose.onNodeWithTag("live")
        page.assertDoesNotExist()
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { live = true }
        compose.mainClock.advanceTimeBy(64)
        val entering = page.fetchSemanticsNode().boundsInRoot.left
        compose.mainClock.advanceTimeBy(320)
        val resting = page.fetchSemanticsNode().boundsInRoot.left
        assertTrue(entering > resting)

        compose.runOnIdle { mode = PlaybackHostMode.Mini }
        compose.mainClock.advanceTimeBy(64)
        page.assertDoesNotExist()
        compose.runOnIdle { mode = PlaybackHostMode.Expanded }
        compose.mainClock.advanceTimeBy(64)
        assertEquals(resting, page.fetchSemanticsNode().boundsInRoot.left, 0.5f)
    }
}
