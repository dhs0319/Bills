package com.dhs0319.bills.feature.favorite

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.favorite.FavoriteFolderInfo
import com.dhs0319.bills.core.favorite.FavoriteFolderPreview
import com.dhs0319.bills.core.favorite.FavoriteRepository
import com.dhs0319.bills.core.model.FavoriteContentCursor
import com.dhs0319.bills.core.model.FavoriteContentItem
import com.dhs0319.bills.core.model.FavoriteContentPage
import com.dhs0319.bills.core.model.FavoriteFolder
import com.dhs0319.bills.core.model.FavoritePage
import com.dhs0319.bills.feature.favorite.folder.FavoritePreviewCache
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class FavoriteViewModel internal constructor(
    sessions: Flow<Long>,
    mid: Long,
    private val fetchFolders: suspend () -> FavoritePage,
    private val fetchContent: suspend (FavoriteContentCursor) -> FavoriteContentPage,
    fetchPreviews: suspend (Long) -> List<FavoriteFolderPreview>,
    private val remove: suspend (FavoriteContentItem) -> Unit
) : ViewModel() {
    @Inject constructor(repo: FavoriteRepository, auth: AuthRepository) : this(
        auth.sessionMids, auth.currentMidFlow.value, repo::fetchMyFavorites,
        repo::fetchFavoriteContents, repo::fetchFolderPreviews, repo::removeFromFavorites
    )

    private val _uiState = MutableStateFlow(
        FavoriteUiState(isLoggedIn = mid > 0L)
    )
    val uiState: StateFlow<FavoriteUiState> = _uiState.asStateFlow()

    fun observeIsLoggedIn() = uiState
        .map { it.isLoggedIn }
        .distinctUntilChanged()

    fun observeSelectedTab() = uiState
        .map { it.tab }
        .distinctUntilChanged()

    fun observeContentState() = uiState
        .map { it.content }
        .distinctUntilChanged()

    fun observeFolderState() = uiState
        .map { it.folder }
        .distinctUntilChanged()

    internal fun loadedFolders() = uiState.value.folder.takeIf { it.hasLoaded }?.folders

    // 搜索和收藏夹标签共用同一份列表。取消搜索只结束等待，不取消列表请求。
    internal suspend fun foldersForSearch(): List<FavoriteFolder> {
        val state = uiState.value
        check(state.isLoggedIn) { "请先登录" }
        if (state.folder.hasLoaded && state.folder.errorMessage == null && folderJob?.isActive != true) {
            return state.folder.folders
        }
        val version = authVersion
        loadFolders(refreshing = false)
        folderJob?.join()
        if (version != authVersion) throw CancellationException("账号已切换")
        val folder = uiState.value.folder
        check(folder.hasLoaded && folder.errorMessage == null) { folder.errorMessage ?: "加载收藏夹失败" }
        return folder.folders
    }

    private var contentJob: Job? = null
    private var folderJob: Job? = null
    private val deletingContent = mutableSetOf<String>()
    private val pages = FavoritePages()
    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()
    private val previews = FavoritePreviewCache(fetchPreviews, pages::wasRemoved)
    internal val folderPreviews get() = previews.items
    private var authVersion = 0L

    init {
        viewModelScope.launch {
            sessions.collect { mid ->
                authVersion += 1L
                contentJob?.cancel()
                folderJob?.cancel()
                previews.reset()
                deletingContent.clear()
                pages.clear()
                _actionMessage.value = null
                val tab = _uiState.value.tab
                _uiState.value = FavoriteUiState(tab = tab, isLoggedIn = mid > 0L)
                if (mid > 0L) {
                    when (tab) {
                        FavoriteTab.CONTENT -> loadContent(reset = true, refreshing = false)
                        FavoriteTab.FOLDER -> loadFolders(refreshing = false)
                    }
                }
            }
        }
    }

    fun selectTab(tab: FavoriteTab) {
        val state = _uiState.value
        if (state.tab == tab) return
        val shouldLoad = when (tab) {
            FavoriteTab.CONTENT -> !state.content.hasLoaded
            FavoriteTab.FOLDER -> !state.folder.hasLoaded
        }
        _uiState.update { it.copy(tab = tab) }
        if (!state.isLoggedIn || !shouldLoad) return
        when (tab) {
            FavoriteTab.CONTENT -> loadContent(reset = true, refreshing = false)
            FavoriteTab.FOLDER -> loadFolders(refreshing = false)
        }
    }

    fun refresh() {
        if (!_uiState.value.isLoggedIn) return
        when (_uiState.value.tab) {
            FavoriteTab.CONTENT -> refreshContent()
            FavoriteTab.FOLDER -> refreshFolders()
        }
    }

    fun onFolderCreated() {
        val state = _uiState.value
        if (!state.isLoggedIn) return
        // 从全部收藏进入视频后新建，等切到收藏夹或搜索时再获取最新列表。
        if (state.tab == FavoriteTab.CONTENT) {
            folderJob?.cancel()
            _uiState.update { it.copy(folder = FavoriteFolderUiState()) }
            return
        }
        _actionMessage.value = "收藏夹已创建"
        refreshFolders()
    }

    fun onFolderEdited(fid: Long, info: FavoriteFolderInfo) {
        if (!_uiState.value.isLoggedIn) return
        val folders = loadedFolders()
        val index = folders?.indexOfFirst { it.fid == fid } ?: -1
        if (folders == null || index < 0 || folderJob?.isActive == true) {
            refreshFolders()
            return
        }
        val previous = folders[index]
        val updated = previous.copy(title = info.title, cover = info.cover, isPublic = info.isPublic)
        if (previous == updated) return
        val next = folders.toMutableList().apply { set(index, updated) }
        _uiState.update { it.copy(folder = it.folder.copy(folders = next)) }
    }

    fun onFolderDeleted(fid: Long, hadItems: Boolean) {
        val state = _uiState.value
        if (!state.isLoggedIn) return
        previews.removeFolder(fid)
        // 同一内容可能仍在其他收藏夹中，等回到全部收藏再向服务端确认。
        if (hadItems) {
            contentJob?.cancel()
            pages.clear()
        }
        _uiState.update {
            it.copy(
                folder = it.folder.copy(folders = it.folder.folders.filterNot { folder -> folder.fid == fid }),
                content = if (hadItems) FavoriteContentUiState() else it.content
            )
        }
        if (folderJob?.isActive == true) refreshFolders()
        if (hadItems && state.tab == FavoriteTab.CONTENT) loadContent(reset = true, refreshing = false)
    }

    private fun refreshContent() {
        pages.beginRefresh()
        contentJob?.cancel()
        loadContent(reset = true, refreshing = true)
    }

    private fun refreshFolders() {
        folderJob?.cancel()
        loadFolders(refreshing = true)
    }

    fun loadMore() {
        if (!_uiState.value.isLoggedIn) return
        val state = _uiState.value.content
        if (!state.canLoadMore) return
        loadContent(reset = false, refreshing = false)
    }

    fun removeContent(item: FavoriteContentItem) {
        if (!_uiState.value.isLoggedIn) return
        if (item.oid <= 0L || !deletingContent.add(item.key)) return
        val version = authVersion
        viewModelScope.launch {
            try {
                remove(item)
                if (version != authVersion) return@launch
                pages.remove(item.key)
                previews.remove(item.key)
                _uiState.update { state ->
                    state.copy(content = state.content.copy(items = pages.snapshot))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (version != authVersion) return@launch
                Logger.e(TAG, e) { "取消收藏失败" }
                _actionMessage.value = e.message?.takeIf(String::isNotBlank) ?: "取消收藏失败"
            } finally {
                if (version == authVersion) deletingContent.remove(item.key)
            }
        }
    }

    fun consumeActionMessage() {
        _actionMessage.value = null
    }

    internal suspend fun loadFolderPreview(fid: Long, generation: Int) {
        val state = uiState.value
        if (!state.isLoggedIn || state.tab != FavoriteTab.FOLDER || state.folder.isRefreshing) return
        previews.load(fid, generation)
    }

    private fun loadFolders(refreshing: Boolean) {
        if (!_uiState.value.isLoggedIn || folderJob?.isActive == true) return
        folderJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    folder = it.folder.copy(
                        isLoading = !refreshing && it.folder.folders.isEmpty(),
                        isRefreshing = refreshing,
                        errorMessage = null
                    )
                )
            }
            runCatching {
                fetchFolders()
            }.onSuccess { page ->
                ensureActive()
                val generation = previews.reset()
                _uiState.update {
                    it.copy(
                        folder = it.folder.copy(
                            folders = page.folders,
                            previewGeneration = generation,
                            hasLoaded = true,
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = null
                        )
                    )
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                ensureActive()
                Logger.e(TAG, e) { "加载收藏夹失败" }
                _uiState.update {
                    it.copy(
                        folder = it.folder.copy(
                            isLoading = false,
                            isRefreshing = false,
                            errorMessage = e.message ?: "加载收藏失败"
                        )
                    )
                }
            }
        }
    }

    private fun loadContent(
        reset: Boolean,
        refreshing: Boolean
    ) {
        if (!_uiState.value.isLoggedIn || contentJob?.isActive == true) return
        val reqCursor = if (reset) FavoriteContentCursor() else _uiState.value.content.cursor
        contentJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    content = it.content.copy(
                        isLoading = !refreshing && reset && it.content.items.isEmpty(),
                        isRefreshing = refreshing,
                        isLoadingMore = !reset,
                        errorMessage = null,
                        errorOnLoadMore = false
                    )
                )
            }
            runCatching {
                fetchContent(reqCursor)
            }.onSuccess { page ->
                ensureActive()
                val added = pages.accept(page.items, reset)
                _uiState.update {
                    it.copy(
                        content = it.content.copy(
                            items = pages.snapshot,
                            hasLoaded = true,
                            cursor = page.cursor,
                            hasMore = page.hasMore && added && reqCursor.canAdvanceTo(page.cursor),
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMore = false,
                            errorMessage = null,
                            errorOnLoadMore = false
                        )
                    )
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                ensureActive()
                Logger.e(TAG, e) { "加载全部收藏失败" }
                _uiState.update {
                    it.copy(
                        content = it.content.copy(
                            isLoading = false,
                            isRefreshing = false,
                            isLoadingMore = false,
                            errorMessage = e.message ?: "加载收藏失败",
                            errorOnLoadMore = !reset
                        )
                    )
                }
            }
        }
    }

    private companion object {
        const val TAG = "FavoriteViewModel"
    }
}
