package com.dhs0319.bills.feature.history.watchlater

import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.WatchLaterCursor
import com.dhs0319.bills.core.model.WatchLaterItem
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WatchLaterScreenTest {
    @get:Rule val compose = createComposeRule()
    private val store = ViewModelStore()
    private val requests = mutableListOf<WatchLaterTab>()
    private val played = mutableListOf<WatchLaterTab>()

    @After
    fun clear() = compose.runOnIdle { store.clear() }

    private fun showScreen() {
        val factory = viewModelFactory {
            initializer {
                WatchLaterViewModel(MutableStateFlow(1L), { tab, _, _ ->
                    requests += tab
                    val items = List(30) { index ->
                        val aid = index + 1L
                        WatchLaterItem(
                            key = aid.toString(), aid = aid, cardType = WatchLaterItem.CARD_TYPE_VIDEO,
                            title = "${tab.title}视频$index", cover = null, ownerName = "作者",
                            viewText = null, danmakuText = null, durationSec = 60, progressSec = 0,
                            addedAtSec = 1, badge = null, target = VideoTarget.Ugc(aid, aid)
                        )
                    }
                    WatchLaterPage(items, WatchLaterCursor(), false)
                }, {})
            }
        }
        compose.setContent {
            val vm = remember { ViewModelProvider.create(store, factory)[WatchLaterViewModel::class] }
            WatchLaterScreen({}, {}, { tab, _, _ -> played += tab }, {}, vm)
        }
        compose.waitForIdle()
    }

    @Test
    fun tapStartsRequestBeforeAnimationFinishesAndReusesBothPages() {
        showScreen()
        compose.onNodeWithText("未看完视频0").assertIsDisplayed()
        assertEquals(listOf(WatchLaterTab.UNFINISHED), requests)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("全部").performClick()
        compose.mainClock.advanceTimeBy(32)
        compose.runOnIdle { assertEquals(listOf(WatchLaterTab.UNFINISHED, WatchLaterTab.ALL), requests) }
        compose.onNodeWithContentDescription("播放全部").assertIsDisplayed().performClick()
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("全部视频0").assertIsDisplayed()
        compose.onNodeWithContentDescription("播放全部").performClick()
        compose.onNodeWithText("未看完").performClick()
        compose.onNodeWithText("未看完视频0").assertIsDisplayed()
        assertEquals(listOf(WatchLaterTab.ALL), played)
        assertEquals(2, requests.size)
    }

    @Test
    fun horizontalSwipeLoadsAndPlaysTheDestinationOnlyOnce() {
        showScreen()
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.onNodeWithText("全部视频0").assertIsDisplayed()
        compose.onNodeWithContentDescription("播放全部").performClick()
        compose.runOnIdle {
            assertEquals(listOf(WatchLaterTab.UNFINISHED, WatchLaterTab.ALL), requests)
            assertEquals(listOf(WatchLaterTab.ALL), played)
        }
    }

    @Test
    fun verticalScrollKeepsPlayAllAndDoesNotLoadOtherTab() {
        showScreen()
        compose.onNodeWithText("未看完视频0").performTouchInput { swipeUp() }
        compose.onNodeWithContentDescription("播放全部").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(listOf(WatchLaterTab.UNFINISHED), requests)
            assertEquals(listOf(WatchLaterTab.UNFINISHED), played)
        }
    }
}
