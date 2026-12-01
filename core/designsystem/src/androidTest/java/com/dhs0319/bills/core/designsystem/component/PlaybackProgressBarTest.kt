package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlaybackProgressBarTest {
    @get:Rule val compose = createComposeRule()
    private var value by mutableFloatStateOf(0.2f)
    private var commits = 0

    private fun showBar(direction: LayoutDirection = LayoutDirection.Ltr) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PlaybackProgressBar(value, 0.8f, { value = it }, { commits++ }, true,
                    Modifier.width(300.dp).testTag("progress"))
            }
        }
    }

    @Test
    fun draggingTheTrackCommitsOnlyOnce() {
        showBar()
        compose.onNodeWithTag("progress").performTouchInput {
            swipe(centerLeft, centerRight)
        }
        compose.runOnIdle {
            assertTrue(value > 0.9f)
            assertEquals(1, commits)
        }
    }

    @Test
    fun tappingTheLeftOfAnRtlTrackSeeksForward() {
        showBar(LayoutDirection.Rtl)
        compose.onNodeWithTag("progress").performTouchInput { click(Offset(width * 0.1f, centerY)) }
        compose.runOnIdle {
            assertTrue("Expected RTL forward seek, got $value", value > 0.8f)
            assertEquals(1, commits)
        }
    }
}
