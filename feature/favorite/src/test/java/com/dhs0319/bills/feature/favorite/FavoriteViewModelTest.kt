package com.dhs0319.bills.feature.favorite

import com.dhs0319.bills.core.favorite.FavoriteFolderInfo
import com.dhs0319.bills.core.model.FavoriteContentCursor
import com.dhs0319.bills.core.model.FavoriteContentPage
import com.dhs0319.bills.core.model.FavoriteFolder
import com.dhs0319.bills.core.model.FavoritePage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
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
class FavoriteViewModelTest {
    private val folder = FavoriteFolder(1201L, "旅行", null, true, 0, 0, false)
    private val page = FavoritePage(listOf(folder, folder.copy(fid = 1301L)))
    private var contentCalls = 0

    private fun favorites(
        sessions: MutableStateFlow<Long> = MutableStateFlow(1L),
        fetch: suspend () -> FavoritePage
    ) = FavoriteViewModel(
        sessions, 1L, fetch,
        fetchContent = {
            contentCalls++
            FavoriteContentPage(emptyList(), FavoriteContentCursor(), false)
        },
        fetchPreviews = { emptyList() },
        remove = { error("不应逐条取消收藏") }
    )

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun creationFromVideoDefersLoadingUntilFoldersAreNeeded() = runTest {
        var calls = 0
        val vm = favorites { calls++; page }
        runCurrent()
        vm.onFolderCreated()
        runCurrent()
        assertEquals(0, calls)
        assertSame(page.folders, vm.foldersForSearch())
        vm.onFolderCreated()
        vm.onFolderCreated()
        runCurrent()
        assertEquals(1, calls)
        assertEquals(null, vm.loadedFolders())
        vm.selectTab(FavoriteTab.FOLDER)
        runCurrent()
        assertSame(page.folders, vm.foldersForSearch())
        assertEquals(2, calls)
        assertEquals(1, contentCalls)
    }

    @Test
    fun creationOnFolderTabStillRefreshesImmediately() = runTest {
        var calls = 0
        val vm = favorites { calls++; page }
        runCurrent()
        vm.selectTab(FavoriteTab.FOLDER)
        runCurrent()
        vm.onFolderCreated()
        runCurrent()
        assertEquals(2, calls)
        assertEquals("收藏夹已创建", vm.actionMessage.value)
    }

    @Test
    fun searchJoinsFolderLoadAndCancellingOneWaiterKeepsItRunning() = runTest {
        val pending = CompletableDeferred<FavoritePage>()
        var calls = 0
        val vm = favorites { calls++; pending.await() }
        runCurrent()
        vm.selectTab(FavoriteTab.FOLDER)
        val first = async { vm.foldersForSearch() }
        val second = async { vm.foldersForSearch() }
        runCurrent()
        first.cancel()
        pending.complete(page)
        assertSame(page.folders, second.await())
        assertSame(page.folders, vm.foldersForSearch())
        assertEquals(1, calls)
    }

    @Test
    fun accountSwitchCancelsSearchWaitingOnOldList() = runTest {
        val sessions = MutableStateFlow(1L)
        val pending = CompletableDeferred<FavoritePage>()
        val vm = favorites(sessions) { pending.await() }
        runCurrent()
        val search = async { vm.foldersForSearch() }
        runCurrent()
        sessions.value = 2L
        runCurrent()
        pending.complete(page)
        runCurrent()
        assertTrue(search.isCancelled)
        assertEquals(null, vm.loadedFolders())
    }

    @Test
    fun searchFirstThenEditAndDeleteShareTheListWithoutReloading() = runTest {
        var calls = 0
        val vm = favorites { calls++; page }
        runCurrent()
        assertSame(page.folders, vm.foldersForSearch())
        vm.selectTab(FavoriteTab.FOLDER)
        vm.onFolderEdited(folder.fid, FavoriteFolderInfo(title = "新名称"))
        assertEquals("新名称", vm.foldersForSearch().first().title)
        vm.onFolderDeleted(folder.fid, hadItems = false)
        assertEquals(listOf(page.folders.last()), vm.foldersForSearch())
        vm.selectTab(FavoriteTab.CONTENT)
        runCurrent()
        assertEquals(1, calls)
        assertEquals(1, contentCalls)
    }

    @Test
    fun multipleNonEmptyDeletionsOnlyReloadContentWhenTabIsOpened() = runTest {
        val vm = favorites { page }
        runCurrent()
        vm.selectTab(FavoriteTab.FOLDER)
        runCurrent()
        page.folders.forEach { vm.onFolderDeleted(it.fid, hadItems = true) }
        runCurrent()
        assertEquals(1, contentCalls)
        assertFalse(vm.uiState.value.content.hasLoaded)
        vm.selectTab(FavoriteTab.CONTENT)
        runCurrent()
        assertEquals(2, contentCalls)
    }
}
