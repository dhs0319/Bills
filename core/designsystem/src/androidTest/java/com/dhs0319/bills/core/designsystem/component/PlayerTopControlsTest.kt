package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PlayerTopControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun embeddedControlsKeepSymmetricMarginsAndToggleDanmaku() {
        compose.setContent {
            var enabled by remember { mutableStateOf(false) }
            Box(Modifier.size(300.dp, 168.dp).testTag("player")) {
                PlayerTopControls(isFullscreen = false) {
                    Box(Modifier.size(PlayerControlDefaults.ButtonSize).testTag("back"))
                    Row(
                        modifier = Modifier.align(Alignment.TopEnd),
                        horizontalArrangement = PlayerControlDefaults.actionArrangement(false)
                    ) {
                        PlayerDanmakuButton(enabled, isFullscreen = false) { enabled = !enabled }
                        Box(Modifier.size(PlayerControlDefaults.ButtonSize).testTag("more"))
                    }
                }
            }
        }
        val player = compose.onNodeWithTag("player").getUnclippedBoundsInRoot()
        val back = compose.onNodeWithTag("back").getUnclippedBoundsInRoot()
        val more = compose.onNodeWithTag("more").getUnclippedBoundsInRoot()
        val toggle = compose.onNodeWithContentDescription("开启弹幕")
        val danmaku = toggle.getUnclippedBoundsInRoot()
        assertEquals(8f, (back.left - player.left).value, 0.5f)
        assertEquals(8f, (player.right - more.right).value, 0.5f)
        assertEquals(36f, (danmaku.right - danmaku.left).value, 0.5f)
        assertEquals(2f, (more.left - danmaku.right).value, 0.5f)
        toggle.performClick()
        compose.onNodeWithContentDescription("关闭弹幕").assertExists()
    }
}
