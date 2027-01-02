package com.dhs0319.bills.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.feed.FeedDislikeRepository
import com.dhs0319.bills.core.feed.PageActionTracker
import com.dhs0319.bills.core.feed.FeedInterest
import com.dhs0319.bills.core.feed.FeedRepository
import com.dhs0319.bills.core.history.WatchLaterRepository
import com.dhs0319.bills.core.settings.AppSettings
import com.dhs0319.bills.core.settings.FeedRequestSettings
import com.dhs0319.bills.core.model.FeedItem
import com.dhs0319.bills.core.search.SearchRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.dhs0319.bills.feature.home.paging.HomePage
import com.dhs0319.bills.feature.home.paging.HomePageWindow
import com.dhs0319.bills.feature.home.paging.HomePager
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val feedRepo: FeedRepository,
    feedDislikeRepo: FeedDislikeRepository,
    watchLaterRepo: WatchLaterRepository,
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
    internal val cardActions = FeedCardActions(
        viewModelScope, _uiState, watchLaterRepo::addVideo, feedDislikeRepo::updateDislike
    )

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
                // 刷新仅前插新卡片，已有卡片的反馈与撤回入口随列表保留。
                if (feed.interestChoose == null && feed.toast == null) return@HomePage
                _uiState.update {
                    it.copy(
                        interestChoose = feed.interestChoose ?: it.interestChoose,
                        toastMessage = feed.toast ?: it.toastMessage
                    )
                }
            }
        },
        onStateChanged = { paging -> _uiState.update { it.copy(paging = paging) } },
        onError = { Logger.e(TAG, it) { "加载推荐失败" } },
        prependOnRefresh = true,
        window = HomePageWindow(limit = 1_200, retain = 1_000, onRemoved = cardActions::forget)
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
            authRepo.sessionMids.drop(1).collect { resetFeed() }
        }
        viewModelScope.launch {
            appSettings.feedRequestSettings.recommendationChanges().collect { resetFeed() }
        }
    }

    private fun resetFeed() {
        pendingInterest = null
        feedRepo.discardInitialPrefetch()
        pager.reset()
        _uiState.update {
            HomeUiState(feedGeneration = it.feedGeneration + 1, searchDefaultWord = it.searchDefaultWord)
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

    fun consumeToast() {
        if (_uiState.value.toastMessage.isEmpty()) return
        _uiState.update { it.copy(toastMessage = "") }
    }
}

// 兴趣弹窗完成状态只影响解析。青少年模式关闭时，年龄不会作为请求参数发送。
internal fun Flow<FeedRequestSettings>.recommendationChanges() =
    distinctUntilChanged { old, new ->
        old.personalizedRcmd == new.personalizedRcmd &&
            old.lessonsMode == new.lessonsMode &&
            old.teenagersMode == new.teenagersMode &&
            (!new.teenagersMode || old.teenagersAge == new.teenagersAge)
    }.drop(1)
