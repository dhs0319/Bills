package com.dhs0319.bills.feature.history.watchlater

import com.dhs0319.bills.core.model.WatchLaterCursor
import com.dhs0319.bills.core.model.WatchLaterItem
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab.ALL
import com.dhs0319.bills.core.model.WatchLaterTab.UNFINISHED
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchLaterViewModelTest {
    private val mid = MutableStateFlow(1L)
    private val next = WatchLaterCursor("next", "split")

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun tabsAndSortOrdersReusePagesAndResumeTheirOwnCursors() = runTest {
        val requests = mutableListOf<WatchLaterCursor>()
        val vm = WatchLaterViewModel(mid, { tab, asc, cursor ->
            requests += cursor
            val pageCursor = if (tab == UNFINISHED && !asc) next else WatchLaterCursor("other", "other")
            WatchLaterPage(listOf(item(requests.size.toLong())), pageCursor, hasMore = true)
        }, {})
        runCurrent()
        val first = vm.uiState.value.items
        vm.selectSort(true)
        runCurrent()
        vm.selectTab(ALL)
        runCurrent()
        vm.selectTab(UNFINISHED)
        vm.selectSort(false)
        assertSame(first, vm.uiState.value.items)
        vm.loadMore(ALL)
        vm.loadMore(UNFINISHED)
        vm.loadMore(UNFINISHED)
        runCurrent()
        assertEquals(List(3) { WatchLaterCursor() } + next, requests)
        assertEquals(listOf(item(1), item(4)), vm.uiState.value.items)
    }

    @Test
    fun overlappingPagesKeepSnapshotsAndStopAtACursorCycle() = runTest {
        val other = WatchLaterCursor("other")
        var requests = 0
        val vm = WatchLaterViewModel(mid, { _, _, cursor ->
            requests++
            when (cursor) {
                next -> WatchLaterPage(listOf(item(1), item(2), item(2)), other, true)
                other -> WatchLaterPage(listOf(item(3)), next, true)
                else -> WatchLaterPage(listOf(item(1)), next, true)
            }
        }, {})
        runCurrent()
        val first = vm.uiState.value.items
        repeat(3) {
            vm.loadMore(UNFINISHED)
            runCurrent()
        }
        assertEquals(3, requests)
        assertEquals(listOf(item(1)), first)
        assertEquals(listOf(item(1), item(2), item(3)), vm.uiState.value.items)
        assertFalse(vm.uiState.value.hasMore)
        vm.refresh()
        runCurrent()
        assertEquals(first, vm.uiState.value.items)
        assertTrue(vm.uiState.value.hasMore)
    }

    @Test
    fun failedRefreshKeepsTheLastSuccessfulCursor() = runTest {
        val requests = mutableListOf<WatchLaterCursor>()
        val vm = WatchLaterViewModel(mid, { _, _, cursor ->
            requests += cursor
            if (requests.size == 2) error("offline")
            WatchLaterPage(listOf(item(requests.size.toLong())), next, hasMore = true)
        }, {})
        runCurrent()
        vm.refresh()
        runCurrent()
        assertEquals("offline", vm.uiState.value.errorMessage)
        assertEquals(listOf(item(1)), vm.uiState.value.items)
        vm.loadMore(UNFINISHED)
        runCurrent()
        assertEquals(listOf(WatchLaterCursor(), WatchLaterCursor(), next), requests)
    }

    @Test
    fun deletingDuringPaginationUpdatesBothTabsAndOnlyFiltersOlderCopies() = runTest {
        val pending = CompletableDeferred<WatchLaterPage>()
        val removed = item(1)
        val readded = item(1, added = 2)
        val deletes = mutableListOf<Long>()
        val vm = WatchLaterViewModel(mid, { _, _, cursor ->
            if (cursor == next) pending.await()
            else WatchLaterPage(listOf(removed, item(2)), next, hasMore = true)
        }, { deletes += it })
        runCurrent()
        vm.selectTab(ALL)
        runCurrent()
        vm.loadMore(ALL)
        runCurrent()
        vm.removeItem(removed)
        vm.removeItem(removed)
        runCurrent()
        pending.complete(WatchLaterPage(listOf(removed, readded), next, hasMore = false))
        runCurrent()
        assertEquals(listOf(1L), deletes)
        assertEquals(listOf(item(2), readded), vm.uiState.value.items)
        vm.selectTab(UNFINISHED)
        assertEquals(listOf(item(2)), vm.uiState.value.items)
    }

    @Test
    fun logoutClearsCachedPagesAndIgnoresLateDeletion() = runTest {
        val delete = CompletableDeferred<Unit>()
        val vm = WatchLaterViewModel(mid, { _, _, _ ->
            WatchLaterPage(listOf(item(1)), next, hasMore = false)
        }, { delete.await() })
        runCurrent()
        vm.removeItem(item(1))
        runCurrent()
        mid.value = 0L
        runCurrent()
        assertTrue(vm.uiState.value.pages.isEmpty())
        assertFalse(vm.uiState.value.isLoggedIn)
        mid.value = 2L
        runCurrent()
        delete.complete(Unit)
        runCurrent()
        assertEquals(listOf(item(1)), vm.uiState.value.items)
    }

    private fun item(aid: Long, added: Long = 1L) = WatchLaterItem(
        key = "$aid:$added", aid = aid, cardType = WatchLaterItem.CARD_TYPE_VIDEO,
        title = "video", addedAtSec = added, cover = null, ownerName = null,
        viewText = null, danmakuText = null, durationSec = null, progressSec = null,
        badge = null, target = null
    )
}
