package com.dhs0319.bills.feature.favorite.folderdetail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.auth.accountScope
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.favorite.FavoriteFolderInfo
import com.dhs0319.bills.core.favorite.FavoriteRepository
import com.dhs0319.bills.core.model.FavoriteContentItem
import com.dhs0319.bills.core.model.FavoriteFolderContentPage
import com.dhs0319.bills.feature.favorite.FavoritePages
import com.dhs0319.bills.feature.favorite.navigation.FAVORITE_FOLDER_COUNT_ARG
import com.dhs0319.bills.feature.favorite.navigation.FAVORITE_FOLDER_CREATED_AT_ARG
import com.dhs0319.bills.feature.favorite.navigation.FAVORITE_FOLDER_FID_ARG
import com.dhs0319.bills.feature.favorite.navigation.FAVORITE_FOLDER_PUBLIC_ARG
import com.dhs0319.bills.feature.favorite.navigation.FAVORITE_FOLDER_TITLE_ARG
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@HiltViewModel
class FavoriteFolderDetailViewModel internal constructor(
    private val savedStateHandle: SavedStateHandle,
    sessions: Flow<Long>,
    mid: Long,
    private val fetchPage: suspend (Long, Int) -> FavoriteFolderContentPage,
    private val fetchInfo: suspend (Long) -> FavoriteFolderInfo,
    private val remove: suspend (FavoriteContentItem, Long) -> Unit,
    private val delete: suspend (Long, Long) -> Unit
) : ViewModel() {
    @Inject constructor(
        repo: FavoriteRepository,
        authRepo: AuthRepository,
        savedStateHandle: SavedStateHandle
    ) : this(
        savedStateHandle, authRepo.sessionMids, authRepo.currentMidFlow.value,
        repo::fetchFavoriteFolderContents, repo::fetchFolderInfo, repo::removeFromFavoriteFolder, repo::deleteFolder
    )

    private val fid = savedStateHandle.get<Long>(FAVORITE_FOLDER_FID_ARG) ?: 0L

    private val _uiState = MutableStateFlow(
        FavoriteFolderDetailUiState(
            title = savedStateHandle.get<String>(FAVORITE_FOLDER_TITLE_ARG)
                ?.takeIf { it.isNotBlank() } ?: "收藏夹",
            totalCount = savedStateHandle.get<Int>(FAVORITE_FOLDER_COUNT_ARG) ?: 0,
            isPublic = savedStateHandle.get<String>(FAVORITE_FOLDER_PUBLIC_ARG)?.toBooleanStrictOrNull(),
            createdAtSec = savedStateHandle.get<Long>(FAVORITE_FOLDER_CREATED_AT_ARG) ?: 0L,
            isLoading = true
        )
    )
    val uiState: StateFlow<FavoriteFolderDetailUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var infoJob: Job? = null
    private var prefetchedInfo: FavoriteFolderInfo? = null
    private val deletingItems = mutableSetOf<String>()
    private val pages = FavoritePages()
    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val ownerMid = savedStateHandle.get<Long>("ownerMid")
        ?: mid.also { savedStateHandle["ownerMid"] = it }
    private val work = viewModelScope.accountScope(sessions, ownerMid) {
        _uiState.value = FavoriteFolderDetailUiState(invalidated = true)
        _actionMessage.value = null
        prefetchedInfo = null
        pages.clear()
        deletingItems.clear()
    }

    init {
        if (work.isActive) loadInitial()
    }

    private fun loadInitial() {
        if (fid > 0L) {
            loadPage(reset = true, refreshing = false)
            if (_uiState.value.isPublic == null) ensureFolderInfo()
        } else {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = "收藏夹不存在"
                )
            }
        }
    }

    fun ensureFolderInfo() {
        if (!work.isActive || fid <= 0L || _uiState.value.isDefault != null || infoJob?.isActive == true) return
        infoJob = work.launch {
            try {
                val info = fetchInfo(fid)
                ensureActive()
                prefetchedInfo = info
                updateInfo(info)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                Logger.e(TAG, e) { "读取收藏夹信息失败" }
            }
        }
    }

    // 菜单与首次编辑共用一次请求，资料只交接一次，重新进入编辑页时重新读取。
    internal suspend fun infoForEdit(id: Long): FavoriteFolderInfo {
        check(id == fid && fid > 0L) { "收藏夹信息不匹配" }
        infoJob?.join()
        check(work.isActive && !_uiState.value.deleted) { "收藏夹已失效" }
        prefetchedInfo?.let {
            prefetchedInfo = null
            return it
        }
        val info = fetchInfo(fid)
        currentCoroutineContext().ensureActive()
        check(work.isActive) { "账号已切换" }
        updateInfo(info)
        return info
    }

    private fun updateInfo(info: FavoriteFolderInfo) {
        savedStateHandle[FAVORITE_FOLDER_TITLE_ARG] = info.title
        savedStateHandle[FAVORITE_FOLDER_PUBLIC_ARG] = info.isPublic.toString()
        _uiState.update { it.copy(title = info.title, isPublic = info.isPublic, isDefault = info.isDefault) }
    }

    fun deleteFolder() {
        val state = _uiState.value
        if (!work.isActive || state.isDefault != false || state.deleting || state.deleted) return
        _uiState.update { it.copy(deleting = true) }
        work.launch {
            try {
                delete(fid, ownerMid)
                ensureActive()
                loadJob?.cancel()
                _uiState.update { it.copy(deleting = false, deleted = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                _uiState.update { it.copy(deleting = false) }
                _actionMessage.value = e.message?.takeIf(String::isNotBlank) ?: "删除收藏夹失败"
            }
        }
    }

    fun onFolderEdited(info: FavoriteFolderInfo) {
        if (!work.isActive) return
        infoJob?.cancel()
        prefetchedInfo = null
        updateInfo(info)
        _actionMessage.value = "收藏夹已更新"
    }

    fun refresh() {
        infoJob?.cancel()
        prefetchedInfo = null
        if (_uiState.value.isPublic == null) ensureFolderInfo()
        pages.beginRefresh()
        loadJob?.cancel()
        loadPage(reset = true, refreshing = true)
    }

    fun loadMore() {
        if (!_uiState.value.canLoadMore) return
        loadPage(reset = false, refreshing = false)
    }

    fun removeItem(item: FavoriteContentItem) {
        if (!work.isActive || item.oid <= 0L || !deletingItems.add(item.key)) return
        work.launch {
            try {
                remove(item, fid)
                ensureActive()
                val removed = pages.remove(item.key)
                _uiState.update { state ->
                    state.copy(
                        items = pages.snapshot,
                        totalCount = if (removed) (state.totalCount - 1).coerceAtLeast(0) else state.totalCount
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                Logger.e(TAG, e) { "取消收藏失败 fid=$fid" }
                _actionMessage.value = e.message?.takeIf(String::isNotBlank) ?: "取消收藏失败"
            } finally {
                deletingItems.remove(item.key)
            }
        }
    }

    fun consumeActionMessage() {
        _actionMessage.value = null
    }

    private fun loadPage(
        reset: Boolean,
        refreshing: Boolean
    ) {
        if (!work.isActive || fid <= 0L || loadJob?.isActive == true) return
        val reqPage = if (reset) 1 else _uiState.value.page + 1
        loadJob = work.launch {
            _uiState.update {
                it.copy(
                    isLoading = !refreshing && reset && it.items.isEmpty(),
                    isRefreshing = refreshing,
                    isLoadingMore = !reset,
                    errorMessage = null,
                    errorOnLoadMore = false
                )
            }
            runCatching {
                fetchPage(fid, reqPage)
            }.onSuccess { page ->
                ensureActive()
                val added = pages.accept(page.items, reset)
                _uiState.update {
                    it.copy(
                        items = pages.snapshot,
                        page = reqPage,
                        totalCount = if (pages.hasRemovals) {
                            minOf(page.totalCount, it.totalCount)
                        } else {
                            page.totalCount
                        },
                        hasInvalid = page.hasInvalid,
                        hasMore = page.hasMore && added,
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        errorMessage = null,
                        errorOnLoadMore = false
                    )
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                ensureActive()
                Logger.e(TAG, e) { "加载收藏夹内容失败 fid=$fid page=$reqPage" }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        errorMessage = e.message ?: "加载收藏夹失败",
                        errorOnLoadMore = !reset
                    )
                }
            }
        }
    }

    private companion object {
        const val TAG = "FavoriteFolderDetailVm"
    }
}
