package com.dhs0319.bills.feature.history.watchlater

import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.WatchLaterCursor
import com.dhs0319.bills.core.model.WatchLaterItem
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab
import com.dhs0319.bills.core.model.WatchLaterTab.ALL
import com.dhs0319.bills.core.model.WatchLaterTab.UNFINISHED
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchLaterViewModelTest {
    private val mid = MutableStateFlow(1L)
    private val next = WatchLaterCursor("next", "split")
    private val WatchLaterViewModel.currentPage get() = checkNotNull(uiState.value.current)

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun reloginWithSameMidDiscardsFirstPageAndLoadsAgain() = runTest {
        val sessions = MutableSharedFlow<Long>(replay = 1)
        sessions.emit(1L)
        var requests = 0
        val vm = WatchLaterViewModel(mid, { _, _, _ ->
            requests++
            WatchLaterPage(listOf(item(2)), next, false)
        }, {}, cachedFirstPage = { WatchLaterPage(listOf(item(1)), next, false) }, sessionMids = sessions)
        runCurrent()
        assertEquals(listOf(item(1)), vm.currentPage.items)
        sessions.emit(1L)
        runCurrent()
        assertEquals(1, requests)
        assertEquals(listOf(item(2)), vm.currentPage.items)
    }

    @Test
    fun preparingAndSwitchingTabsShareRequestsEvenWhenResultsArriveInReverseOrder() = runTest {
        val first = CompletableDeferred<WatchLaterPage>()
        val second = CompletableDeferred<WatchLaterPage>()
        val requests = mutableListOf<WatchLaterTab>()
        val vm = WatchLaterViewModel(mid, { tab, _, _ ->
            requests += tab
            if (tab == UNFINISHED) first.await() else second.await()
        }, {})
        runCurrent()
        assertEquals(listOf(UNFINISHED), requests)
        vm.prepareTab(ALL)
        vm.prepareTab(ALL)
        runCurrent()
        assertEquals(UNFINISHED, vm.uiState.value.key.tab)
        vm.selectTab(ALL)
        vm.selectTab(UNFINISHED)
        vm.selectTab(ALL)
        second.complete(WatchLaterPage(listOf(item(2)), next, true))
        runCurrent()
        first.complete(WatchLaterPage(listOf(item(1)), next, false))
        runCurrent()
        assertEquals(listOf(item(2)), vm.currentPage.items)
        assertTrue(vm.currentPage.hasMore)
        vm.selectTab(UNFINISHED)
        assertEquals(listOf(item(1)), vm.currentPage.items)
        assertEquals(listOf(UNFINISHED, ALL), requests)
    }

    @Test
    fun accountChangeCancelsBothTabsAndDropsTheirPages() = runTest {
        val pending = CompletableDeferred<WatchLaterPage>()
        val cancelled = mutableSetOf<WatchLaterTab>()
        val vm = WatchLaterViewModel(mid, { tab, _, _ ->
            if (mid.value == 1L) {
                try {
                    pending.await()
                } finally {
                    cancelled += tab
                }
            } else WatchLaterPage(listOf(item(2)), next, false)
        }, {})
        runCurrent()
        vm.prepareTab(ALL)
        runCurrent()
        mid.value = 2L
        runCurrent()
        assertEquals(setOf(UNFINISHED, ALL), cancelled)
        assertEquals(setOf(WatchLaterKey()), vm.uiState.value.pages.keys)
        assertEquals(listOf(item(2)), vm.currentPage.items)
    }

    @Test
    fun cachedEntrySkipsNetworkAndSupportsPaginationAndManualRefresh() = runTest {
        val requests = mutableListOf<WatchLaterCursor>()
        val first = WatchLaterPage(listOf(item(1)), next, true)
        val vm = WatchLaterViewModel(mid, { _, _, cursor ->
            requests += cursor
            WatchLaterPage(listOf(item(2)), next, false)
        }, {}, { first })
        runCurrent()
        assertEquals(first, vm.currentPage.page)
        assertTrue(requests.isEmpty())
        vm.loadMore(UNFINISHED)
        runCurrent()
        assertEquals(listOf(item(1), item(2)), vm.currentPage.items)
        vm.refresh()
        runCurrent()
        assertEquals(listOf(item(2)), vm.currentPage.items)
        assertEquals(listOf(next, WatchLaterCursor()), requests)
    }

    @Test
    fun failedPreparationIsIsolatedAndRetriedOnlyOnRequest() = runTest {
        var attempts = 0
        val vm = WatchLaterViewModel(mid, { tab, _, _ ->
            if (tab == ALL && ++attempts == 1) error("offline")
            WatchLaterPage(listOf(item(1)), next, false)
        }, {})
        runCurrent()
        vm.prepareTab(ALL)
        runCurrent()
        assertNull(vm.currentPage.errorMessage)
        vm.selectTab(ALL)
        assertEquals("offline", vm.currentPage.errorMessage)
        vm.refresh()
        runCurrent()
        assertNull(vm.currentPage.errorMessage)
        assertEquals(2, attempts)
    }

    @Test
    fun playAllTracksOnlyDistinctPlayableItemsAcrossPagesAndDeletion() = runTest {
        val video = item(2).copy(target = VideoTarget.Ugc(aid = 2L, cid = 20L))
        val other = item(3).copy(target = VideoTarget.Ugc(aid = 3L, cid = 30L))
        val vm = WatchLaterViewModel(mid, { _, _, cursor ->
            if (cursor == next) WatchLaterPage(listOf(video, video, other), next, false)
            else WatchLaterPage(listOf(item(1)), next, true)
        }, {})
        runCurrent()
        assertNull(vm.uiState.value.playablePage)
        vm.loadMore(UNFINISHED)
        runCurrent()
        assertEquals(listOf(item(1), video, other), vm.uiState.value.playablePage?.items)
        vm.removeItem(video)
        runCurrent()
        assertEquals(listOf(item(1), other), vm.uiState.value.playablePage?.items)
        vm.removeItem(other)
        runCurrent()
        assertNull(vm.uiState.value.playablePage)
    }

    @Test
    fun playAllKeepsTheCurrentPageUntilRefreshOrTabChangeReplacesIt() = runTest {
        val video = item(1).copy(target = VideoTarget.Ugc(aid = 1L, cid = 10L))
        val vm = WatchLaterViewModel(mid, { tab, _, _ ->
            val items = if (tab == UNFINISHED) listOf(video) else emptyList()
            WatchLaterPage(items, next, false)
        }, {})
        runCurrent()
        val first = checkNotNull(vm.uiState.value.playablePage)
        vm.refresh()
        assertSame(first, vm.uiState.value.playablePage)
        runCurrent()
        vm.selectTab(ALL)
        assertNull(vm.uiState.value.playablePage)
        runCurrent()
        assertNull(vm.uiState.value.playablePage)
        vm.selectTab(UNFINISHED)
        assertEquals(first, vm.uiState.value.playablePage)
        mid.value = 0L
        runCurrent()
        assertNull(vm.uiState.value.playablePage)
    }

    @Test
    fun sortingDuringPaginationCancelsTheOldRequestAndPreservesItsCursor() = runTest {
        val pending = CompletableDeferred<WatchLaterPage>()
        var cancelled = false
        val vm = WatchLaterViewModel(mid, { _, asc, cursor ->
            when {
                asc -> WatchLaterPage(listOf(item(2)), next, false)
                cursor == next -> try {
                    pending.await()
                } finally {
                    cancelled = pending.isActive
                }
                else -> WatchLaterPage(listOf(item(1)), next, true)
            }
        }, {})
        runCurrent()
        vm.loadMore(UNFINISHED)
        runCurrent()
        assertTrue(vm.currentPage.isLoadingMore)
        vm.selectSort(true)
        runCurrent()
        assertTrue(cancelled)
        pending.complete(WatchLaterPage(listOf(item(3)), next, false))
        runCurrent()
        assertEquals(listOf(item(2)), vm.currentPage.items)
        vm.selectSort(false)
        assertEquals(listOf(item(1)), vm.currentPage.items)
        vm.loadMore(UNFINISHED)
        runCurrent()
        assertEquals(listOf(item(1), item(3)), vm.currentPage.items)
    }

    @Test
    fun tabsAndSortOrdersReusePagesAndResumeTheirOwnCursors() = runTest {
        val requests = mutableListOf<WatchLaterCursor>()
        val vm = WatchLaterViewModel(mid, { tab, asc, cursor ->
            requests += cursor
            val pageCursor = if (tab == UNFINISHED && !asc) next else WatchLaterCursor("other", "other")
            WatchLaterPage(listOf(item(requests.size.toLong())), pageCursor, hasMore = true)
        }, {})
        runCurrent()
        val first = vm.currentPage.items
        vm.selectSort(true)
        runCurrent()
        vm.selectTab(ALL)
        runCurrent()
        vm.selectTab(UNFINISHED)
        vm.selectSort(false)
        assertSame(first, vm.currentPage.items)
        vm.loadMore(ALL)
        vm.loadMore(UNFINISHED)
        vm.loadMore(UNFINISHED)
        runCurrent()
        assertEquals(List(3) { WatchLaterCursor() } + next, requests)
        assertEquals(listOf(item(1), item(4)), vm.currentPage.items)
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
        val first = vm.currentPage.items
        repeat(3) {
            vm.loadMore(UNFINISHED)
            runCurrent()
        }
        assertEquals(3, requests)
        assertEquals(listOf(item(1)), first)
        assertEquals(listOf(item(1), item(2), item(3)), vm.currentPage.items)
        assertFalse(vm.currentPage.hasMore)
        vm.refresh()
        runCurrent()
        assertEquals(first, vm.currentPage.items)
        assertTrue(vm.currentPage.hasMore)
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
        assertEquals("offline", vm.currentPage.errorMessage)
        assertEquals(listOf(item(1)), vm.currentPage.items)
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
        assertEquals(listOf(item(2), readded), vm.currentPage.items)
        vm.selectTab(UNFINISHED)
        assertEquals(listOf(item(2)), vm.currentPage.items)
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
        assertEquals(listOf(item(1)), vm.currentPage.items)
    }

    private fun item(aid: Long, added: Long = 1L) = WatchLaterItem(
        key = "$aid:$added", aid = aid, cardType = WatchLaterItem.CARD_TYPE_VIDEO,
        title = "video", addedAtSec = added, cover = null, ownerName = null,
        viewText = null, danmakuText = null, durationSec = null, progressSec = null,
        badge = null, target = null
    )
}
