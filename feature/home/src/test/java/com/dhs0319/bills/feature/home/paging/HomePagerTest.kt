package com.dhs0319.bills.feature.home.paging

import com.dhs0319.bills.core.popular.PopularCursor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomePagerTest {
    @Test
    fun accountChangeDropsOldCardsAndRejectsLateAppendUntilReactivated() = runTest {
        val calls = mutableListOf<Int>()
        val oldPage = CompletableDeferred<Unit>()
        var first = listOf(1, 2)
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { page ->
            calls += page
            if (page == 0) HomePage(first, 1) else {
                withContext(NonCancellable) { oldPage.await() }
                HomePage(listOf(3), 2)
            }
        }, batchSize = 1, prependOnRefresh = true)
        pager.activate(0)
        runCurrent()
        pager.loadMore()
        runCurrent()
        pager.reset()
        oldPage.complete(Unit)
        advanceUntilIdle()
        assertEquals(HomePagingState<Int>(), pager.state.value)
        assertEquals(listOf(0, 1), calls)

        first = listOf(2, 4)
        pager.activate(0)
        advanceUntilIdle()
        assertEquals(listOf(0, 1, 0), calls)
        assertEquals(first, pager.state.value.items)
        assertNull(pager.state.value.refreshBoundaryIndex)
    }

    @Test
    fun recommendationWaitsForGridAfterNineItemsAndSkipsFilteredAndDuplicatePages() = runTest {
        val calls = mutableListOf<Int>()
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { page ->
            calls += page
            val items = when (page) {
                0, 2 -> (1..9).toList()
                1 -> emptyList()
                else -> (10..18).toList()
            }
            HomePage(items, page + 1)
        }, batchSize = 1, prependOnRefresh = true)
        pager.activate(0)
        advanceUntilIdle()
        assertEquals(listOf(0), calls)
        assertEquals(9, pager.state.value.items.size)
        assertFalse(pager.state.value.isRefreshing)

        pager.loadMore()
        pager.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(0, 1, 2, 3), calls)
        assertEquals((1..18).toList(), pager.state.value.items)
        assertTrue(pager.state.value.hasMore)
    }

    @Test
    fun cursorPagesStopAtServerEndAndRefreshResetsAllCursorFields() = runTest {
        val initialCursor = PopularCursor()
        val nextCursor = PopularCursor(20L, "21", "version-1")
        val calls = mutableListOf<PopularCursor>()
        var refreshed = false
        val pager = HomePager<Int, PopularCursor>(this, { initialCursor }, { it }, { cursor ->
            calls += cursor
            when (cursor) {
                initialCursor -> HomePage(
                    if (refreshed) (100 until 120).toList() else (0 until 20).toList(),
                    nextCursor
                )
                nextCursor -> HomePage(listOf(19, 20, 21, 21), null)
                else -> error("Unexpected cursor: $cursor")
            }
        })

        pager.activate(0)
        advanceUntilIdle()
        pager.loadMore()
        advanceUntilIdle()
        repeat(3) { pager.loadMore() }
        advanceUntilIdle()
        assertEquals(listOf(initialCursor, nextCursor), calls)
        assertEquals((0 until 22).toList(), pager.state.value.items)
        assertFalse(pager.state.value.hasMore)

        refreshed = true
        pager.refresh()
        advanceUntilIdle()
        assertEquals(listOf(initialCursor, nextCursor, initialCursor), calls)
        assertEquals((100 until 120).toList(), pager.state.value.items)
        assertTrue(pager.state.value.hasMore)
        assertNull(pager.state.value.refreshBoundaryIndex)
    }

    @Test
    fun filteredEmptyPageAdvancesToTheNextPageWhenServerHasMore() = runTest {
        val calls = mutableListOf<Int>()
        val pager = HomePager<Int, Int>(this, { 1 }, { it }, { page ->
            calls += page
            when (page) {
                1 -> HomePage(emptyList(), 2)
                2 -> HomePage(listOf(42), null)
                else -> error("Unexpected page: $page")
            }
        })

        pager.activate(0)
        advanceUntilIdle()
        assertEquals(listOf(1, 2), calls)
        assertEquals(listOf(42), pager.state.value.items)
        assertFalse(pager.state.value.hasMore)
        assertNull(pager.state.value.loadMoreError)
    }

    @Test
    fun smallResponsesFillOneBatchAndPublishTheFirstPageImmediately() = runTest {
        val secondPage = CompletableDeferred<Unit>()
        val calls = mutableListOf<Int>()
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { key ->
            calls += key
            if (key == 1) secondPage.await()
            HomePage((key * 10 until key * 10 + 10).toList(), key + 1)
        })
        pager.activate(0)
        runCurrent()
        assertEquals(10, pager.state.value.items.size)
        assertTrue(pager.state.value.isRefreshing)
        secondPage.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(0, 1), calls)
        assertEquals(20, pager.state.value.items.size)
        assertFalse(pager.state.value.isRefreshing)
    }

    @Test
    fun fullPageDoesNotCauseAnUnnecessarySecondRequest() = runTest {
        var calls = 0
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { key ->
            calls++
            HomePage((0 until 20).toList(), key + 1)
        })
        pager.activate(0)
        advanceUntilIdle()
        pager.activate(0)
        advanceUntilIdle()
        assertEquals(1, calls)
    }

    @Test
    fun requestsAreGuardedBeforeCoroutineStarts() = runTest {
        val calls = mutableListOf<Int>()
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { key ->
            calls += key
            HomePage(listOf(key), key + 1)
        }, batchSize = 1)
        pager.activate(0)
        pager.activate(0)
        pager.refresh()
        pager.loadMore()
        advanceUntilIdle()
        pager.loadMore()
        pager.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(0, 1), calls)
    }

    @Test
    fun reenteringTabDoesNotReplayConsumedRefresh() = runTest {
        var calls = 0
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, {
            calls++
            HomePage(listOf(calls), null)
        })
        pager.activate(0)
        advanceUntilIdle()
        assertTrue(pager.activate(1))
        advanceUntilIdle()
        assertFalse(pager.activate(1))
        advanceUntilIdle()
        assertEquals(2, calls)
        assertEquals(listOf(2), pager.state.value.items)
    }

    @Test
    fun failedAppendWaitsForExplicitRetryAndReusesCursor() = runTest {
        var fail = true
        val calls = mutableListOf<Int>()
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { key ->
            calls += key
            if (key == 1 && fail) error("offline")
            HomePage(listOf(key), key + 1)
        }, batchSize = 1)
        pager.refresh()
        advanceUntilIdle()
        pager.loadMore()
        advanceUntilIdle()
        repeat(3) { pager.loadMore() }
        advanceUntilIdle()
        assertEquals(listOf(0, 1), calls)
        assertEquals("offline", pager.state.value.loadMoreError)
        fail = false
        pager.retryLoadMore()
        advanceUntilIdle()
        assertEquals(listOf(0, 1, 1), calls)
        assertEquals(listOf(0, 1), pager.state.value.items)
        assertNull(pager.state.value.loadMoreError)
    }

    @Test
    fun partialBatchFailureKeepsDataAndRetriesOnlyFailedPage() = runTest {
        var fail = true
        val calls = mutableListOf<Int>()
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { key ->
            calls += key
            if (key == 1 && fail) error("offline")
            HomePage(listOf(key), if (key == 1) null else 1)
        })
        pager.refresh()
        advanceUntilIdle()
        assertEquals(listOf(0), pager.state.value.items)
        assertTrue(pager.state.value.hasLoaded)
        assertNotNull(pager.state.value.loadMoreError)
        fail = false
        pager.retryLoadMore()
        advanceUntilIdle()
        assertEquals(listOf(0, 1, 1), calls)
        assertEquals(listOf(0, 1), pager.state.value.items)
        assertFalse(pager.state.value.hasMore)
    }

    @Test
    fun refreshDiscardsLateAppendEvenIfLoaderIgnoresCancellation() = runTest {
        var initial = 10
        var obsoleteAccepted = false
        val lateResponse = CompletableDeferred<Unit>()
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { key ->
            if (key == 0) HomePage(listOf(initial), 1)
            else {
                withContext(NonCancellable) { lateResponse.await() }
                HomePage(listOf(99), 2) { obsoleteAccepted = true }
            }
        }, batchSize = 1)
        pager.refresh()
        advanceUntilIdle()
        pager.loadMore()
        runCurrent()
        initial = 20
        pager.refresh()
        runCurrent()
        lateResponse.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(20), pager.state.value.items)
        assertFalse(obsoleteAccepted)
        assertFalse(pager.state.value.isLoadingMore)
        assertNull(pager.state.value.loadMoreError)
    }

    @Test
    fun failedRefreshPreservesDataAndPausesAppendUntilRefreshRetry() = runTest {
        var fail = false
        var calls = 0
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, {
            calls++
            if (fail) error("offline")
            HomePage(listOf(calls), 1)
        }, batchSize = 1)
        pager.refresh()
        advanceUntilIdle()
        fail = true
        pager.refresh()
        advanceUntilIdle()
        pager.loadMore()
        advanceUntilIdle()
        assertEquals(2, calls)
        assertEquals(listOf(1), pager.state.value.items)
        assertNotNull(pager.state.value.errorMessage)
        fail = false
        pager.refresh()
        advanceUntilIdle()
        assertEquals(listOf(3), pager.state.value.items)
        assertNull(pager.state.value.errorMessage)
    }

    @Test
    fun failedInitialLoadCanBeRetriedWithoutAnActivationLoop() = runTest {
        var fail = true
        var calls = 0
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, {
            calls++
            if (fail) error("offline")
            HomePage(listOf(1), null)
        })
        pager.activate(0)
        advanceUntilIdle()
        pager.activate(0)
        advanceUntilIdle()
        assertEquals(1, calls)
        assertFalse(pager.state.value.hasLoaded)
        fail = false
        pager.refresh()
        advanceUntilIdle()
        assertEquals(listOf(1), pager.state.value.items)
    }

    @Test
    fun emptyAndDuplicatePagesHaveABoundedRequestBudget() = runTest {
        val calls = mutableListOf<Int>()
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { key ->
            calls += key
            HomePage(emptyList(), key + 1)
        })
        pager.refresh()
        advanceUntilIdle()
        pager.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(0, 1, 2), calls)
        assertNotNull(pager.state.value.loadMoreError)
        assertTrue(pager.state.value.hasMore)
    }

    @Test
    fun repeatedCursorStopsAndDuplicatesDoNotCreateDuplicateKeys() = runTest {
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { key ->
            if (key == 0) HomePage(listOf(1, 1, 2), 1)
            else HomePage(listOf(2, 3, 3), 1)
        })
        pager.refresh()
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 3), pager.state.value.items)
        assertFalse(pager.state.value.hasMore)
        pager.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 3), pager.state.value.items)
    }

    @Test
    fun refreshCanRestartInitialBufferingForAnExplicitPreferenceChange() = runTest {
        var initial = 1
        val obsolete = CompletableDeferred<Unit>()
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { key ->
            if (key == 0) HomePage(listOf(initial), 1)
            else {
                obsolete.await()
                HomePage(listOf(99), null)
            }
        })
        pager.refresh()
        runCurrent()
        initial = 2
        pager.refresh(restart = true)
        runCurrent()
        assertEquals(listOf(2), pager.state.value.items)
        obsolete.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(2, 99), pager.state.value.items)
    }

    @Test
    fun prependRefreshKeepsOldItemsAfterAllNewPagesAndRetainsOldAppendCursor() = runTest {
        val secondRefreshPage = CompletableDeferred<Unit>()
        val calls = mutableListOf<Int>()
        var refreshRound = 0
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { key ->
            calls += key
            when (key) {
                0 -> when (refreshRound) {
                    0 -> HomePage(listOf(10, 11), 100)
                    1 -> HomePage(listOf(1, 10), 1)
                    else -> HomePage(listOf(3, 1), null)
                }
                1 -> {
                    secondRefreshPage.await()
                    HomePage(listOf(2, 11), 2)
                }
                100 -> HomePage(listOf(12, 13), 200)
                200 -> HomePage(listOf(14, 15), null)
                else -> error("Unexpected cursor: $key")
            }
        }, batchSize = 2, prependOnRefresh = true)

        pager.refresh()
        advanceUntilIdle()
        pager.loadMore()
        advanceUntilIdle()
        refreshRound = 1
        pager.refresh()
        runCurrent()
        assertEquals(listOf(1, 10, 11, 12, 13), pager.state.value.items)
        assertTrue(pager.state.value.isRefreshing)
        secondRefreshPage.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 10, 11, 12, 13), pager.state.value.items)

        pager.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 10, 11, 12, 13, 14, 15), pager.state.value.items)
        assertEquals(listOf(0, 100, 0, 1, 200), calls)

        refreshRound = 2
        pager.refresh()
        advanceUntilIdle()
        assertEquals(listOf(3, 1, 2, 10, 11, 12, 13, 14, 15), pager.state.value.items)
    }

    @Test
    fun failedSecondPrependPageKeepsOldItemsAndRetriesRefresh() = runTest {
        var refreshRound = 0
        val calls = mutableListOf<Int>()
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { key ->
            calls += key
            when (key) {
                0 -> when (refreshRound) {
                    0 -> HomePage(listOf(10, 11), 100)
                    1 -> HomePage(listOf(1, 10), 1)
                    else -> HomePage(listOf(2, 1), null)
                }
                1 -> error("offline")
                100 -> HomePage(listOf(12, 13), null)
                else -> error("Unexpected cursor: $key")
            }
        }, batchSize = 2, prependOnRefresh = true)

        pager.refresh()
        advanceUntilIdle()
        refreshRound = 1
        pager.refresh()
        advanceUntilIdle()
        assertEquals(listOf(1, 10, 11), pager.state.value.items)
        assertEquals("offline", pager.state.value.errorMessage)
        assertNull(pager.state.value.loadMoreError)

        refreshRound = 2
        pager.refresh()
        advanceUntilIdle()
        assertEquals(listOf(2, 1, 10, 11), pager.state.value.items)
        pager.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(2, 1, 10, 11, 12, 13), pager.state.value.items)
        assertEquals(listOf(0, 0, 1, 0, 100), calls)
    }

    @Test
    fun appendAndPrependShareCardsWithoutChangingPublishedSnapshots() = runTest {
        var round = 0
        var keyReads = 0
        val updates = mutableListOf<HomePagingState<Int>>()
        val pager = HomePager<Int, Int>(this, { 0 }, { keyReads++; it }, { page ->
            val first = if (page == 0 && round > 0) -20 else page * 20
            HomePage((first until first + 20).toList(), page + 1)
        }, onStateChanged = { updates.add(it) }, batchSize = 1, prependOnRefresh = true)
        pager.refresh()
        advanceUntilIdle()
        assertEquals(2, updates.size)
        val first = pager.state.value.items
        repeat(50) {
            pager.loadMore()
            advanceUntilIdle()
        }
        val beforeRefresh = pager.state.value.items
        assertEquals(1_020, keyReads)
        assertEquals(102, updates.size)
        round++
        pager.refresh()
        advanceUntilIdle()
        assertEquals(20, pager.state.value.refreshBoundaryIndex)
        val refreshed = pager.state.value.items
        pager.reset()
        assertEquals((0 until 20).toList(), first)
        assertEquals((0 until 1_020).toList(), beforeRefresh)
        assertEquals((-20 until 1_020).toList(), refreshed)
    }
}
