package com.dhs0319.bills.feature.im.likes

import com.dhs0319.bills.core.model.im.MsgFeedCursor
import com.dhs0319.bills.core.model.im.ReceivedLikeItem
import com.dhs0319.bills.core.model.im.ReceivedLikeType
import com.dhs0319.bills.core.model.im.MsgFeedPage
import com.dhs0319.bills.feature.im.feed.NotificationPages
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReceivedLikesUiStateTest {
    private val firstCursor = MsgFeedCursor(1, 100, 0, false)
    private val nextCursor = MsgFeedCursor(2, 90, 0, false)

    private fun TestScope.pages(next: MsgFeedPage<ReceivedLikeItem>) =
        NotificationPages(backgroundScope, flowOf(1L), ReceivedLikeItem::key) { _, cursor ->
            if (cursor == null) MsgFeedPage(listOf(item(1)), firstCursor) else next
        }.also {
            runCurrent()
            it.loadMore()
            runCurrent()
        }

    @Test fun overlappingPagesKeepUniqueKeysAndDifferentTypes() = runTest {
        val state = pages(MsgFeedPage(listOf(item(1), item(1, ReceivedLikeType.COIN), item(2)), nextCursor))
            .uiState.value
        assertEquals(listOf("LIKE:1", "COIN:1", "LIKE:2"), state.items.map { it.key })
        assertTrue(state.canLoadMore)
    }

    @Test fun repeatedCursorStopsPaginationEvenForDuplicateOnlyPage() = runTest {
        val state = pages(MsgFeedPage(listOf(item(1)), firstCursor)).uiState.value
        assertFalse(state.canLoadMore)
        assertEquals(1, state.items.size)
    }

    @Test fun refreshReplacesItemsAndResetsIndex() = runTest {
        val pages = pages(MsgFeedPage(listOf(item(2)), nextCursor))
        pages.refresh()
        runCurrent()
        val state = pages.uiState.value
        assertEquals(listOf(1L), state.items.map { it.msgId })
        assertTrue(state.canLoadMore)
        assertFalse(state.isBusy)
        assertNull(state.errorMessage)
        assertNull(state.loadMoreError)
    }

    @Test fun emptyMappedPageCanContinueWhenCursorAdvances() = runTest {
        val state = pages(MsgFeedPage(emptyList(), nextCursor)).uiState.value
        assertTrue(state.canLoadMore)
        assertEquals(listOf(1L), state.items.map { it.msgId })
    }

    @Test fun missingOrEndedCursorStopsPagination() = runTest {
        for (cursor in listOf(null, nextCursor.copy(isEnd = true))) {
            assertFalse(pages(MsgFeedPage(emptyList(), cursor)).uiState.value.canLoadMore)
        }
    }

    private fun item(id: Long, type: ReceivedLikeType = ReceivedLikeType.LIKE) = ReceivedLikeItem(
        msgId = id, msgTime = 100, type = type, users = emptyList(), count = 1,
        description = "", coverText = "", coverImage = null
    )
}
