package com.dhs0319.bills.feature.favorite.search

import androidx.lifecycle.SavedStateHandle
import com.dhs0319.bills.core.favorite.FavoriteSearchPage
import com.dhs0319.bills.core.favorite.FavoriteSearchTarget
import com.dhs0319.bills.core.model.FavoriteContentItem
import com.dhs0319.bills.core.model.FavoriteFolder
import com.dhs0319.bills.feature.favorite.FavoriteTab
import com.dhs0319.bills.feature.favorite.navigation.FAVORITE_FOLDER_FID_ARG
import com.dhs0319.bills.feature.favorite.navigation.FAVORITE_SEARCH_TAB
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FavoriteSearchViewModelTest {
    private val folder = FavoriteFolder(12, "Kotlin", null, null, 1, 0, false)
    private val folders = listOf(folder, folder.copy(fid = 13, title = "旅行"))

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun contentSearchOnlyShowsContentEvenWhenKeywordMatchesAFolder() = runTest {
        val args = SavedStateHandle(mapOf(FAVORITE_SEARCH_TAB to FavoriteTab.CONTENT.name))
        val vm = FavoriteSearchViewModel(args, MutableStateFlow(1L), 1L) { target, keyword, page ->
            assertEquals(FavoriteSearchTarget(folder.fid, allFolders = true), target)
            assertEquals("kot", keyword)
            assertEquals(1, page)
            FavoriteSearchPage(listOf(item(1)), false)
        }
        vm.updateInput(" kot ")
        vm.submit { folders }
        runCurrent()
        assertTrue(vm.uiState.value.folders.isEmpty())
        assertEquals(listOf(item(1)), vm.uiState.value.items)
    }

    @Test
    fun detailSearchStaysInCurrentFolderAcrossRetriesAndNewQueries() = runTest {
        val args = SavedStateHandle(mapOf(
            FAVORITE_SEARCH_TAB to FavoriteTab.CONTENT.name,
            FAVORITE_FOLDER_FID_ARG to 1301L
        ))
        val requests = mutableListOf<Pair<String, Int>>()
        val vm = FavoriteSearchViewModel(args, MutableStateFlow(1L), 1L) { target, query, page ->
            assertEquals(FavoriteSearchTarget(1301L, allFolders = false), target)
            requests.add(query to page)
            if (requests.size == 2) error("重试")
            FavoriteSearchPage(listOf(item(page.toLong())), page == 1)
        }
        vm.updateInput("旅行")
        vm.submit { error("详情搜索不应请求收藏夹列表") }
        runCurrent()
        assertEquals(listOf(item(1)), vm.uiState.value.items)
        vm.loadMore()
        runCurrent()
        assertEquals("重试", vm.uiState.value.error)
        vm.loadMore()
        runCurrent()
        assertEquals(listOf(item(1), item(2)), vm.uiState.value.items)
        vm.updateInput("新词")
        vm.submit { error("详情搜索不应请求收藏夹列表") }
        runCurrent()
        assertEquals(listOf("旅行" to 1, "旅行" to 2, "旅行" to 2, "新词" to 1), requests)
        assertEquals(listOf(item(1)), vm.uiState.value.items)
    }

    @Test
    fun folderSearchStaysInFoldersAfterClearingAndResubmitting() = runTest {
        val args = SavedStateHandle(mapOf(FAVORITE_SEARCH_TAB to FavoriteTab.FOLDER.name))
        val vm = FavoriteSearchViewModel(args, MutableStateFlow(1L), 1L) { _, _, _ ->
            error("收藏夹搜索不应请求收藏内容")
        }
        vm.updateInput(" kot ")
        vm.submit { folders }
        runCurrent()
        assertEquals(listOf(folder), vm.uiState.value.folders)
        vm.updateInput("")
        assertEquals(FavoriteSearchState(), vm.uiState.value)
        vm.updateInput("旅行")
        vm.submit { folders }
        runCurrent()
        assertEquals(listOf(folders.last()), vm.uiState.value.folders)
        assertTrue(vm.uiState.value.items.isEmpty())
    }

    @Test
    fun folderLookupCanRetryAfterFailure() = runTest {
        val args = SavedStateHandle(mapOf(FAVORITE_SEARCH_TAB to FavoriteTab.FOLDER.name))
        val vm = FavoriteSearchViewModel(
            args, MutableStateFlow(1L), 1L
        ) { _, _, _ -> error("不应搜索内容") }
        vm.updateInput("旅行")
        vm.submit { error("加载失败") }
        runCurrent()
        assertEquals("加载失败", vm.uiState.value.error)
        vm.submit { folders }
        runCurrent()
        assertEquals(listOf(folders.last()), vm.uiState.value.folders)
        vm.updateInput("不存在")
        vm.submit { folders }
        runCurrent()
        assertEquals(null, vm.uiState.value.error)
        assertTrue(vm.uiState.value.folders.isEmpty())
    }

    @Test
    fun editedFolderIsMatchedAgainstCurrentAndFutureQueries() = runTest {
        val args = SavedStateHandle(mapOf(FAVORITE_SEARCH_TAB to FavoriteTab.FOLDER.name))
        val vm = FavoriteSearchViewModel(args, MutableStateFlow(1L), 1L) { _, _, _ ->
            error("收藏夹搜索不应请求收藏内容")
        }
        vm.updateInput("kot")
        vm.submit { folders }
        runCurrent()
        assertEquals(listOf(folder), vm.uiState.value.folders)
        val renamed = folder.copy(title = "编程", cover = "https://example.org/new.jpg")
        vm.syncFolders(listOf(renamed))
        assertTrue(vm.uiState.value.folders.isEmpty())
        vm.updateInput("编程")
        vm.submit { listOf(renamed) }
        runCurrent()
        assertEquals(listOf(renamed), vm.uiState.value.folders)
    }

    @Test
    fun deletionRemovesFolderFromCurrentResultsAndCachedSearches() = runTest {
        val args = SavedStateHandle(mapOf(FAVORITE_SEARCH_TAB to FavoriteTab.FOLDER.name))
        val vm = FavoriteSearchViewModel(args, MutableStateFlow(1L), 1L) { _, _, _ ->
            error("收藏夹搜索不应请求收藏内容")
        }
        vm.updateInput("kot")
        vm.submit { folders }
        runCurrent()
        assertEquals(listOf(folder), vm.uiState.value.folders)
        val remaining = folders.drop(1)
        vm.syncFolders(remaining)
        assertTrue(vm.uiState.value.folders.isEmpty())
        vm.submit { remaining }
        runCurrent()
        assertTrue(vm.uiState.value.folders.isEmpty())
        vm.updateInput("旅行")
        vm.submit { remaining }
        runCurrent()
        assertEquals(listOf(folders.last()), vm.uiState.value.folders)
    }

    @Test
    fun paginationRetriesSamePageAndStopsOnDuplicates() = runTest {
        val pages = mutableListOf<Int>()
        val vm = FavoriteSearchViewModel(SavedStateHandle(), MutableStateFlow(1L), 1L) { _, _, page ->
            pages += page
            if (pages.size == 2) error("请求失败")
            FavoriteSearchPage(if (page == 1) listOf(item(1)) else listOf(item(1), item(2)), true)
        }
        vm.updateInput("词")
        vm.submit { folders }
        runCurrent()
        vm.loadMore()
        vm.loadMore()
        runCurrent()
        assertEquals("请求失败", vm.uiState.value.error)
        assertEquals(listOf(item(1)), vm.uiState.value.items)
        vm.loadMore()
        runCurrent()
        vm.loadMore()
        runCurrent()
        assertEquals(listOf(1, 2, 2, 3), pages)
        assertEquals(listOf(item(1), item(2)), vm.uiState.value.items)
        assertFalse(vm.uiState.value.hasMore)
    }

    @Test
    fun lateResponseCannotOverwriteNewQueryOrRestoreClearedResults() = runTest {
        val old = CompletableDeferred<FavoriteSearchPage>()
        val vm = FavoriteSearchViewModel(SavedStateHandle(), MutableStateFlow(1L), 1L) { _, query, _ ->
            if (query == "旧") withContext(NonCancellable) { old.await() }
            else FavoriteSearchPage(listOf(item(2)), false)
        }
        vm.updateInput("旧")
        vm.submit { folders }
        runCurrent()
        vm.updateInput("新")
        vm.submit { folders }
        runCurrent()
        old.complete(FavoriteSearchPage(listOf(item(1)), true))
        runCurrent()
        assertEquals(listOf(item(2)), vm.uiState.value.items)
        vm.updateInput("")
        assertEquals(FavoriteSearchState(), vm.uiState.value)
    }

    @Test
    fun blankQueryAndAccountSwitchNeverSendSearch() = runTest {
        val sessions = MutableStateFlow(1L)
        var calls = 0
        val vm = FavoriteSearchViewModel(SavedStateHandle(), sessions, 1L) { _, _, _ ->
            error("不应发出请求")
        }
        vm.updateInput("   ")
        vm.submit { calls++; folders }
        runCurrent()
        sessions.value = 2L
        runCurrent()
        vm.updateInput("词")
        vm.submit { calls++; folders }
        runCurrent()
        assertEquals(0, calls)
        assertTrue(vm.uiState.value.invalidated)
    }

    private fun item(id: Long) = FavoriteContentItem(
        key = "2:$id", oid = id, otype = 2, title = "标题$id", cover = null,
        ownerName = null, viewText = null, danmakuText = null, playbackDesc = null,
        typeDesc = null, isInvalid = false, target = null
    )
}
