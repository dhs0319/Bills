package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.WatchLaterCursor
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchLaterQueueTest {
    private val first = queueItem(VideoTarget.Ugc(1, 11))
    private val second = queueItem(VideoTarget.Ugc(2, 22))
    private val invalid = first.copy(target = null)
    private val divider = invalid.copy(cardType = 1, aid = 0)
    private val cursor = WatchLaterCursor("next", "split")

    @Test
    fun reusesTheInitialListAndDoesNotCopyItForAnEmptyLastPage() = runTest {
        val initial = listOf(first, second)
        var requests = 0
        val queue = WatchLaterQueue(this) { _, _, _ ->
            requests++
            WatchLaterPage(listOf(second, invalid, divider), cursor, false)
        }
        queue.start(WatchLaterTab.ALL, false, WatchLaterPage(initial, cursor, true))
        assertSame(initial, queue.state.value!!.items)
        repeat(5) { queue.loadMore() }
        testScheduler.advanceUntilIdle()
        assertEquals(1, requests)
        assertSame(initial, queue.state.value!!.items)
        assertFalse(queue.state.value!!.hasMore)
    }

    @Test
    fun mergingMixedPagesPreservesTheOriginalSnapshotAndVideoOrder() = runTest {
        val third = queueItem(VideoTarget.Ugc(3, 33))
        val fourth = queueItem(VideoTarget.Ugc(4, 44))
        val queue = WatchLaterQueue(this) { _, _, _ ->
            WatchLaterPage(listOf(first, third, invalid, third, fourth), cursor, false)
        }
        val page = WatchLaterPage(listOf(first, divider, first, second), cursor, true)
        queue.start(WatchLaterTab.ALL, false, page)
        val initial = queue.state.value!!.items
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(first, second), initial)
        assertEquals(listOf(first, second, third, fourth), queue.state.value!!.items)
    }

    @Test
    fun prefetchOnlyStartsWithinThreeVideosOfTheEnd() = runTest {
        val initial = (1L..1000L).map { queueItem(VideoTarget.Ugc(it, it)) }
        var requests = 0
        val queue = WatchLaterQueue(this) { _, _, key ->
            requests++
            WatchLaterPage(emptyList(), key, false)
        }
        queue.start(WatchLaterTab.ALL, false, WatchLaterPage(initial, cursor, true))
        queue.select(initial.size - 4)
        testScheduler.advanceUntilIdle()
        assertEquals(0, requests)
        queue.select(initial.size - 3)
        testScheduler.advanceUntilIdle()
        assertEquals(1, requests)
        assertSame(initial, queue.state.value!!.items)
    }

    @Test
    fun skipsUnavailableAndDuplicateVideosAndStopsAtRepeatedCursor() = runTest {
        val requests = mutableListOf<WatchLaterCursor>()
        val queue = WatchLaterQueue(this) { tab, asc, key ->
            assertEquals(WatchLaterTab.ALL, tab)
            assertTrue(asc)
            requests += key
            if (key == cursor) WatchLaterPage(listOf(first, invalid), WatchLaterCursor("end"), true)
            else WatchLaterPage(listOf(second), key, true)
        }
        val page = WatchLaterPage(listOf(divider, invalid, first), cursor, true)
        assertEquals(first.target, queue.start(WatchLaterTab.ALL, true, page))
        queue.loadMore()
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(cursor, WatchLaterCursor("end")), requests)
        assertEquals(listOf(first, second), queue.state.value!!.items)
        assertFalse(queue.state.value!!.hasMore)
        assertEquals(second.target, queue.select(1))
        assertEquals(second, queue.state.value!!.current)
        assertNull(queue.select(2))
    }

    @Test
    fun retryKeepsTheCursorAndManualSelection() = runTest {
        var attempts = 0
        val queue = WatchLaterQueue(this) { _, _, key ->
            assertEquals(cursor, key)
            if (++attempts == 1) error("offline")
            WatchLaterPage(listOf(queueItem(VideoTarget.Ugc(3, 33))), key, false)
        }
        queue.start(WatchLaterTab.UNFINISHED, false, WatchLaterPage(listOf(first, second), cursor, true))
        testScheduler.advanceUntilIdle()
        assertTrue(queue.state.value!!.loadFailed)
        queue.loadMore()
        queue.select(1)
        testScheduler.advanceUntilIdle()
        assertFalse(queue.state.value!!.loadFailed)
        assertEquals(second, queue.state.value!!.current)
        assertEquals(3, queue.state.value!!.items.size)
        queue.clear()
        assertNull(queue.state.value)
    }
}
