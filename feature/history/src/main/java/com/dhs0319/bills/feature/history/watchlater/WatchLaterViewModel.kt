package com.dhs0319.bills.feature.history.watchlater

import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.history.WatchLaterRepository
import com.dhs0319.bills.core.model.WatchLaterCursor
import com.dhs0319.bills.core.model.WatchLaterItem
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class WatchLaterKey(
    val tab: WatchLaterTab = WatchLaterTab.UNFINISHED,
    val asc: Boolean = false
)

internal data class WatchLaterPageSnapshot(
    val page: WatchLaterPage,
    val hasPlayableVideo: Boolean
)

internal data class WatchLaterPageState(
    val snapshot: WatchLaterPageSnapshot? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val errorOnLoadMore: Boolean = false
) {
    val page get() = snapshot?.page
    val items get() = page?.items.orEmpty()
    val hasMore get() = page?.hasMore == true
    val canRefresh get() = !isLoading && !isLoadingMore
    val canLoadMore get() = canRefresh && hasMore
}

internal data class WatchLaterUiState(
    val key: WatchLaterKey = WatchLaterKey(),
    val pages: Map<WatchLaterKey, WatchLaterPageState> = emptyMap(),
    val isLoggedIn: Boolean = false
) {
    val current get() = pages[key]
    val playablePage get() = current?.snapshot?.takeIf { it.hasPlayableVideo }?.page

    fun withPage(key: WatchLaterKey, page: WatchLaterPageState) = copy(pages = pages + (key to page))
}

@HiltViewModel
class WatchLaterViewModel internal constructor(
    currentMid: StateFlow<Long>,
    private val fetchPage: suspend (WatchLaterTab, Boolean, WatchLaterCursor) -> WatchLaterPage,
    private val removeVideo: suspend (Long) -> Unit,
    cachedFirstPage: (Long) -> WatchLaterPage? = { null },
    sessionMids: Flow<Long> = currentMid
) : ViewModel() {
    @Inject constructor(repo: WatchLaterRepository, authRepo: AuthRepository) : this(
        authRepo.currentMidFlow, repo::fetchPage, repo::removeVideo, repo::cachedFirstPage, authRepo.sessionMids
    )

    private val _uiState = MutableStateFlow(WatchLaterUiState(isLoggedIn = currentMid.value > 0L))
    internal val uiState = _uiState.asStateFlow()
    private val buffers = mutableMapOf<WatchLaterKey, WatchLaterPages>()
    private val deletingItems = mutableSetOf<Long>()
    private val removedItems = mutableMapOf<Long, Long>()
    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage = _actionMessage.asStateFlow()
    private val loads = mutableMapOf<WatchLaterKey, Job>()
    private var authVersion = 0L

    init {
        viewModelScope.launch {
            sessionMids.collect { mid ->
                authVersion++
                cancelLoads()
                buffers.clear()
                deletingItems.clear()
                removedItems.clear()
                _actionMessage.value = null
                val state = WatchLaterUiState(key = _uiState.value.key, isLoggedIn = mid > 0L)
                val cached = if (authVersion == 1L && state.isLoggedIn) cachedFirstPage(mid) else null
                when {
                    !state.isLoggedIn -> _uiState.value = state
                    cached != null -> publish(state, state.key, cached, append = false)
                    else -> load(state, state.key)
                }
            }
        }
    }

    fun prepareTab(tab: WatchLaterTab) {
        val state = _uiState.value
        val key = state.key.copy(tab = tab)
        if (state.isLoggedIn && key !in state.pages) load(state, key)
    }

    fun selectTab(tab: WatchLaterTab) {
        val state = _uiState.value
        if (tab != state.key.tab) select(state.copy(key = state.key.copy(tab = tab)))
    }

    fun selectSort(asc: Boolean) {
        val state = _uiState.value
        if (!state.isLoggedIn || asc == state.key.asc) return
        cancelLoads()
        // 排序切换保留已完成的数据和游标，清掉被取消的加载标记。
        val pages = state.pages.filterValues { it.snapshot != null }.mapValues { (_, page) ->
            if (page.canRefresh) page else WatchLaterPageState(page.snapshot)
        }
        select(state.copy(key = state.key.copy(asc = asc), pages = pages))
    }

    private fun cancelLoads() {
        loads.values.forEach { it.cancel() }
        loads.clear()
    }

    private fun select(state: WatchLaterUiState) {
        if (state.isLoggedIn && state.current == null) load(state, state.key)
        else _uiState.value = state
    }

    fun refresh() {
        val state = _uiState.value
        if (state.isLoggedIn && state.current?.canRefresh == true) load(state, state.key)
    }

    fun loadMore(tab: WatchLaterTab) {
        val state = _uiState.value
        if (state.key.tab == tab && state.current?.canLoadMore == true) load(state, state.key, append = true)
    }

    private fun load(state: WatchLaterUiState, key: WatchLaterKey, append: Boolean = false) {
        val previous = state.pages[key]
        val cursor = if (append) checkNotNull(previous?.page).cursor else WatchLaterCursor()
        val loading = WatchLaterPageState(previous?.snapshot, isLoading = !append, isLoadingMore = append)
        _uiState.value = state.withPage(key, loading)
        loads[key] = viewModelScope.launch {
            try {
                val page = fetchPage(key.tab, key.asc, cursor)
                currentCoroutineContext().ensureActive()
                // 切页、删除和另一个标签的请求可能已经更新了状态。
                publish(_uiState.value, key, page, append)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Logger.e(TAG, e) { "加载稍后再看失败" }
                val current = _uiState.value
                val failed = WatchLaterPageState(
                    snapshot = current.pages[key]?.snapshot,
                    errorMessage = e.message ?: "加载稍后再看失败",
                    errorOnLoadMore = append
                )
                _uiState.value = current.withPage(key, failed)
            }
        }
    }

    private fun publish(state: WatchLaterUiState, key: WatchLaterKey, page: WatchLaterPage, append: Boolean) {
        val buffer = if (append) buffers.getValue(key) else WatchLaterPages()
        val snapshot = buffer.accept(page, removedItems)
        if (!append) buffers[key] = buffer
        _uiState.value = state.withPage(key, WatchLaterPageState(snapshot))
    }

    fun removeItem(item: WatchLaterItem) {
        if (!_uiState.value.isLoggedIn) return
        val aid = item.aid
        if (aid <= 0L || !deletingItems.add(aid)) return
        val version = authVersion
        viewModelScope.launch {
            try {
                removeVideo(aid)
                if (version != authVersion) return@launch
                val removedAt = maxOf(removedItems[aid] ?: Long.MIN_VALUE, item.addedAtSec)
                removedItems[aid] = removedAt
                val state = _uiState.value
                val pages = state.pages.mapValues { (key, page) ->
                    val snapshot = page.snapshot ?: return@mapValues page
                    val updated = buffers.getValue(key).remove(snapshot, aid, removedAt)
                    if (updated === snapshot) page else page.copy(snapshot = updated)
                }
                _uiState.value = state.copy(pages = pages)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (version != authVersion) return@launch
                Logger.e(TAG, e) { "移出稍后再看失败" }
                _actionMessage.value = e.message?.takeIf(String::isNotBlank) ?: "移出稍后再看失败"
            } finally {
                if (version == authVersion) deletingItems.remove(aid)
            }
        }
    }

    fun consumeActionMessage() {
        _actionMessage.value = null
    }

    private companion object {
        const val TAG = "WatchLaterViewModel"
    }
}

// One buffer per tab and order. Published snapshots share unchanged entries across appends.
private class WatchLaterPages {
    private val items = mutableStateListOf<WatchLaterItem>()
    private val keys = HashSet<String>()
    private val cursors = hashSetOf(WatchLaterCursor())
    private var playableCount = 0

    fun accept(page: WatchLaterPage, removed: Map<Long, Long>): WatchLaterPageSnapshot {
        val fresh = page.items.filter { item ->
            val removedAt = removed[item.aid]
            if (removedAt != null && item.addedAtSec <= removedAt) return@filter false
            if (!keys.add(item.key)) return@filter false
            if (item.isOpenable) playableCount++
            true
        }
        if (fresh.isNotEmpty()) items.addAll(fresh)
        val hasMore = page.hasMore && page.items.isNotEmpty() && cursors.add(page.cursor)
        return WatchLaterPageSnapshot(page.copy(items = items.toList(), hasMore = hasMore), playableCount > 0)
    }

    fun remove(snapshot: WatchLaterPageSnapshot, aid: Long, removedAt: Long): WatchLaterPageSnapshot {
        val changed = items.removeAll { item ->
            if (item.aid != aid || item.addedAtSec > removedAt) return@removeAll false
            if (item.isOpenable) playableCount--
            keys.remove(item.key)
        }
        if (!changed) return snapshot
        return WatchLaterPageSnapshot(snapshot.page.copy(items = items.toList()), playableCount > 0)
    }
}
