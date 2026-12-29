package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlayerTopControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun embeddedControlsKeepSymmetricMarginsAndToggleDanmaku() {
        compose.setContent {
            var enabled by remember { mutableStateOf(false) }
            Box(Modifier.size(300.dp, 168.dp).testTag("player")) {
                PlayerTopControls(
                    isFullscreen = false,
                    navigation = { Box(Modifier.size(PlayerControlDefaults.ButtonSize).testTag("back")) }
                ) {
                    PlayerDanmakuButton(enabled) { enabled = !enabled }
                    Box(Modifier.size(PlayerControlDefaults.ButtonSize).testTag("more"))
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

    @Test
    fun fullscreenKeepsButtonsAndTrackAlignedAfterRotation() {
        var landscape by mutableStateOf(false)
        compose.setContent {
            val width = if (landscape) 640.dp else 320.dp
            val height = if (landscape) 280.dp else 520.dp
            Box(Modifier.requiredSize(width, height).consumeWindowInsets(WindowInsets.safeDrawing).testTag("player")) {
                PlayerTopControls(
                    isFullscreen = true,
                    statusBar = { Box(Modifier.fillMaxWidth().height(20.dp).testTag("status")) },
                    navigation = {
                        IconButton({}, Modifier.size(PlayerControlDefaults.ButtonSize).testTag("back")) {}
                        Text("长标题".repeat(40), maxLines = 1, modifier = Modifier.testTag("title"))
                    }
                ) {
                    Box(Modifier.size(PlayerControlDefaults.ButtonSize).testTag("resize"))
                    Box(Modifier.size(PlayerControlDefaults.ButtonSize))
                    PlayerDanmakuButton(true) {}
                    IconButton({}, Modifier.size(PlayerControlDefaults.ButtonSize).testTag("more")) {}
                }
                PlayerBottomControls(
                    isPlaying = true,
                    isFullscreen = true,
                    fullscreenContentDescription = "还原",
                    onTogglePlay = {},
                    onToggleFullscreen = {},
                    modifier = Modifier.align(Alignment.BottomCenter),
                    progress = { Box(Modifier.fillMaxWidth().height(16.dp).testTag("progress")) }
                ) {
                    repeat(4) { index ->
                        Box(Modifier.size(76.dp, 36.dp).testTag("option$index"))
                    }
                }
            }
        }

        fun bounds(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        // 按钮的语义边界与布局边界在非整数密度下可能相差一个像素。
        val pixel = 1f / compose.density.density + 0.001f
        for (wide in listOf(false, true)) {
            compose.runOnIdle { landscape = wide }
            val player = bounds("player")
            val play = compose.onNodeWithContentDescription("暂停").getUnclippedBoundsInRoot()
            val exit = compose.onNodeWithContentDescription("还原").getUnclippedBoundsInRoot()
            val danmaku = compose.onNodeWithContentDescription("关闭弹幕").getUnclippedBoundsInRoot()
            assertEquals(8f, (bounds("back").left - player.left).value, 0.5f)
            assertEquals(8f, (player.right - bounds("more").right).value, 0.5f)
            assertEquals(36f, danmaku.width.value, 0.5f)
            assertEquals(2f, (bounds("more").left - danmaku.right).value, 0.5f)
            assertTrue(bounds("title").right <= bounds("resize").left)
            assertTrue(bounds("back").top >= bounds("status").bottom)
            assertEquals(bounds("back").left.value, play.left.value, pixel)
            assertEquals(bounds("more").right.value, exit.right.value, pixel)
            assertEquals(36f, exit.width.value, 0.5f)
            assertEquals(play.left.value, bounds("progress").left.value, pixel)
            assertEquals(exit.right.value, bounds("progress").right.value, pixel)
            repeat(4) { index ->
                val option = bounds("option$index")
                assertTrue(option.left >= play.right && option.right <= exit.left)
                assertTrue(option.top >= bounds("progress").bottom && option.bottom <= player.bottom)
            }
            assertEquals(wide, bounds("option0").top == bounds("option3").top)
        }
    }
}
