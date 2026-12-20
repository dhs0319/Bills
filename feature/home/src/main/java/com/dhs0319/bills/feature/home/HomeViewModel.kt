package com.dhs0319.bills.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.feed.FeedDislikeRepository
import com.dhs0319.bills.core.feed.PageActionTracker
import com.dhs0319.bills.core.feed.FeedInterest
import com.dhs0319.bills.core.feed.FeedRepository
import com.dhs0319.bills.core.settings.AppSettings
import com.dhs0319.bills.core.model.FeedItem
import com.dhs0319.bills.core.model.ThreePointReason
import com.dhs0319.bills.core.search.SearchRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.dhs0319.bills.feature.home.paging.HomePage
import com.dhs0319.bills.feature.home.paging.HomePager
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val feedRepo: FeedRepository,
    private val feedDislikeRepo: FeedDislikeRepository,
    private val appSettings: AppSettings,
    private val pageActionTracker: PageActionTracker,
    authRepo: AuthRepository,
    private val searchRepo: SearchRepository
) : ViewModel() {

    companion object {
        private const val TAG = "HomeViewModel"
    }

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState = _uiState.asStateFlow()

    private data class FeedKey(val page: Int, val interest: FeedInterest? = null)
    private var pendingInterest: FeedInterest? = null

    private val pager = HomePager<FeedItem, FeedKey>(
        scope = viewModelScope,
        initialKey = { FeedKey(0, pendingInterest) },
        itemKey = { it.identityKey },
        loadPage = { key ->
            val feed = feedRepo.fetchFeed(key.page, key.interest)
            HomePage(feed.items, if (feed.hasMore) FeedKey(key.page + 1) else null) {
                if (key.interest != null) {
                    pendingInterest = null
                    viewModelScope.launch { appSettings.markInterestDone() }
                }
                if (key.page != 0 && feed.toast == null) return@HomePage
                _uiState.update {
                    it.copy(
                        interestChoose = feed.interestChoose ?: it.interestChoose,
                        toastMessage = feed.toast ?: it.toastMessage,
                        dislikedReasons = if (key.page == 0) emptyMap() else it.dislikedReasons
                    )
                }
            }
        },
        onStateChanged = { paging -> _uiState.update { it.copy(paging = paging) } },
        onError = { Logger.e(TAG, it) { "加载推荐失败" } },
        // 有新增卡片就交给网格判断是否补页，仅整页被过滤或去重时继续尝试。
        batchSize = 1,
        prependOnRefresh = true
    )

    fun refreshPageAction() {
        pageActionTracker.refresh()
    }

    init {
        viewModelScope.launch {
            try {
                val defaultWord = searchRepo.defaultWord()
                if (defaultWord != null) {
                    _uiState.update { it.copy(searchDefaultWord = defaultWord) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, e) { "搜索推荐词加载失败" }
            }
        }
        viewModelScope.launch {
            authRepo.currentMidFlow.drop(1).collect {
                pendingInterest = null
                pager.reset()
                _uiState.update {
                    HomeUiState(feedGeneration = it.feedGeneration + 1, searchDefaultWord = it.searchDefaultWord)
                }
            }
        }
    }

    fun activate(refreshRequest: Int) = pager.activate(refreshRequest)
    fun refresh() = pager.refresh()
    fun loadMore() = pager.loadMore()
    fun retryLoadMore() = pager.retryLoadMore()

    fun dismissInterest() {
        _uiState.update { it.copy(interestChoose = null) }
    }

    fun submitInterest(interestId: Int, interestResult: String, interestPosIds: String) {
        pendingInterest = FeedInterest(interestId, interestResult, interestPosIds)
        _uiState.update { it.copy(interestChoose = null) }
        pager.refresh(restart = true)
    }

    fun submitDislike(item: FeedItem, reason: ThreePointReason) = updateDislike(item, reason)

    fun cancelDislike(item: FeedItem) = updateDislike(item, null)

    private fun updateDislike(item: FeedItem, reason: ThreePointReason?) {
        val context = item.dislikeContext ?: run {
            _uiState.update { it.copy(toastMessage = "当前卡片暂不支持此操作") }
            return
        }
        val itemKey = item.actionKey
        val generation = _uiState.value.feedGeneration
        viewModelScope.launch {
            try {
                val message = feedDislikeRepo.updateDislike(context, reason)
                if (generation != _uiState.value.feedGeneration) return@launch
                _uiState.update { state ->
                    val reasons = if (reason == null) state.dislikedReasons - itemKey
                        else state.dislikedReasons + (itemKey to reason.name)
                    state.copy(dislikedReasons = reasons, toastMessage = message)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation != _uiState.value.feedGeneration) return@launch
                val failure = if (reason == null) "撤回失败" else "提交失败"
                Logger.e(TAG, e) { "不感兴趣$failure" }
                _uiState.update { it.copy(toastMessage = e.message ?: failure) }
            }
        }
    }

    fun consumeToast() {
        if (_uiState.value.toastMessage.isEmpty()) return
        _uiState.update { it.copy(toastMessage = "") }
    }
}
