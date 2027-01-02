package com.dhs0319.bills.feature.favorite.folder

import androidx.lifecycle.SavedStateHandle
import com.dhs0319.bills.core.favorite.FavoriteFolderInfo
import com.dhs0319.bills.feature.favorite.navigation.FAVORITE_FOLDER_FID_ARG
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FavoriteFolderEditorViewModelTest {
    private val editArgs get() = SavedStateHandle(mapOf(FAVORITE_FOLDER_FID_ARG to 1201L))
    private val original = FavoriteFolderInfo("相册", "旅行", isPublic = false, cover = "https://example.org/a.jpg")

    private fun creator(
        sessions: MutableStateFlow<Long> = MutableStateFlow(1L),
        save: suspend (FavoriteFolderInfo) -> Unit
    ) = FavoriteFolderEditorViewModel(
        SavedStateHandle(), sessions, 1L
    ) { id, info ->
        assertEquals(null, id)
        save(info)
        info
    }

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun requiredTitleAndSingleSubmission() = runTest {
        val pending = CompletableDeferred<Unit>()
        var calls = 0
        val vm = creator { info ->
            calls++
            assertEquals(original.copy(cover = "content://test/cover"), info)
            pending.await()
        }
        assertTrue(vm.uiState.value.form!!.isPublic)
        vm.updateTitle("  ")
        vm.submit()
        runCurrent()
        assertEquals(0, calls)
        vm.updateTitle(" 相册 ")
        vm.updateIntro(" 旅行 ")
        vm.updatePublic(false)
        vm.updateCover("content://test/cover")
        vm.submit()
        vm.submit()
        runCurrent()
        assertEquals(1, calls)
        assertTrue(vm.uiState.value.submitting)
        pending.complete(Unit)
        runCurrent()
        assertTrue(vm.uiState.value.saved)
        assertFalse(vm.uiState.value.canSubmit)
    }

    @Test
    fun failureKeepsDraftAndCanRetryWithoutCover() = runTest {
        var calls = 0
        val vm = creator { info ->
            calls++
            if (info.cover != null) error("读取失败")
        }
        vm.updateTitle("相册")
        vm.updateCover("content://test/cover")
        vm.submit()
        runCurrent()
        assertEquals("相册", vm.uiState.value.form?.title)
        assertEquals("读取失败", vm.uiState.value.error)
        vm.updateCover(null)
        vm.submit()
        runCurrent()
        assertEquals(2, calls)
        assertTrue(vm.uiState.value.saved)
    }

    @Test
    fun changedAccountClearsDraftAndCancelsSubmission() = runTest {
        val sessions = MutableStateFlow(1L)
        val pending = CompletableDeferred<Unit>()
        val vm = creator(sessions) { pending.await() }
        vm.updateTitle("相册")
        vm.submit()
        runCurrent()
        sessions.value = 2L
        runCurrent()
        pending.complete(Unit)
        runCurrent()
        assertEquals(FolderEditorState(invalidated = true), vm.uiState.value)
    }

    @Test
    fun defaultFolderOnlyAllowsChangingPrivacy() = runTest {
        val folder = original.copy(title = "默认收藏夹", isDefault = true)
        val vm = FavoriteFolderEditorViewModel(editArgs, MutableStateFlow(1L), 1L) { id, info ->
            assertEquals(1201L, id)
            assertEquals(folder.copy(isPublic = true), info)
            info
        }
        vm.loadInfo { folder }
        runCurrent()
        vm.updateTitle("新名称")
        vm.updateIntro("")
        vm.updateCover(null)
        vm.updatePublic(true)
        vm.submit()
        runCurrent()
        assertTrue(vm.uiState.value.saved)
    }

    @Test
    fun editPrefillsThenKeepsDraftOnSaveFailure() = runTest {
        var attempts = 0
        val vm = FavoriteFolderEditorViewModel(editArgs, MutableStateFlow(1L), 1L) { id, info ->
            assertEquals(1201L, id)
            assertEquals(FavoriteFolderInfo("新名称", "新简介", true, "content://test/new"), info)
            if (++attempts == 1) error("保存失败")
            info.copy(cover = "https://example.org/new.jpg")
        }
        vm.loadInfo { id ->
            assertEquals(1201L, id)
            original
        }
        assertTrue(vm.uiState.value.loading)
        assertFalse(vm.uiState.value.canSubmit)
        runCurrent()
        assertEquals(original, vm.uiState.value.form)
        vm.updateTitle("  ")
        assertFalse(vm.uiState.value.canSubmit)
        vm.updateTitle(" 新名称 ")
        vm.updateIntro("新简介")
        vm.updatePublic(true)
        vm.updateCover("content://test/new")
        vm.submit()
        runCurrent()
        assertEquals("保存失败", vm.uiState.value.error)
        assertEquals(" 新名称 ", vm.uiState.value.form?.title)
        vm.submit()
        runCurrent()
        assertTrue(vm.uiState.value.saved)
        assertEquals("https://example.org/new.jpg", vm.uiState.value.form?.cover)
    }

    @Test
    fun failedPrefillMustRetryBeforeSaving() = runTest {
        var calls = 0
        val vm = FavoriteFolderEditorViewModel(editArgs, MutableStateFlow(1L), 1L) { _, _ ->
            error("资料未加载时不能保存")
        }
        val fetch: suspend (Long) -> FavoriteFolderInfo = {
            if (++calls == 1) error("读取失败")
            original
        }
        vm.loadInfo(fetch)
        runCurrent()
        vm.updateTitle("不能保存")
        vm.submit()
        runCurrent()
        assertEquals("读取失败", vm.uiState.value.error)
        assertFalse(vm.uiState.value.canSubmit)
        vm.loadInfo(fetch)
        vm.loadInfo(fetch)
        runCurrent()
        assertEquals(2, calls)
        assertEquals(original, vm.uiState.value.form)
    }

    @Test
    fun switchedAccountCannotReceivePendingFolderInfo() = runTest {
        val sessions = MutableStateFlow(1L)
        val pending = CompletableDeferred<FavoriteFolderInfo>()
        val vm = FavoriteFolderEditorViewModel(editArgs, sessions, 1L) { _, info -> info }
        vm.loadInfo { pending.await() }
        runCurrent()
        sessions.value = 2L
        runCurrent()
        pending.complete(original)
        runCurrent()
        assertEquals(FolderEditorState(invalidated = true), vm.uiState.value)
    }
}
