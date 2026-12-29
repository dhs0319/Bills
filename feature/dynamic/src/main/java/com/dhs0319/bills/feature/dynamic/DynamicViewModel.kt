package com.dhs0319.bills.feature.dynamic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.dynamic.DynamicRepository
import com.dhs0319.bills.core.history.WatchLaterRepository
import com.dhs0319.bills.core.model.DynamicRefresh
import com.dhs0319.bills.core.model.DynamicUpItem
import com.dhs0319.bills.core.model.DynamicUpList
import com.dhs0319.bills.core.space.SpaceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class DynamicViewModel @Inject constructor(
    private val authRepo: AuthRepository,
    private val repo: DynamicRepository,
    private val watchLaterRepo: WatchLaterRepository,
    private val spaceRepo: SpaceRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(DynamicUiState(currentMid = authRepo.currentMidFlow.value))
    val uiState: StateFlow<DynamicUiState> = _uiState.asStateFlow()
    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()
    private val addingToWatchLater = mutableSetOf<Long>()
    private val unfollowingMids = mutableSetOf<Long>()
    private val visitedUpMids = mutableSetOf<Long>()
    private val pendingUpVisits = mutableMapOf<Long, PendingUpVisit>()
    private var pages: DynamicPages? = null
    private var feedJob: Job? = null
    private var needsUpListRefresh = false
    private var upListRefreshJob: Job? = null
    private var upListRequestId = 0L
    private var authVersion = 0L

    init {
        viewModelScope.launch {
            authRepo.sessionMids.collect { mid ->
                authVersion += 1L
                _actionMessage.value = null
                feedJob?.cancel()
                pages = if (mid > 0L) DynamicPages(repo::fetchAll) else null
                needsUpListRefresh = false
                upListRefreshJob?.cancel()
                pendingUpVisits.values.forEach { it.job?.cancel() }
                pendingUpVisits.clear()
                visitedUpMids.clear()
                _uiState.value = DynamicUiState(currentMid = mid)
                if (mid > 0L) refresh()
            }
        }
    }

    fun visitUp(mid: Long) {
        val state = _uiState.value
        if (!state.isLoggedIn) return
        val upList = state.upList ?: return
        val index = upList.items.indexOfFirst { it.uid == mid && it.hasUpdate }
        if (index < 0) return
        val item = upList.items[index]
        upListRequestId++
        needsUpListRefresh = true
        visitedUpMids.add(mid)
        val updated = upList.items.toMutableList()
        updated[index] = item.copy(hasUpdate = false)
        _uiState.value = state.copy(upList = upList.copy(items = updated))
        val visit = PendingUpVisit(item, upList.footprint)
        pendingUpVisits[mid] = visit
        syncUpVisit(visit, authVersion)
    }

    fun refreshVisitedUps() {
        val state = _uiState.value
        if (!state.isLoggedIn || state.loading == DynamicRefresh.NEW || upListRefreshJob?.isActive == true ||
            (!needsUpListRefresh && pendingUpVisits.isEmpty())
        ) return
        val version = authVersion
        val visits = pendingUpVisits.values.toList()
        upListRefreshJob = viewModelScope.launch {
            try {
                visits.forEach { visit ->
                    visit.job?.join()
                    if (version != authVersion) return@launch
                    if (pendingUpVisits[visit.item.uid] === visit) {
                        syncUpVisit(visit, version).join()
                    }
                }
                val requestId = ++upListRequestId
                val upList = repo.fetchUpList() ?: return@launch
                if (version != authVersion || requestId != upListRequestId) return@launch
                val updated = upList.withVisitedBadges()
                _uiState.update { it.copy(upList = updated) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, e) { "刷新最近访问角标失败" }
            }
        }
    }

    private fun syncUpVisit(visit: PendingUpVisit, version: Long): Job {
        val job = viewModelScope.launch {
            try {
                repo.markUpVisited(visit.item, visit.footprint)
                if (version == authVersion && pendingUpVisits[visit.item.uid] === visit) {
                    pendingUpVisits.remove(visit.item.uid)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, e) { "同步最近访问已读状态失败" }
            }
        }
        visit.job = job
        return job
    }

    private fun DynamicUpList.withVisitedBadges(): DynamicUpList {
        needsUpListRefresh = false
        if (visitedUpMids.isEmpty()) return this
        // 服务端确认已读前维持本地角标，仅在需要覆盖角标时复制一次列表。
        var updated: MutableList<DynamicUpItem>? = null
        items.forEachIndexed { index, item ->
            if (item.uid !in visitedUpMids) return@forEachIndexed
            if (item.hasUpdate) {
                val list = updated ?: items.toMutableList().also { updated = it }
                list[index] = item.copy(hasUpdate = false)
            } else if (item.uid !in pendingUpVisits) {
                visitedUpMids.remove(item.uid)
            }
        }
        return updated?.let { copy(items = it) } ?: this
    }

    fun refresh() = load(DynamicRefresh.NEW)

    fun loadMore() = load(DynamicRefresh.HISTORY)

    fun addToWatchLater(aid: Long) {
        if (aid <= 0L || !_uiState.value.isLoggedIn || !addingToWatchLater.add(aid)) return
        val version = authVersion
        viewModelScope.launch {
            try {
                watchLaterRepo.addVideo(aid)
                if (version == authVersion) _actionMessage.value = "已加入稍后再看"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, e) { "加入稍后再看失败" }
                if (version == authVersion) {
                    _actionMessage.value = e.message?.takeIf(String::isNotBlank) ?: "加入稍后再看失败"
                }
            } finally {
                addingToWatchLater.remove(aid)
            }
        }
    }

    fun unfollow(mid: Long) {
        val state = _uiState.value
        if (!state.isLoggedIn || mid <= 0L || mid == state.currentMid ||
            !unfollowingMids.add(mid)
        ) return
        val version = authVersion
        viewModelScope.launch {
            try {
                spaceRepo.modifyRelation(fid = mid, isFollow = false)
                if (version == authVersion) {
                    _actionMessage.value = "已取消关注"
                    refresh()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, e) { "取消关注失败" }
                if (version == authVersion) {
                    _actionMessage.value = e.message?.takeIf(String::isNotBlank) ?: "取消关注失败"
                }
            } finally {
                unfollowingMids.remove(mid)
            }
        }
    }

    fun consumeActionMessage() {
        _actionMessage.value = null
    }

    private fun load(refresh: DynamicRefresh) {
        val activePages = pages ?: return
        val state = _uiState.value
        val reset = refresh == DynamicRefresh.NEW
        if (state.loading == DynamicRefresh.NEW || (!reset && !state.canLoadMore)) return
        val version = authVersion
        if (reset) {
            feedJob?.cancel()
            upListRefreshJob?.cancel()
            upListRequestId++
        }
        val requestId = upListRequestId
        _uiState.value = state.copy(loading = refresh, errorMessage = null, loadMoreError = null)
        feedJob = viewModelScope.launch {
            try {
                val page = activePages.load(refresh)
                if (version != authVersion) return@launch
                val previousSize = if (reset) 0 else state.items.size
                if (page.hasMore && page.items.size == previousSize) {
                    loadFailed(reset, NO_NEW_ITEMS)
                    return@launch
                }
                val upList = if (requestId == upListRequestId) {
                    page.upList?.withVisitedBadges()
                } else null
                _uiState.update {
                    it.copy(
                        upList = upList ?: it.upList,
                        items = page.items,
                        loading = null,
                        hasMore = page.hasMore
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                if (version != authVersion) return@launch
                Logger.e(TAG, e) { "加载动态失败" }
                loadFailed(reset, e.message ?: if (reset) "加载动态失败" else "加载更多动态失败")
            }
        }
    }

    private fun loadFailed(reset: Boolean, message: String) {
        _uiState.update {
            if (reset) it.copy(loading = null, errorMessage = message)
            else it.copy(loading = null, loadMoreError = message)
        }
    }

    private class PendingUpVisit(
        val item: DynamicUpItem,
        val footprint: String,
        var job: Job? = null
    )

    private companion object {
        const val TAG = "DynamicViewModel"
        const val NO_NEW_ITEMS = "暂未获取到新动态，请点击重试"
    }
}
