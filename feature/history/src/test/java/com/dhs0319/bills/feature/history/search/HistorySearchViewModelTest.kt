package com.dhs0319.bills.feature.history.search

import androidx.lifecycle.SavedStateHandle
import com.dhs0319.bills.core.model.HistoryItem
import com.dhs0319.bills.core.model.HistorySearchPage
import com.dhs0319.bills.core.model.HistoryTab
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HistorySearchViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun refreshKeepsResultsAndDraftUntilTheSubmittedQueryReturns() = runTest {
        val pending = CompletableDeferred<HistorySearchPage>()
        val requests = mutableListOf<Pair<String, Int>>()
        val vm = HistorySearchViewModel(SavedStateHandle(), flowOf(1L)) { keyword, _, page ->
            requests += keyword to page
            if (requests.size == 3) pending.await()
            else HistorySearchPage(listOf(item("page$page")), hasMore = true)
        }
        vm.updateKeyword("相机")
        vm.submitSearch()
        runCurrent()
        vm.loadMore()
        runCurrent()
        val before = vm.uiState.value.items
        vm.updateKeyword("镜头")
        vm.refresh()
        vm.refresh()
        vm.loadMore()
        runCurrent()

        assertEquals(listOf("相机" to 1, "相机" to 2, "相机" to 1), requests)
        assertTrue(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.canLoadMore)
        assertEquals(before, vm.uiState.value.items)
        pending.complete(HistorySearchPage(listOf(item("fresh")), hasMore = true))
        runCurrent()
        assertEquals("镜头", vm.uiState.value.input)
        assertEquals(listOf("fresh"), vm.uiState.value.items.map { it.key })
        vm.loadMore()
        runCurrent()
        assertEquals("相机" to 2, requests.last())
    }

    @Test
    fun refreshAndPaginationFailuresRetryTheirOwnPage() = runTest {
        val pages = mutableListOf<Int>()
        val vm = HistorySearchViewModel(SavedStateHandle(), flowOf(1L)) { _, _, page ->
            pages += page
            if (pages.size == 2 || pages.size == 4) error("请求失败")
            HistorySearchPage(listOf(item("page$page")), hasMore = true)
        }
        vm.updateKeyword("相机")
        vm.submitSearch()
        runCurrent()
        vm.refresh()
        runCurrent()
        assertEquals(listOf("page1"), vm.uiState.value.items.map { it.key })
        assertNotNull(vm.uiState.value.errorMessage)
        assertFalse(vm.uiState.value.errorOnLoadMore)
        vm.refresh()
        runCurrent()
        vm.loadMore()
        runCurrent()
        assertTrue(vm.uiState.value.errorOnLoadMore)
        vm.loadMore()
        runCurrent()
        assertEquals(listOf(1, 1, 1, 2, 2), pages)
        assertEquals(listOf("page1", "page2"), vm.uiState.value.items.map { it.key })
        assertEquals(null, vm.uiState.value.errorMessage)
    }

    @Test
    fun submittingNewKeywordDiscardsLateRefresh() = runTest {
        val pending = CompletableDeferred<HistorySearchPage>()
        var calls = 0
        val vm = HistorySearchViewModel(SavedStateHandle(), flowOf(1L)) { keyword, _, _ ->
            if (++calls == 2) withContext(NonCancellable) { pending.await() }
            else HistorySearchPage(listOf(item(keyword)), hasMore = false)
        }
        vm.updateKeyword("相机")
        vm.submitSearch()
        runCurrent()
        vm.refresh()
        runCurrent()
        vm.updateKeyword("镜头")
        vm.submitSearch()
        assertTrue(vm.uiState.value.items.isEmpty())
        runCurrent()
        pending.complete(HistorySearchPage(listOf(item("old")), hasMore = true))
        runCurrent()
        assertEquals(listOf("镜头"), vm.uiState.value.items.map { it.key })
        assertFalse(vm.uiState.value.canLoadMore)
    }

    @Test
    fun clearingKeywordImmediatelyRemovesResultsAndDisablesPagination() = runTest {
        for (blank in listOf("", "   ")) {
            var requests = 0
            val viewModel = HistorySearchViewModel(
                SavedStateHandle(mapOf("tab" to HistoryTab.ARCHIVE.business)), flowOf(1L)
            ) { _, _, _ ->
                requests++
                HistorySearchPage(listOf(item("old")), hasMore = true)
            }
            viewModel.updateKeyword("old")
            viewModel.submitSearch()
            runCurrent()
            assertTrue(viewModel.uiState.value.items.isNotEmpty())
            assertTrue(viewModel.uiState.value.canLoadMore)

            viewModel.updateKeyword(blank)

            assertEquals(
                HistorySearchUiState(tab = HistoryTab.ARCHIVE, input = blank),
                viewModel.uiState.value
            )
            assertFalse(viewModel.uiState.value.canLoadMore)
            viewModel.loadMore()
            runCurrent()
            assertEquals(1, requests)
        }
    }

    @Test
    fun clearingKeywordCancelsInitialSearch() = runTest {
        val pending = CompletableDeferred<HistorySearchPage>()
        var cancelled = false
        val viewModel = HistorySearchViewModel(SavedStateHandle(), flowOf(1L)) { _, _, _ ->
            try {
                pending.await()
            } finally {
                cancelled = true
            }
        }
        viewModel.updateKeyword("old")
        viewModel.submitSearch()
        runCurrent()
        assertTrue(viewModel.uiState.value.isLoading)

        viewModel.updateKeyword("")

        assertEquals(HistorySearchUiState(), viewModel.uiState.value)
        runCurrent()
        assertTrue(cancelled)
        pending.complete(HistorySearchPage(listOf(item("old")), hasMore = true))
        runCurrent()
        assertEquals(HistorySearchUiState(), viewModel.uiState.value)
    }

    @Test
    fun clearingDuringPaginationDiscardsLateResultsAndRestartsAtPageOne() = runTest {
        val oldPage = CompletableDeferred<HistorySearchPage>()
        val requests = mutableListOf<Pair<String, Int>>()
        val viewModel = HistorySearchViewModel(SavedStateHandle(), flowOf(1L)) { keyword, _, page ->
            requests += keyword to page
            if (keyword == "old" && page == 2) {
                withContext(NonCancellable) { oldPage.await() }
            } else {
                HistorySearchPage(listOf(item("$keyword:$page")), hasMore = true)
            }
        }
        viewModel.updateKeyword("old")
        viewModel.submitSearch()
        runCurrent()
        viewModel.loadMore()
        runCurrent()
        assertTrue(viewModel.uiState.value.isLoadingMore)

        viewModel.updateKeyword("")
        assertEquals(HistorySearchUiState(), viewModel.uiState.value)
        viewModel.updateKeyword("new")
        viewModel.submitSearch()
        runCurrent()
        val newState = viewModel.uiState.value
        assertEquals(listOf("new:1"), newState.items.map { it.key })

        oldPage.complete(HistorySearchPage(listOf(item("old:2")), hasMore = false))
        runCurrent()
        assertEquals(newState, viewModel.uiState.value)
        viewModel.loadMore()
        runCurrent()
        assertEquals(listOf("new:1", "new:2"), viewModel.uiState.value.items.map { it.key })
        assertEquals(
            listOf("old" to 1, "old" to 2, "new" to 1, "new" to 2),
            requests
        )
    }

    @Test
    fun clearingKeywordRemovesPreviousError() = runTest {
        val viewModel = HistorySearchViewModel(SavedStateHandle(), flowOf(1L)) { _, _, _ ->
            error("Search failed")
        }
        viewModel.updateKeyword("old")
        viewModel.submitSearch()
        runCurrent()
        assertNotNull(viewModel.uiState.value.errorMessage)

        viewModel.updateKeyword("")

        assertEquals(HistorySearchUiState(), viewModel.uiState.value)
    }

    @Test
    fun failedCancelledSearchCannotRestoreErrorAfterClearing() = runTest {
        val pending = CompletableDeferred<Unit>()
        val viewModel = HistorySearchViewModel(SavedStateHandle(), flowOf(1L)) { _, _, _ ->
            withContext(NonCancellable) { pending.await() }
            error("Late failure")
        }
        viewModel.updateKeyword("old")
        viewModel.submitSearch()
        runCurrent()
        viewModel.updateKeyword("")

        pending.complete(Unit)
        runCurrent()

        assertEquals(HistorySearchUiState(), viewModel.uiState.value)
    }

    @Test fun guestDoesNotSendHistorySearch() = runTest {
        var requests = 0
        val vm = HistorySearchViewModel(SavedStateHandle(), flowOf(0L)) { _, _, _ ->
            requests++
            HistorySearchPage(emptyList(), hasMore = false)
        }
        vm.updateKeyword("query")
        vm.submitSearch()
        runCurrent()
        assertEquals(0, requests)
        assertEquals("请先登录", vm.uiState.value.errorMessage)
    }

    @Test fun switchingAccountClearsResultsAndIgnoresLatePage() = runTest {
        val sessions = MutableStateFlow(1L)
        val pending = CompletableDeferred<Unit>()
        val vm = HistorySearchViewModel(SavedStateHandle(), sessions) { _, _, page ->
            if (page > 1) withContext(NonCancellable) { pending.await() }
            HistorySearchPage(listOf(item("page$page")), hasMore = true)
        }
        vm.updateKeyword("old")
        vm.submitSearch()
        runCurrent()
        vm.loadMore()
        runCurrent()
        sessions.value = 2L
        runCurrent()
        assertEquals(HistorySearchUiState(), vm.uiState.value)
        pending.complete(Unit)
        runCurrent()
        assertEquals(HistorySearchUiState(), vm.uiState.value)
    }

    private fun item(key: String) = HistoryItem(
        key = key,
        type = "archive",
        typeLabel = "视频",
        title = key,
        cover = null,
        ownerName = null,
        badge = null,
        subtitle = null,
        deviceLabel = null,
        viewedAtSec = 0,
        progressSec = null,
        durationSec = null,
        target = null
    )
}
