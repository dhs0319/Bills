package com.dhs0319.bills.core.designsystem.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.width
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SortDropdownMenuTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun shortOptionsFitTheLongestLabelAndSelectOnce() {
        val selections = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                SortDropdownMenu(
                    options = listOf("全部", "关注", "陌生人"),
                    selectedOption = "全部",
                    optionLabel = { it },
                    actionLabel = "筛选",
                    onSelect = { selections.add(it) }
                )
            }
        }
        val trigger = compose.onNodeWithContentDescription("筛选")
        trigger.performClick()
        val current = compose.onNode(hasText("全部") and isSelected())
        val other = compose.onNodeWithText("陌生人")
        val width = other.assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot().width
        val label = compose.onNodeWithText("陌生人", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(24f, (width - label.width).value, 1f)
        assertEquals(width, current.getUnclippedBoundsInRoot().width)
        current.performClick()
        other.assertDoesNotExist()
        trigger.performClick()
        other.performClick()
        other.assertDoesNotExist()
        assertEquals(listOf("陌生人"), selections)
    }

    @Test
    fun largeTextExpandsMenuAndDisablingDismissesIt() {
        var enabled by mutableStateOf(true)
        compose.setContent {
            val largeLabel = MaterialTheme.typography.labelLarge.copy(fontSize = 28.sp, lineHeight = 40.sp)
            MaterialTheme(typography = Typography(labelLarge = largeLabel)) {
                SortDropdownMenu(
                    options = listOf(false, true),
                    selectedOption = false,
                    optionLabel = { if (it) "最早添加" else "最新添加" },
                    title = "最近添加",
                    enabled = enabled,
                    onSelect = {}
                )
            }
        }
        val trigger = compose.onNodeWithText("最近添加")
        trigger.performClick()
        val current = compose.onNodeWithText("最新添加").assertIsSelected()
        val width = current.getUnclippedBoundsInRoot().width
        assertTrue("大字号菜单宽度为 $width", width > 112.dp)
        compose.runOnIdle { enabled = false }
        current.assertDoesNotExist()
        trigger.assertIsNotEnabled()
    }
}
