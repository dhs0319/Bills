package com.dhs0319.bills.feature.home.listen

import com.dhs0319.bills.core.model.listen.ListenItem
import com.dhs0319.bills.core.model.listen.ListenRcmdResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ListenHomeViewModelTest {
    private val sessions = MutableSharedFlow<Long>(replay = 1).apply { tryEmit(1L) }

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun page(vararg ids: Long, next: String? = null) = ListenRcmdResult(
        ids.map { ListenItem(1, it, 1, "FM", "", "", 0, 60, 0, 0, "") }, next
    )

    @Test fun hdShortBatchWaitsForGridAndRefreshRestartsFromFirstPage() = runTest {
        val calls = mutableListOf<Pair<String, Boolean>>()
        val vm = ListenHomeViewModel(sessions, { true }) { token, top ->
            calls += token to top
            when (calls.size) {
                1 -> page(1, 2)
                2 -> page(2, 3)
                else -> page(3, 4)
            }
        }
        vm.activate(0)
        runCurrent()
        assertEquals(1, calls.size)
        assertTrue(vm.uiState.value.hasMore)
        vm.loadMore()
        vm.loadMore()
        runCurrent()
        assertEquals(page(1, 2, 3).items, vm.uiState.value.items)
        vm.activate(0)
        runCurrent()
        assertEquals(2, calls.size)
        vm.refresh()
        runCurrent()
        assertEquals(page(3, 4).items, vm.uiState.value.items)
        assertEquals(listOf("" to true, "" to false, "" to true), calls)
    }

    @Test fun hdUsesRealCursorAsSoonAsAvailableAndStopsAtItsEnd() = runTest {
        val calls = mutableListOf<String>()
        val vm = ListenHomeViewModel(sessions, { true }) { token, _ ->
            calls += token
            when (calls.size) {
                1 -> page(1)
                2 -> page(2, next = "next")
                else -> page(3)
            }
        }
        vm.activate(0)
        runCurrent()
        repeat(3) {
            vm.loadMore()
            runCurrent()
        }
        assertEquals(listOf("", "", "next"), calls)
        assertFalse(vm.uiState.value.hasMore)
    }

    @Test fun regularSessionFollowsServerCursorAndRetriesOnlyFailedPage() = runTest {
        val calls = mutableListOf<Pair<String, Boolean>>()
        val vm = ListenHomeViewModel(sessions, { false }) { token, top ->
            calls += token to top
            when (calls.size) {
                1 -> page(1, next = "second")
                2 -> error("请求失败")
                else -> page(2)
            }
        }
        vm.activate(0)
        runCurrent()
        vm.loadMore()
        runCurrent()
        assertNotNull(vm.uiState.value.loadMoreError)
        assertEquals(page(1).items, vm.uiState.value.items)
        vm.retryLoadMore()
        runCurrent()
        assertEquals(listOf("" to true, "second" to false, "second" to false), calls)
        assertEquals(page(1, 2).items, vm.uiState.value.items)
        assertFalse(vm.uiState.value.hasMore)
    }

    @Test fun regularSessionWithoutCursorAndEmptyHdResponseBothStop() = runTest {
        for (hd in listOf(false, true)) {
            var calls = 0
            val vm = ListenHomeViewModel(sessions, { hd }) { _, _ ->
                calls++
                if (hd) page() else page(1)
            }
            vm.activate(0)
            runCurrent()
            vm.loadMore()
            runCurrent()
            assertFalse(vm.uiState.value.hasMore)
            assertEquals(1, calls)
        }
    }

    @Test fun duplicateBatchesPauseAfterThreeAttemptsAndRetryCanRecover() = runTest {
        var calls = 0
        val vm = ListenHomeViewModel(sessions, { true }) { _, _ ->
            if (++calls <= 4) page(1) else page(2)
        }
        vm.activate(0)
        runCurrent()
        vm.loadMore()
        runCurrent()
        assertNotNull(vm.uiState.value.loadMoreError)
        vm.loadMore()
        runCurrent()
        assertEquals(4, calls)
        vm.retryLoadMore()
        runCurrent()
        assertNull(vm.uiState.value.loadMoreError)
        assertEquals(page(1, 2).items, vm.uiState.value.items)
    }

    @Test fun sessionReplacementCancelsAppendEvenWhenMidIsUnchanged() = runTest {
        val pending = CompletableDeferred<Unit>()
        var calls = 0
        val vm = ListenHomeViewModel(sessions, { true }) { _, _ ->
            when (++calls) {
                1 -> page(1)
                2 -> withContext(NonCancellable) {
                    pending.await()
                    page(2)
                }
                else -> page(3)
            }
        }
        vm.activate(0)
        runCurrent()
        vm.loadMore()
        runCurrent()
        sessions.emit(1L)
        runCurrent()
        assertTrue(vm.uiState.value.items.isEmpty())
        assertEquals(2, calls)
        assertTrue(vm.activate(0))
        runCurrent()
        pending.complete(Unit)
        runCurrent()
        assertEquals(page(3).items, vm.uiState.value.items)
        sessions.emit(0L)
        runCurrent()
        assertFalse(vm.uiState.value.hasLoaded)
        assertEquals(2, vm.sessionGeneration)
    }
}
