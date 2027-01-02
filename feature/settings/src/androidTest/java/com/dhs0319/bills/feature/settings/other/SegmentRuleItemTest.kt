package com.dhs0319.bills.feature.settings.other

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.designsystem.theme.ThemeConfig
import com.dhs0319.bills.core.model.SegmentCategory
import com.dhs0319.bills.core.model.SkipMode
import com.dhs0319.bills.core.settings.SegmentRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SegmentRuleItemTest {
    @get:Rule val compose = createComposeRule()

    private val changes = mutableListOf<SegmentRule>()

    private fun showRule(category: SegmentCategory) {
        val rule = mutableStateOf(SegmentRule(category.defaultMode, category.defaultColor))
        fun save(updated: SegmentRule) {
            changes += updated
            rule.value = updated
        }
        compose.setContent {
            MaterialTheme {
                SegmentRuleItem(
                    category, rule.value, MaterialTheme.shapes.large,
                    onModeChange = { save(rule.value.copy(mode = it)) },
                    onColorChange = { save(rule.value.copy(color = it)) }
                )
            }
        }
    }

    @Test fun rowAndDotSaveIndependentlyAndCloseImmediately() {
        val category = SegmentCategory.Sponsor
        showRule(category)
        compose.onNodeWithText(category.title).performTouchInput { click() }
        compose.onNodeWithText("进度条颜色").assertDoesNotExist()
        compose.onNodeWithText("跳过一次").performClick()
        compose.onNode(isPopup()).assertDoesNotExist()
        compose.onNodeWithText("跳过一次").assertIsDisplayed()
        val changedMode = SegmentRule(SkipMode.Once, category.defaultColor)
        compose.runOnIdle { assertEquals(listOf(changedMode), changes) }

        val dot = compose.onNodeWithContentDescription("广告 / 恰饭的进度条颜色")
        dot.performTouchInput { click() }
        compose.onNode(isPopup()).assertDoesNotExist()
        compose.onNodeWithText("进度条颜色").assertIsDisplayed()
        compose.onNodeWithText("取消").assertDoesNotExist()
        compose.onNodeWithText("确定").assertDoesNotExist()
        compose.onNodeWithContentDescription("广告 / 恰饭的默认颜色").assertIsSelected()
        compose.onNodeWithContentDescription("自我推广的默认颜色").performClick()
        compose.onNodeWithText("进度条颜色").assertDoesNotExist()
        val changedColor = changedMode.copy(color = SegmentCategory.SelfPromo.defaultColor)
        compose.runOnIdle { assertEquals(listOf(changedMode, changedColor), changes) }
        dot.performClick()
        compose.onNodeWithContentDescription("自我推广的默认颜色").assertIsSelected()
        Espresso.pressBack()
        compose.onNodeWithText("进度条颜色").assertDoesNotExist()
        compose.runOnIdle { assertEquals(2, changes.size) }
    }

    @Test fun tappingGapAfterDotOpensModeMenu() {
        showRule(SegmentCategory.Sponsor)
        val title = compose.onNodeWithText("广告 / 恰饭", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val mode = compose.onNodeWithText("手动跳过", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(mode.left >= title.right && mode.top < title.bottom)
        compose.onNodeWithContentDescription("广告 / 恰饭的进度条颜色").performTouchInput {
            click(center.copy(x = center.x + 20.dp.toPx()))
        }
        compose.onNodeWithText("进度条颜色").assertDoesNotExist()
        compose.onNodeWithText("自动跳过").assertIsDisplayed()
    }

    @Test fun largeFontsKeepLongRuleReadableOnNarrowScreen() {
        val category = SegmentCategory.Exclusive
        val systemScale = mutableStateOf(1f)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, systemScale.value)) {
                BiliTheme(ThemeConfig(fontScale = 1.4f)) {
                    Box(Modifier.width(304.dp)) {
                        SegmentRuleItem(
                            category, SegmentRule(category.defaultMode, category.defaultColor),
                            MaterialTheme.shapes.large, {}, {}
                        )
                    }
                }
            }
        }
        fun checkText(text: String, maxLines: Int): Rect {
            val layouts = mutableListOf<TextLayoutResult>()
            val node = compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertFalse(text, layout.didOverflowHeight)
            assertTrue("$text 共 ${layout.lineCount} 行", layout.lineCount <= maxLines)
            for (line in 0 until layout.lineCount) {
                assertTrue(text, layout.getLineRight(line) <= layout.size.width + 1f)
            }
            return node.fetchSemanticsNode().boundsInRoot
        }
        for (scale in listOf(1f, 1.5f, 2f)) {
            compose.runOnIdle { systemScale.value = scale }
            val title = checkText(category.title, 3)
            val description = checkText("独家或抢先体验内容，仅作标记", 4)
            val mode = checkText(category.defaultMode.label, 1)
            assertTrue(description.top >= title.bottom)
            assertFalse(mode.overlaps(title) || mode.overlaps(description))
            if (scale == 2f) assertTrue(mode.top >= description.bottom)
        }
    }

    @Test fun markerOnlyCategoryCannotSelectSkipModes() {
        val category = SegmentCategory.Highlight
        showRule(category)
        compose.onNodeWithText(category.title).performClick()
        compose.onNodeWithText("手动跳过").assertDoesNotExist()
        compose.onNodeWithText("跳过一次").assertDoesNotExist()
        compose.onNodeWithText("自动跳过").assertDoesNotExist()
        compose.onNodeWithText("忽略").performClick()
        compose.onNode(isPopup()).assertDoesNotExist()
        compose.onNodeWithText("忽略").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(SegmentRule(SkipMode.Off, category.defaultColor)), changes) }
    }
}
