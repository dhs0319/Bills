package com.dhs0319.bills.feature.space

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.designsystem.theme.ThemeConfig
import com.dhs0319.bills.core.designsystem.theme.ThemeMode
import com.dhs0319.bills.core.model.DynamicBody
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoTarget
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SpaceSearchScreenTest {
    @get:Rule val compose = createComposeRule()

    private val video = SpaceVideo(
        123, 456, VideoTarget.Ugc(123, 456), "相机评测", "", "作者", "科技", 60, "12", "3", "昨天"
    )
    private val post = DynamicItem(
        id = "789", type = "text", author = null, body = DynamicBody.Text("相机随拍"),
        stats = null, publishedText = "上周", desc = null, title = null, cover = null, badge = null,
        videoTarget = null, liveRoute = null, spaceRoute = null, trackId = null, reportFlowData = null, canOpen = false
    )

    @Test fun initialLoadingIsDelayedAndPaginationKeepsResults() {
        val state = mutableStateOf(SpaceSearchState("相机", videos = SpaceFeed(loading = true)))
        compose.mainClock.autoAdvance = false
        try {
            compose.setContent {
                BiliTheme(ThemeConfig(themeMode = ThemeMode.LIGHT)) {
                    SpaceSearchContent(
                        SpaceRoute(42L, "作者"), state.value, {}, {}, {}, {}, {},
                        onSubmit = { _, _ -> }, onEnsureLoaded = {}, onLoad = {}
                    )
                }
            }
            val spinner = compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
            compose.mainClock.advanceTimeBy(160)
            spinner.assertDoesNotExist()
            compose.mainClock.advanceTimeBy(100)
            spinner.assertIsDisplayed()
            compose.runOnIdle {
                state.value = state.value.copy(videos = SpaceFeed(listOf(video), loading = true))
            }
            compose.mainClock.advanceTimeBy(64)
            compose.onNodeWithText("相机评测").assertIsDisplayed()
            spinner.assertIsDisplayed()
            compose.runOnIdle { state.value = state.value.copy(videos = SpaceFeed(listOf(video))) }
            compose.mainClock.advanceTimeBy(64)
            spinner.assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun submitSwitchOpenAndClear() {
        val state = mutableStateOf(SpaceSearchState())
        var opened: Any? = null
        var query: Pair<String, SpaceSearchTab>? = null
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = ThemeMode.LIGHT)) {
                SpaceSearchContent(
                    SpaceRoute(42L, "作者"), state.value, {}, { opened = it }, { opened = it }, {}, {},
                    onSubmit = { text, tab ->
                        query = text to tab
                        state.value = if (text.isEmpty()) SpaceSearchState()
                            else SpaceSearchState(text, videos = SpaceFeed(listOf(video)))
                    },
                    onEnsureLoaded = { tab ->
                        if (tab == SpaceSearchTab.DYNAMICS && state.value.dynamics == null) {
                            state.value = state.value.copy(dynamics = SpaceFeed(listOf(post)))
                        }
                    },
                    onLoad = { error("切换标签不应触发追加或重试") }
                )
            }
        }
        fun assertTabsHidden() {
            compose.onNodeWithText("投稿").assertDoesNotExist()
            compose.onNodeWithText("动态").assertDoesNotExist()
        }
        assertTabsHidden()
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput(" 相机 ")
        assertTabsHidden()
        field.performImeAction()
        compose.runOnIdle { assertEquals("相机" to SpaceSearchTab.VIDEOS, query) }
        compose.onNodeWithText("投稿").assertIsSelected()
        compose.onNodeWithText("相机评测").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(video.target, opened) }
        compose.onNodeWithText("动态").performClick()
        compose.onNodeWithText("上周").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(post.id, opened) }
        compose.onNodeWithText("投稿").performClick()
        compose.onNodeWithText("相机评测").assertIsDisplayed()
        compose.onNodeWithContentDescription("清空").performClick()
        compose.onNodeWithText("相机评测").assertDoesNotExist()
        assertTabsHidden()
        field.assertIsDisplayed()
    }
}
