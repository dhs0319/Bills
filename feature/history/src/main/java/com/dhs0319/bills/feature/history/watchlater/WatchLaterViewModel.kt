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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class WatchLaterKey(
    val tab: WatchLaterTab = WatchLaterTab.UNFINISHED,
    val asc: Boolean = false
)

internal data class WatchLaterPageSnapshot(
    val page: WatchLaterPage,
    val hasPlayableVideo: Boolean
)

internal data class WatchLaterUiState(
    val key: WatchLaterKey = WatchLaterKey(),
    val pages: Map<WatchLaterKey, WatchLaterPageSnapshot> = emptyMap(),
    val isLoggedIn: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val errorOnLoadMore: Boolean = false
) {
    private val snapshot = pages[key]
    val page get() = snapshot?.page
    val playablePage get() = snapshot?.takeIf { it.hasPlayableVideo }?.page
    val items get() = page?.items.orEmpty()
    val hasMore get() = page?.hasMore == true
    val canRefresh get() = isLoggedIn && !isLoading && !isLoadingMore
    val canLoadMore get() = canRefresh && hasMore

    fun forKey(next: WatchLaterKey): WatchLaterUiState {
        return WatchLaterUiState(
            key = next,
            pages = pages,
            isLoggedIn = isLoggedIn,
            isLoading = isLoggedIn && next !in pages
        )
    }
}

@HiltViewModel
class WatchLaterViewModel internal constructor(
    currentMid: StateFlow<Long>,
    private val fetchPage: suspend (WatchLaterTab, Boolean, WatchLaterCursor) -> WatchLaterPage,
    private val removeVideo: suspend (Long) -> Unit
) : ViewModel() {
    @Inject constructor(repo: WatchLaterRepository, authRepo: AuthRepository) : this(
        authRepo.currentMidFlow, repo::fetchPage, repo::removeVideo
    )

    private val _uiState = MutableStateFlow(WatchLaterUiState(isLoggedIn = currentMid.value > 0L))
    internal val uiState = _uiState.asStateFlow()
    private val buffers = mutableMapOf<WatchLaterKey, WatchLaterPages>()
    private val deletingItems = mutableSetOf<Long>()
    private val removedItems = mutableMapOf<Long, Long>()
    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage = _actionMessage.asStateFlow()
    private var loadJob: Job? = null
    private var authVersion = 0L

    init {
        viewModelScope.launch {
            currentMid.collect { mid ->
                authVersion++
                loadJob?.cancel()
                buffers.clear()
                deletingItems.clear()
                removedItems.clear()
                _actionMessage.value = null
                val state = WatchLaterUiState(key = _uiState.value.key, isLoggedIn = mid > 0L)
                if (state.isLoggedIn) load(state) else _uiState.value = state
            }
        }
    }

    fun selectTab(tab: WatchLaterTab) {
        select(_uiState.value.key.copy(tab = tab))
    }

    fun selectSort(asc: Boolean) {
        val state = _uiState.value
        if (state.isLoggedIn) select(state.key.copy(asc = asc))
    }

    private fun select(key: WatchLaterKey) {
        val state = _uiState.value
        if (state.key == key) return
        loadJob?.cancel()
        val next = state.forKey(key)
        if (next.isLoading) load(next) else _uiState.value = next
    }

    fun refresh() {
        val state = _uiState.value
        if (state.canRefresh) load(state)
    }

    fun loadMore(tab: WatchLaterTab) {
        val state = _uiState.value
        if (state.key.tab == tab && state.canLoadMore) load(state, append = true)
    }

    private fun load(state: WatchLaterUiState, append: Boolean = false) {
        val key = state.key
        val cursor = if (append) checkNotNull(state.page).cursor else WatchLaterCursor()
        _uiState.value = state.copy(
            isLoading = !append,
            isLoadingMore = append,
            errorMessage = null,
            errorOnLoadMore = false
        )
        loadJob = viewModelScope.launch {
            try {
                val page = fetchPage(key.tab, key.asc, cursor)
                currentCoroutineContext().ensureActive()
                // Deletions may have completed while this page was in flight.
                val current = _uiState.value
                val buffer = if (append) buffers.getValue(key) else WatchLaterPages()
                val updated = buffer.accept(page, removedItems)
                if (!append) buffers[key] = buffer
                _uiState.value = current.copy(
                    pages = current.pages + (key to updated),
                    isLoading = false,
                    isLoadingMore = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Logger.e(TAG, e) { "加载稍后再看失败" }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        errorMessage = e.message ?: "加载稍后再看失败",
                        errorOnLoadMore = append
                    )
                }
            }
        }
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
                val pages = state.pages.mapValues { (key, snapshot) ->
                    buffers.getValue(key).remove(snapshot, aid, removedAt)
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
