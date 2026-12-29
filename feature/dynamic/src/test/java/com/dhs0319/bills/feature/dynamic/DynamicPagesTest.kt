package com.dhs0319.bills.feature.dynamic

import com.dhs0319.bills.core.model.DynamicBody
import com.dhs0319.bills.core.model.DynamicCursor
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.DynamicPage
import com.dhs0319.bills.core.model.DynamicRefresh
import com.dhs0319.bills.core.model.DynamicUpList
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicPagesTest {
    private fun page(offset: Int, vararg ids: Int) = DynamicPage(
        items = ids.map { id ->
            DynamicItem(
                id = id.toString(), type = "text", author = null, publishedText = null,
                body = DynamicBody.Text("动态$id"), stats = null, desc = null, title = null,
                cover = null, badge = null, videoTarget = null, liveRoute = null, spaceRoute = null,
                trackId = null, reportFlowData = null, canOpen = false
            )
        },
        cursor = DynamicCursor(historyOffset = offset.toString(), page = offset + 1),
        hasMore = true, updateNum = 0
    )

    @Test fun onlyAppendsNewIdsAndKeepsEarlierSnapshots() = runTest {
        val pages = DynamicPages { cursor, _ ->
            val n = cursor.page
            page(n, n, n, n + 1)
        }
        val first = pages.load(DynamicRefresh.NEW)
        var last = first
        repeat(50) { last = pages.load(DynamicRefresh.HISTORY) }
        assertEquals(listOf("1", "2"), first.items.map { it.id })
        assertEquals((1..52).map { it.toString() }, last.items.map { it.id })
        assertSame(first.items.first(), last.items.first())
        assertEquals(first.items, pages.load(DynamicRefresh.NEW).items)
    }

    @Test fun emptyAndRepeatedPagesRequireProgressAndKeepTheHeader() = runTest {
        val header = DynamicUpList("最常访问", emptyList())
        val calls = mutableListOf<DynamicRefresh>()
        val pages = DynamicPages { cursor, refresh ->
            calls.add(refresh)
            when (cursor.page) {
                1 -> page(1).copy(upList = header)
                2 -> page(2, 1)
                3 -> page(3, 1)
                4 -> page(4, 2)
                else -> page(4, 2)
            }
        }
        assertSame(header, pages.load(DynamicRefresh.NEW).upList)
        assertEquals(listOf(DynamicRefresh.NEW, DynamicRefresh.HISTORY), calls)
        val next = pages.load(DynamicRefresh.HISTORY)
        assertEquals(listOf("1", "2"), next.items.map { it.id })
        assertFalse(pages.load(DynamicRefresh.HISTORY).hasMore)
        assertEquals(5, calls.size)
    }

    @Test fun boundedDuplicatesCanResumeFromTheLastCursor() = runTest {
        var requests = 0
        val pages = DynamicPages { cursor, _ ->
            requests++
            if (cursor.page < 5) page(cursor.page, 1)
            else page(5, 2).copy(hasMore = false)
        }
        val first = pages.load(DynamicRefresh.NEW)
        val repeated = pages.load(DynamicRefresh.HISTORY)
        assertEquals(4, requests)
        assertSame(first.items, repeated.items)
        assertTrue(repeated.hasMore)
        val last = pages.load(DynamicRefresh.HISTORY)
        assertEquals(listOf("1", "2"), last.items.map { it.id })
        assertFalse(last.hasMore)
    }

    @Test fun stalledRefreshDoesNotDiscardThePreviousCursor() = runTest {
        var empty = false
        val pages = DynamicPages { cursor, _ ->
            if (empty) page(cursor.page) else page(cursor.page, cursor.page)
        }
        pages.load(DynamicRefresh.NEW)
        empty = true
        val stalled = pages.load(DynamicRefresh.NEW)
        assertTrue(stalled.hasMore && stalled.items.isEmpty())
        empty = false
        assertEquals(listOf("1", "2"), pages.load(DynamicRefresh.HISTORY).items.map { it.id })
    }

    @Test fun failedRefreshKeepsCursorAndIndexForRetry() = runTest {
        var fail = false
        val pages = DynamicPages { cursor, _ ->
            if (fail) error("加载失败")
            page(cursor.page, cursor.page)
        }
        pages.load(DynamicRefresh.NEW)
        fail = true
        assertTrue(runCatching { pages.load(DynamicRefresh.NEW) }.exceptionOrNull() is IllegalStateException)
        fail = false
        assertEquals(listOf("1", "2"), pages.load(DynamicRefresh.HISTORY).items.map { it.id })
    }

    @Test fun cancelledResultCannotReplaceTheList() = runTest {
        var cancelRequest = false
        val pages = DynamicPages { cursor, _ ->
            if (cancelRequest) {
                currentCoroutineContext().cancel()
                page(9, 9)
            } else page(cursor.page, cursor.page)
        }
        pages.load(DynamicRefresh.NEW)
        cancelRequest = true
        val job = launch { pages.load(DynamicRefresh.NEW) }
        job.join()
        assertTrue(job.isCancelled)
        cancelRequest = false
        assertEquals(listOf("1", "2"), pages.load(DynamicRefresh.HISTORY).items.map { it.id })
    }
}
