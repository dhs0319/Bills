package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.SpacePlaylist
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoQueuePage
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.WatchLaterCursor
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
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

    private fun submission(aid: Long) = SpaceVideo(
        aid, 0, VideoTarget.Ugc(aid, 0), "投稿$aid", "", null, null, 30, "123", null, null
    )

    @Test
    fun resumeUsesTheRequestedVideoAndKeepsBothSides() = runTest {
        val queue = WatchLaterQueue(this) { _, _, _ -> error("Unexpected request") }
        val page = VideoQueuePage(
            items = listOf(submission(4), submission(3)),
            loadPrevious = { VideoQueuePage(listOf(submission(6), submission(5), submission(4))) },
            loadNext = { VideoQueuePage(listOf(submission(3), submission(2), submission(1))) }
        )
        assertEquals(submission(3).target, queue.start(SpacePlaylist(page, "作者", 6, startAid = 3)))
        testScheduler.advanceUntilIdle()
        val state = queue.state.value!!
        assertEquals((6L downTo 1L).toList(), state.items.map { it.queueAid })
        assertEquals(3L, state.current.queueAid)
        assertEquals(2L, state.items[state.nextIndex].queueAid)
        assertEquals(4L, state.items[state.previousIndex].queueAid)
        assertFalse(state.hasPrevious)
        assertFalse(state.hasMore)
        assertNull(queue.start(SpacePlaylist(page, "作者", 6, startAid = 10)))
        assertNull(queue.state.value)
    }

    @Test
    fun repeatedPrependAndAppendKeepTheOriginalSelectionAndPublishedSnapshots() = runTest {
        val queue = WatchLaterQueue(this) { _, _, _ -> error("Unexpected request") }
        fun cards(vararg ids: Long) = ids.map(::submission)
        val page = VideoQueuePage(
            cards(6, 5),
            loadPrevious = {
                VideoQueuePage(cards(8, 7), loadPrevious = { VideoQueuePage(cards(10, 9, 8)) })
            },
            loadNext = { VideoQueuePage(cards(4, 3)) { VideoQueuePage(cards(3, 2, 1)) } }
        )
        queue.start(SpacePlaylist(page, "作者", 10, startAid = 5))
        testScheduler.advanceUntilIdle()
        val first = queue.state.value!!
        queue.loadMore()
        queue.loadMore(previous = true)
        testScheduler.advanceUntilIdle()
        val last = queue.state.value!!
        queue.clear()
        assertEquals((8L downTo 3L).toList(), first.items.map { it.queueAid })
        assertEquals((10L downTo 1L).toList(), last.items.map { it.queueAid })
        assertSame(first.current, last.current)
        assertEquals(5L, last.current.queueAid)
        assertFalse(last.hasMore)
        assertFalse(last.hasPrevious)
    }

    @Test
    fun precedingPageRetriesAndKeepsSelectionMadeDuringTheRequest() = runTest {
        val queue = WatchLaterQueue(this) { _, _, _ -> error("Unexpected request") }
        var attempts = 0
        val page = VideoQueuePage(listOf(submission(3), submission(2)), loadPrevious = {
            if (++attempts == 1) error("offline")
            VideoQueuePage(listOf(submission(4)))
        })
        queue.start(SpacePlaylist(page, "作者", 3, startAid = 3))
        testScheduler.advanceUntilIdle()
        assertTrue(queue.state.value!!.previousFailed)
        queue.loadMore(previous = true)
        queue.select(1)
        testScheduler.advanceUntilIdle()
        assertEquals(2, attempts)
        assertEquals(2L, queue.state.value!!.current.queueAid)
        assertFalse(queue.state.value!!.previousFailed)
        assertFalse(queue.state.value!!.hasPrevious)
    }

    @Test
    fun spaceQueueUsesTheSelectedOrderAndRetriesWithoutFetchingWatchLater() = runTest {
        val queue = WatchLaterQueue(this) { _, _, _ -> error("Unexpected watch later request") }
        val initial = listOf(submission(8), submission(3))
        var attempts = 0
        val page = VideoQueuePage(initial) {
            if (++attempts == 1) error("offline")
            VideoQueuePage(listOf(submission(3), submission(5)))
        }
        assertEquals(initial[0].target, queue.start(SpacePlaylist(page, "作者", 3)))
        assertSame(initial, queue.state.value!!.items)
        testScheduler.advanceUntilIdle()
        assertTrue(queue.state.value!!.loadFailed)
        queue.loadMore()
        queue.select(1)
        testScheduler.advanceUntilIdle()
        val state = queue.state.value!!
        assertEquals("作者", state.spaceOwner)
        assertEquals("作者的视频", state.title)
        assertEquals(3, state.total)
        assertEquals(listOf(8L, 3L, 5L), state.items.map { it.queueAid })
        assertFalse(state.hasMore)
        assertEquals(3L, state.current.queueAid)
        assertEquals(submission(5).target, queue.select(2))
        assertEquals(2, attempts)
    }

    @Test
    fun collectionTitleStaysOnSelectionAndResetsForWatchLater() = runTest {
        val queue = WatchLaterQueue(this) { _, _, _ -> error("Unexpected request") }
        val page = VideoQueuePage(listOf(submission(1), submission(2)))
        queue.start(SpacePlaylist(page, "作者", 2, collectionName = "旅行日记"))
        assertEquals("旅行日记", queue.state.value!!.title)
        queue.select(1)
        assertEquals("旅行日记", queue.state.value!!.title)
        queue.start(WatchLaterTab.ALL, false, WatchLaterPage(listOf(first), cursor, false))
        assertEquals("稍后再看", queue.state.value!!.title)
    }

    @Test
    fun switchingOrderStartsAtTheRemoteEndAndContinuesInThatOrder() = runTest {
        val queue = WatchLaterQueue(this) { _, _, _ -> error("Unexpected request") }
        val page = VideoQueuePage(listOf(submission(80), submission(79))) { error("obsolete page") }
        queue.start(SpacePlaylist(page, "作者", 100, startAid = 79) { oldest, _ ->
            if (oldest) VideoQueuePage(listOf(submission(1), submission(2))) {
                VideoQueuePage(listOf(submission(3), submission(4)))
            } else VideoQueuePage(listOf(submission(100), submission(99)))
        })
        assertEquals(submission(1).target, queue.toggleOrder())
        testScheduler.advanceUntilIdle()
        val sorted = queue.state.value!!
        assertTrue(sorted.oldestFirst)
        assertFalse(sorted.hasPrevious)
        assertEquals(0, sorted.index)
        assertEquals(100, sorted.total)
        assertEquals(listOf(1L, 2L, 3L, 4L), sorted.items.map { it.queueAid })
        assertEquals(submission(2).target, queue.select(sorted.nextIndex))
        assertEquals(submission(100).target, queue.toggleOrder())
        assertFalse(queue.state.value!!.oldestFirst)
        assertEquals(0, queue.state.value!!.index)
        assertEquals(99L, queue.state.value!!.items[1].queueAid)
    }

    @Test
    fun failedSortPreservesSelectionAndRetryStartsAtTheFirstPlayableItem() = runTest {
        var attempts = 0
        val queue = WatchLaterQueue(this) { tab, asc, key ->
            assertEquals(WatchLaterTab.ALL, tab)
            assertFalse(asc)
            if (++attempts == 1) error("offline")
            if (key == WatchLaterCursor()) WatchLaterPage(listOf(invalid, divider), cursor, true)
            else WatchLaterPage(listOf(second, first), key, false)
        }
        queue.start(WatchLaterTab.ALL, true, WatchLaterPage(listOf(first), cursor, false))
        assertTrue(runCatching { queue.toggleOrder() }.isFailure)
        assertSame(first, queue.state.value!!.current)
        assertTrue(queue.state.value!!.oldestFirst)
        assertFalse(queue.state.value!!.sorting)
        assertEquals(second.target, queue.toggleOrder())
        assertFalse(queue.state.value!!.oldestFirst)
        assertSame(second, queue.state.value!!.current)
        assertSame(first, queue.state.value!!.items[1])
    }

    @Test
    fun sortingACollectionSharesPendingPaginationAndBlocksDuplicateAppends() = runTest {
        val queue = WatchLaterQueue(this) { _, _, _ -> error("Unexpected request") }
        val pending = CompletableDeferred<VideoQueuePage>()
        val sorting = CompletableDeferred<Unit>()
        var requests = 0
        val page = VideoQueuePage(listOf(submission(3))) {
            requests++
            pending.await()
        }
        queue.start(SpacePlaylist(page, "作者", 3, collectionName = "系列") { _, loaded ->
            assertEquals(listOf(3L, 2L), loaded.items.map { it.queueAid })
            sorting.await()
            val last = checkNotNull(loaded.loadNext).invoke()
            VideoQueuePage(last.items + loaded.items.reversed())
        })
        val order = launch { queue.toggleOrder() }
        testScheduler.runCurrent()
        pending.complete(VideoQueuePage(listOf(submission(2))) {
            requests++
            VideoQueuePage(listOf(submission(1)))
        })
        testScheduler.runCurrent()
        queue.loadMore()
        testScheduler.runCurrent()
        assertEquals(1, requests)
        sorting.complete(Unit)
        order.join()
        assertEquals(2, requests)
        assertEquals(listOf(1L, 2L, 3L), queue.state.value!!.items.map { it.queueAid })
        assertFalse(queue.state.value!!.loading)
    }

    @Test
    fun manualSelectionCancelsPendingOrderAndRejectsDuplicateClicks() = runTest {
        val queue = WatchLaterQueue(this) { _, _, _ -> error("Unexpected request") }
        val pending = CompletableDeferred<VideoQueuePage>()
        val page = VideoQueuePage(listOf(submission(8), submission(3)))
        queue.start(SpacePlaylist(page, "作者", 2, collectionName = "系列") { _, _ -> pending.await() })
        val job = launch { queue.toggleOrder() }
        testScheduler.runCurrent()
        assertTrue(queue.state.value!!.sorting)
        assertNull(queue.toggleOrder())
        queue.select(1)
        pending.complete(VideoQueuePage(listOf(submission(1))))
        testScheduler.advanceUntilIdle()
        assertTrue(job.isCancelled)
        assertFalse(queue.state.value!!.sorting)
        assertEquals("系列", queue.state.value!!.title)
        assertEquals(3L, queue.state.value!!.current.queueAid)
    }

    @Test
    fun duplicateSubmissionPageStopsAndASwitchResetsTheSource() = runTest {
        val queue = WatchLaterQueue(this) { _, _, _ -> error("Unexpected request") }
        val initial = listOf(submission(1))
        val page = VideoQueuePage(initial) {
            VideoQueuePage(initial) { error("Duplicate submission page should stop pagination") }
        }
        queue.start(SpacePlaylist(page, "作者", 5))
        testScheduler.advanceUntilIdle()
        assertFalse(queue.state.value!!.hasMore)
        assertSame(initial, queue.state.value!!.items)
        queue.start(WatchLaterTab.ALL, false, WatchLaterPage(listOf(first), cursor, false))
        assertNull(queue.state.value!!.spaceOwner)
        assertNull(queue.state.value!!.total)
        assertSame(first, queue.state.value!!.current)
    }

    @Test
    fun queueKeysUseResolvedTargetIdsWhenCardsOmitIds() = runTest {
        val queue = WatchLaterQueue(this) { _, _, _ -> error("Unexpected request") }
        val cards = listOf(first.copy(aid = 0), second.copy(aid = 0), first)
        queue.start(WatchLaterTab.ALL, false, WatchLaterPage(cards, cursor, false))
        assertEquals(listOf(1L, 2L), queue.state.value!!.items.map { it.queueAid })
    }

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
