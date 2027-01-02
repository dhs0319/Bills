package com.dhs0319.bills.feature.favorite.folder

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.auth.accountScope
import com.dhs0319.bills.core.favorite.FavoriteFolderInfo
import com.dhs0319.bills.core.favorite.FavoriteRepository
import com.dhs0319.bills.feature.favorite.navigation.FAVORITE_FOLDER_FID_ARG
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal data class FolderEditorState(
    val form: FavoriteFolderInfo? = null,
    val loading: Boolean = false,
    val submitting: Boolean = false,
    val saved: Boolean = false,
    val invalidated: Boolean = false,
    val error: String? = null
) {
    val editable get() = form != null && !submitting && !saved && !invalidated
    val canSubmit get() = editable && !form?.title.isNullOrBlank()
}

@HiltViewModel
internal class FavoriteFolderEditorViewModel internal constructor(
    savedStateHandle: SavedStateHandle,
    sessions: Flow<Long>,
    mid: Long,
    private val save: suspend (Long?, FavoriteFolderInfo) -> FavoriteFolderInfo
) : ViewModel() {
    @Inject constructor(
        savedStateHandle: SavedStateHandle,
        auth: AuthRepository,
        repo: FavoriteRepository
    ) : this(savedStateHandle, auth.sessionMids, auth.currentMidFlow.value, repo::saveFolder)

    private val mediaId = savedStateHandle.get<Long>(FAVORITE_FOLDER_FID_ARG)
    val editing = mediaId != null
    private val state = MutableStateFlow(FolderEditorState(form = if (editing) null else FavoriteFolderInfo()))
    val uiState = state.asStateFlow()
    private val owner = savedStateHandle.get<Long>("ownerMid")
        ?: mid.also { savedStateHandle["ownerMid"] = it }
    private val work = viewModelScope.accountScope(sessions, owner) {
        state.value = FolderEditorState(invalidated = true)
    }

    fun loadInfo(fetch: suspend (Long) -> FavoriteFolderInfo) {
        val id = mediaId ?: return
        if (!work.isActive || state.value.loading || state.value.form != null) return
        state.value = FolderEditorState(loading = true)
        work.launch {
            try {
                val info = fetch(id)
                ensureActive()
                state.value = FolderEditorState(form = info)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                state.value = FolderEditorState(error = e.message?.takeIf(String::isNotBlank) ?: "请稍后重试")
            }
        }
    }

    fun updateTitle(value: String) = edit { copy(title = value) }
    fun updateIntro(value: String) = edit { copy(intro = value) }
    fun updatePublic(value: Boolean) = edit(allowDefault = true) { copy(isPublic = value) }
    fun updateCover(value: String?) = edit { copy(cover = value) }

    private inline fun edit(allowDefault: Boolean = false, change: FavoriteFolderInfo.() -> FavoriteFolderInfo) {
        val current = state.value
        val form = current.form ?: return
        if (!current.editable || form.isDefault && !allowDefault) return
        state.value = current.copy(form = form.change(), error = null)
    }

    fun submit() {
        val current = state.value
        val form = current.form ?: return
        if (!work.isActive || !current.canSubmit) return
        state.value = current.copy(submitting = true, error = null)
        work.launch {
            try {
                val info = if (form.isDefault) form else form.copy(title = form.title.trim(), intro = form.intro.trim())
                val saved = save(mediaId, info)
                ensureActive()
                state.value = FolderEditorState(form = saved, saved = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                state.value = current.copy(error = e.message?.takeIf(String::isNotBlank) ?: "保存失败，请重试")
            }
        }
    }
}
