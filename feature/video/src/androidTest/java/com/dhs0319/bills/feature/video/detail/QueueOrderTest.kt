package com.dhs0319.bills.feature.video.detail

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.playback.WatchLaterQueueState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class QueueOrderTest {
    @get:Rule val compose = createComposeRule()

    private fun video(aid: Long) =
        SpaceVideo(aid, 0, VideoTarget.Ugc(aid, 0), "投稿$aid", "", "作者名", null, 30, "1", null, "日期$aid")

    private fun top(aid: Int) = compose.onNodeWithText("投稿$aid", substring = true)
        .assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top

    @Test fun timeOrderSelectsTheFirstVideoAndShowsPublicationTime() {
        val items = listOf(4L, 3L, 2L).map(::video)
        val queue = mutableStateOf(WatchLaterQueueState(items, 0, false, spaceOwner = "极速拍档"))
        var selected = -1
        compose.setContent {
            BiliTheme {
                WatchLaterQueuePanel(
                    queueState = queue,
                    onDismiss = {},
                    onToggleOrder = {
                        queue.value = queue.value.copy(
                            items = queue.value.items.reversed(), index = 0, oldestFirst = !queue.value.oldestFirst
                        )
                    },
                    onLoadMore = {},
                    onSelect = { selected = it }
                )
            }
        }

        compose.onNodeWithText("极速拍档的视频").assertIsDisplayed()
        compose.onNodeWithText("（3个视频）").assertIsDisplayed()
        assertTrue(top(4) < top(3))
        compose.onNodeWithText("作者名").assertDoesNotExist()
        compose.onNodeWithText("日期4", substring = true).assertIsDisplayed()
        compose.onNodeWithText("正序").performClick()
        compose.onNodeWithText("倒序").assertIsDisplayed()
        assertTrue(top(2) < top(3) && top(3) < top(4))
        compose.onNodeWithText("当前播放 投稿2", substring = true).assertIsDisplayed()
        compose.onNodeWithText("倒序").performClick()
        compose.onNodeWithText("当前播放 投稿4", substring = true).assertIsDisplayed()
        compose.onNodeWithText("投稿2").performClick()
        compose.runOnIdle { assertEquals(2, selected) }
    }

    @Test fun resumeRetainsTheCurrentCardWhenEarlierVideosArrive() {
        val items = (30L downTo 1L).map(::video)
        val queue = mutableStateOf(
            WatchLaterQueueState(items, 0, false, spaceOwner = "作者", total = 50, hasPrevious = true)
        )
        var requests = 0
        compose.setContent {
            BiliTheme {
                WatchLaterQueuePanel(
                    queueState = queue, onDismiss = {}, onToggleOrder = {}, onSelect = {},
                    onLoadMore = { previous ->
                        assertTrue(previous)
                        requests++
                        queue.value = queue.value.copy(
                            items = (50L downTo 31L).map(::video) + items, index = 20, hasPrevious = false
                        )
                    }
                )
            }
        }
        compose.onNodeWithText("（50个视频）").assertIsDisplayed()
        compose.onNodeWithText("当前播放 投稿30", substring = true).assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, requests) }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        assertTrue(top(50) < top(49))
    }

    @Test fun orderChangeReturnsToTheTopAndLoadsTheNewTail() {
        val items = (60L downTo 31L).map(::video)
        val queue = mutableStateOf(WatchLaterQueueState(items, 0, true, spaceOwner = "作者", total = 32))
        var requests = 0
        compose.setContent {
            BiliTheme {
                WatchLaterQueuePanel(
                    queueState = queue,
                    onDismiss = {},
                    onToggleOrder = { queue.value = queue.value.copy(sorting = true) },
                    onLoadMore = {
                        requests++
                        queue.value = queue.value.copy(items = queue.value.items + listOf(video(59), video(60)), hasMore = false)
                    },
                    onSelect = {}
                )
            }
        }
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(14)
        compose.onNodeWithText("正序").performClick()
        compose.onNodeWithText("正序").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("排序中").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, requests)
            queue.value = queue.value.copy(items = (29L..58L).map(::video), sorting = false, oldestFirst = true)
        }
        compose.onNodeWithText("倒序").assertIsDisplayed()
        compose.onNodeWithText("当前播放 投稿29", substring = true).assertIsDisplayed()
        list.performScrollToIndex(items.lastIndex)
        compose.runOnIdle {
            assertEquals(1, requests)
            assertEquals(29L, queue.value.current.queueAid)
        }
        list.performScrollToIndex(queue.value.items.lastIndex)
        assertTrue(top(58) < top(59) && top(59) < top(60))
    }
}
