package com.dhs0319.bills.feature.im.feed

import com.dhs0319.bills.core.model.MsgFeedFilter
import com.dhs0319.bills.core.model.im.MsgFeedCursor
import com.dhs0319.bills.core.model.im.MsgFeedPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationPagesTest {
    private fun cursor(id: Long) = MsgFeedCursor(id, 100, 0, false)

    @Test fun cancelledAccountAndFilterCannotRestoreOldResults() = runTest {
        val sessions = MutableSharedFlow<Long>(replay = 1)
        val pending = CompletableDeferred<Unit>()
        var requests = 0
        val pages = NotificationPages<String>(backgroundScope, sessions, { it }) { filter, _ ->
            val call = ++requests
            if (call <= 2) withContext(NonCancellable) { pending.await() }
            MsgFeedPage(listOf("$filter-$call"), null)
        }
        sessions.emit(1)
        runCurrent()
        pages.changeFilter(MsgFeedFilter.AT_ME)
        runCurrent()
        sessions.emit(2)
        runCurrent()
        pending.complete(Unit)
        runCurrent()
        assertEquals(listOf("AT_ME-3"), pages.uiState.value.items)
        sessions.emit(2)
        runCurrent()
        assertEquals(listOf("AT_ME-4"), pages.uiState.value.items)
        sessions.emit(0)
        runCurrent()
        pages.refresh()
        pages.loadMore()
        runCurrent()
        assertTrue(pages.uiState.value.items.isEmpty())
        assertFalse(pages.uiState.value.isLoggedIn)
        assertEquals(4, requests)
    }

    @Test fun repeatedCursorAndDuplicateItemsDoNotLoop() = runTest {
        var requests = 0
        val pages = NotificationPages<String>(backgroundScope, flowOf(1L), { it }) { _, _ ->
            when (++requests) {
                1 -> MsgFeedPage(listOf("a", "a"), cursor(1))
                2 -> MsgFeedPage(listOf("a", "b"), cursor(2))
                else -> MsgFeedPage(listOf("c"), cursor(1))
            }
        }
        runCurrent()
        repeat(5) {
            pages.loadMore()
            pages.loadMore()
            runCurrent()
        }
        assertEquals(listOf("a", "b", "c"), pages.uiState.value.items)
        assertEquals(3, requests)
        assertFalse(pages.uiState.value.canLoadMore)
    }

    @Test fun failedRefreshAndAppendKeepTheLastGoodCursorForRetry() = runTest {
        val requests = mutableListOf<MsgFeedCursor?>()
        val pages = NotificationPages<String>(backgroundScope, flowOf(1L), { it }) { _, next ->
            requests.add(next)
            when (requests.size) {
                1 -> MsgFeedPage(listOf("a"), cursor(1))
                2, 3 -> error("网络异常")
                else -> MsgFeedPage(listOf("a", "b"), null)
            }
        }
        runCurrent()
        pages.refresh()
        runCurrent()
        assertEquals("网络异常", pages.uiState.value.errorMessage)
        assertEquals(listOf("a"), pages.uiState.value.items)
        pages.loadMore()
        runCurrent()
        assertEquals("网络异常", pages.uiState.value.loadMoreError)
        pages.loadMore()
        runCurrent()
        assertEquals(listOf(null, null, cursor(1), cursor(1)), requests)
        assertEquals(listOf("a", "b"), pages.uiState.value.items)
        assertFalse(pages.uiState.value.canLoadMore)
    }

    @Test fun advancingEmptyPagesHaveABound() = runTest {
        var calls = 0L
        val pages = NotificationPages<String>(backgroundScope, flowOf(1L), { it }) { _, _ ->
            MsgFeedPage(emptyList(), cursor(++calls))
        }
        runCurrent()
        repeat(6) {
            pages.loadMore()
            runCurrent()
        }
        assertEquals(3L, calls)
        assertFalse(pages.uiState.value.canLoadMore)
    }
}
