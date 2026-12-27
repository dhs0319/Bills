package com.dhs0319.bills.feature.space

import androidx.lifecycle.SavedStateHandle
import com.dhs0319.bills.core.model.SpaceListPage
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.space.SpaceSearchTab.DYNAMICS
import com.dhs0319.bills.feature.space.SpaceSearchTab.VIDEOS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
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
class SpaceSearchTest {
    private val saved = SavedStateHandle(mapOf("mid" to 42L, "name" to "示例作者"))

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun video(aid: Long) = SpaceVideo(
        aid, 1, VideoTarget.Ugc(aid, 1), "作品$aid", "", null, null, 1, "1", null, null
    )

    @Test fun onlyLoadsSelectedTabAndKeepsSeparateResults() = runTest {
        val calls = mutableListOf<String>()
        val vm = SpaceSearchViewModel(saved, { 0 }, { mid, query, page ->
            calls += "v:$mid:$query:$page"
            SpaceListPage(listOf(video(1)), true)
        }, { mid, query, page ->
            calls += "d:$mid:$query:$page"
            SpaceListPage(emptyList(), false)
        })
        vm.ensureLoaded(VIDEOS)
        vm.submit("  相机  ", DYNAMICS)
        vm.ensureLoaded(DYNAMICS)
        runCurrent()
        assertEquals(listOf("d:42:相机:1"), calls)
        assertNull(vm.uiState.value.videos)
        vm.ensureLoaded(VIDEOS)
        runCurrent()
        vm.ensureLoaded(DYNAMICS)
        vm.ensureLoaded(VIDEOS)
        vm.load(DYNAMICS)
        runCurrent()
        assertEquals(listOf("d:42:相机:1", "v:42:相机:1"), calls)
        assertTrue(vm.uiState.value.videos!!.canAutoLoad)
        assertFalse(vm.uiState.value.dynamics!!.canAutoLoad)
        vm.submit(" ", VIDEOS)
        vm.load(VIDEOS)
        runCurrent()
        assertEquals(SpaceSearchState(), vm.uiState.value)
        assertEquals(2, calls.size)
    }

    @Test fun failedAppendRetriesSamePageAndStopsOnDuplicates() = runTest {
        val pages = mutableListOf<Int>()
        val vm = SpaceSearchViewModel(saved, { 0 }, { _, _, page ->
            pages += page
            if (pages.size == 2) error("加载失败")
            SpaceListPage(listOf(video(1)), true)
        }, { _, _, _ -> error("意外的动态请求") })
        vm.submit("相机", VIDEOS)
        runCurrent()
        vm.load(VIDEOS)
        vm.load(VIDEOS)
        runCurrent()
        assertNotNull(vm.uiState.value.videos!!.error)
        assertEquals(1, vm.uiState.value.videos!!.items.size)
        vm.ensureLoaded(VIDEOS)
        runCurrent()
        assertEquals(listOf(1, 2), pages)
        vm.load(VIDEOS)
        runCurrent()
        vm.load(VIDEOS)
        runCurrent()
        assertEquals(listOf(1, 2, 2), pages)
        assertEquals(SpaceFeed(listOf(video(1))), vm.uiState.value.videos)
    }

    @Test fun dynamicSearchLimitsEmptyPagesAndRetriesAtTheFailedPage() = runTest {
        val pages = mutableListOf<Int>()
        val vm = SpaceSearchViewModel(saved, { 0 }, { _, _, _ -> error("意外的投稿请求") }, { _, _, page ->
            pages += page
            if (pages.size == 4) error("加载失败")
            SpaceListPage(emptyList(), page < 4)
        })
        vm.submit("相机", DYNAMICS)
        runCurrent()
        assertNotNull(vm.uiState.value.dynamics!!.error)
        assertFalse(vm.uiState.value.dynamics!!.canAutoLoad)
        vm.ensureLoaded(DYNAMICS)
        runCurrent()
        assertEquals(listOf(1, 2, 3), pages)
        vm.load(DYNAMICS)
        runCurrent()
        assertNotNull(vm.uiState.value.dynamics!!.error)
        vm.load(DYNAMICS)
        runCurrent()
        assertEquals(listOf(1, 2, 3, 4, 4), pages)
        assertNull(vm.uiState.value.dynamics!!.error)
        assertFalse(vm.uiState.value.dynamics!!.hasMore)
    }

    @Test fun repeatedLoadWhilePageIsInFlightDoesNotDuplicateRequest() = runTest {
        val pending = CompletableDeferred<SpaceListPage<SpaceVideo>>()
        var requests = 0
        val vm = SpaceSearchViewModel(saved, { 0 }, { _, _, _ ->
            requests++
            pending.await()
        }, { _, _, _ -> error("意外的动态请求") })
        vm.submit("相机", VIDEOS)
        runCurrent()
        vm.load(VIDEOS)
        vm.load(VIDEOS)
        assertEquals(1, requests)
        pending.complete(SpaceListPage(listOf(video(1)), false))
        runCurrent()
    }

    @Test fun lateResultsCannotOverwriteNewQueryOrAccount() = runTest {
        val pending = CompletableDeferred<Unit>()
        var account = 1L
        val vm = SpaceSearchViewModel(saved, { account }, { _, query, _ ->
            val id = account
            if (query == "旧") withContext(NonCancellable) { pending.await() }
            SpaceListPage(listOf(video(id)), false)
        }, { _, _, _ ->
            withContext(NonCancellable) { pending.await() }
            SpaceListPage(emptyList(), false)
        })
        vm.submit("旧", VIDEOS)
        vm.ensureLoaded(DYNAMICS)
        runCurrent()
        vm.submit("新", VIDEOS)
        runCurrent()
        account = 2L
        vm.ensureLoaded(VIDEOS)
        runCurrent()
        pending.complete(Unit)
        runCurrent()
        assertEquals(SpaceSearchState("新", videos = SpaceFeed(listOf(video(2)))), vm.uiState.value)
        assertEquals("新", saved.get<String>("query"))
    }
}
