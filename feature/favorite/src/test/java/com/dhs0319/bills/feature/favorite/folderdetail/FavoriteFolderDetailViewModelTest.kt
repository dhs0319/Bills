package com.dhs0319.bills.feature.favorite.folderdetail

import androidx.lifecycle.SavedStateHandle
import com.dhs0319.bills.core.favorite.FavoriteFolderInfo
import com.dhs0319.bills.core.model.FavoriteFolderContentPage
import com.dhs0319.bills.feature.favorite.navigation.FAVORITE_FOLDER_FID_ARG
import com.dhs0319.bills.feature.favorite.navigation.FAVORITE_FOLDER_PUBLIC_ARG
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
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
class FavoriteFolderDetailViewModelTest {
    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun detail(
        sessions: MutableStateFlow<Long> = MutableStateFlow(1L),
        visibility: String = "",
        info: suspend (Long) -> FavoriteFolderInfo = { FavoriteFolderInfo(isDefault = false) },
        delete: suspend (Long, Long) -> Unit
    ) = FavoriteFolderDetailViewModel(
        SavedStateHandle(mapOf(FAVORITE_FOLDER_FID_ARG to 1201L, FAVORITE_FOLDER_PUBLIC_ARG to visibility)),
        sessions, 1L,
        fetchPage = { _, _ -> FavoriteFolderContentPage(emptyList(), false, 0, false) },
        fetchInfo = info,
        remove = { _, _ -> error("删除收藏夹不应逐条取消收藏") },
        delete = delete
    )

    @Test
    fun unknownAndDefaultFoldersCannotBeDeleted() = runTest {
        var calls = 0
        val vm = detail(info = { FavoriteFolderInfo(isDefault = true) }) { _, _ -> calls++ }
        vm.deleteFolder()
        runCurrent()
        assertEquals(true, vm.uiState.value.isDefault)
        vm.deleteFolder()
        runCurrent()
        assertEquals(0, calls)
    }

    @Test
    fun menuFetchesMissingFlagsOnceAndPreservesEditedVisibility() = runTest {
        var calls = 0
        val vm = detail(visibility = "true", info = {
            calls++
            FavoriteFolderInfo(isPublic = true, isDefault = false)
        }) { _, _ -> error("打开菜单不应删除收藏夹") }
        runCurrent()
        assertEquals(0, calls)
        vm.ensureFolderInfo()
        vm.ensureFolderInfo()
        runCurrent()
        vm.onFolderEdited(FavoriteFolderInfo(title = "旅行", isPublic = false))
        runCurrent()
        vm.ensureFolderInfo()
        runCurrent()
        assertEquals(1, calls)
        assertEquals(false, vm.uiState.value.isDefault)
        assertEquals(false, vm.uiState.value.isPublic)
    }

    @Test
    fun firstEditAwaitsMenuRequestAndNextEditReadsFreshInfo() = runTest {
        val pending = CompletableDeferred<Unit>()
        var calls = 0
        val vm = detail(visibility = "true", info = {
            calls++
            pending.await()
            FavoriteFolderInfo(title = "旅行$calls", intro = "简介", isPublic = false)
        }) { _, _ -> error("编辑不应删除收藏夹") }
        vm.ensureFolderInfo()
        val edit = async { vm.infoForEdit(1201L) }
        runCurrent()
        assertEquals(1, calls)
        pending.complete(Unit)
        assertEquals("简介", edit.await().intro)
        assertEquals("旅行1", vm.uiState.value.title)
        assertEquals(false, vm.uiState.value.isPublic)
        assertEquals("旅行2", vm.infoForEdit(1201L).title)
        assertEquals(2, calls)
    }

    @Test
    fun refreshInvalidatesUnusedEditPrefill() = runTest {
        var calls = 0
        val vm = detail(info = { FavoriteFolderInfo(title = "第${++calls}次") }) { _, _ -> }
        runCurrent()
        vm.refresh()
        assertEquals("第2次", vm.infoForEdit(1201L).title)
    }

    @Test
    fun deleteWaitsForSuccessAndIgnoresRepeatedTaps() = runTest {
        val pending = CompletableDeferred<Unit>()
        val calls = mutableListOf<Pair<Long, Long>>()
        val vm = detail { id, owner ->
            calls.add(id to owner)
            pending.await()
        }
        runCurrent()
        vm.deleteFolder()
        vm.deleteFolder()
        runCurrent()
        assertTrue(vm.uiState.value.deleting)
        assertFalse(vm.uiState.value.deleted)
        pending.complete(Unit)
        runCurrent()
        vm.deleteFolder()
        runCurrent()
        assertTrue(vm.uiState.value.deleted)
        assertFalse(vm.uiState.value.deleting)
        assertEquals(listOf(1201L to 1L), calls)
    }

    @Test
    fun failedDeleteKeepsDetailAndAllowsRetry() = runTest {
        var calls = 0
        val vm = detail { _, _ -> if (++calls == 1) error("请求失败") }
        runCurrent()
        vm.deleteFolder()
        runCurrent()
        assertEquals("请求失败", vm.actionMessage.value)
        assertFalse(vm.uiState.value.deleting)
        assertFalse(vm.uiState.value.deleted)
        vm.deleteFolder()
        runCurrent()
        assertTrue(vm.uiState.value.deleted)
    }

    @Test
    fun lateSuccessAfterAccountSwitchCannotDeleteFromNewSession() = runTest {
        val sessions = MutableStateFlow(1L)
        val pending = CompletableDeferred<Unit>()
        val vm = detail(sessions) { _, _ -> withContext(NonCancellable) { pending.await() } }
        runCurrent()
        vm.deleteFolder()
        runCurrent()
        sessions.value = 2L
        runCurrent()
        pending.complete(Unit)
        runCurrent()
        assertTrue(vm.uiState.value.invalidated)
        assertFalse(vm.uiState.value.deleted)
    }
}
