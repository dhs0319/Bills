package com.dhs0319.bills.feature.home.paging

import androidx.compose.runtime.mutableStateListOf
import com.dhs0319.bills.core.common.network.isNetworkConnectionFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HomePagingState<T>(
    val items: List<T> = emptyList(),
    val refreshBoundaryIndex: Int? = null,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isInitialLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val hasMore: Boolean = true,
    val errorMessage: String? = null,
    val loadMoreError: String? = null,
    val connectionFailed: Boolean = false
)

internal data class HomePage<T, K>(
    val items: List<T>,
    val nextKey: K?,
    val onAccepted: () -> Unit = {}
)

/** Main-thread owner of a tab's requests. Backend cursors stay in each tab's loader. */
internal class HomePager<T, K : Any>(
    private val scope: CoroutineScope,
    private val initialKey: () -> K,
    private val itemKey: (T) -> Any,
    private val loadPage: suspend (K) -> HomePage<T, K>,
    private val onStateChanged: (HomePagingState<T>) -> Unit = {},
    private val onError: (Exception) -> Unit = {},
    private val batchSize: Int = 20,
    private val maxPagesPerLoad: Int = 3,
    private val prependOnRefresh: Boolean = false
) {
    private val _state = MutableStateFlow(HomePagingState<T>())
    val state = _state.asStateFlow()
    private var nextKey: K? = null
    // 与个人空间页一致，追加时复用历史数据，只向外发布不可变快照。
    private val items = mutableStateListOf<T>()
    private val acceptedItemKeys = HashSet<Any>()
    private var request: Job? = null
    private var generation = 0
    private var handledRefreshRequest = 0

    // 切换账号时同时清空旧列表、去重记录和翻页位置，等页面激活再请求。
    fun reset() {
        generation++
        request?.cancel()
        request = null
        nextKey = null
        items.clear()
        acceptedItemKeys.clear()
        publish(HomePagingState())
    }

    fun activate(refreshRequest: Int): Boolean {
        if (refreshRequest > handledRefreshRequest) {
            handledRefreshRequest = refreshRequest
            refresh()
            return true
        }
        if (!state.value.hasLoaded && state.value.errorMessage == null) refresh()
        return false
    }

    fun refresh(restart: Boolean = false) {
        if (state.value.isRefreshing && !restart) return
        start(refresh = true, key = initialKey())
    }

    fun loadMore() = append(retry = false)

    fun retryLoadMore() = append(retry = true)

    private fun append(retry: Boolean) {
        val current = state.value
        if (!current.hasLoaded || !current.hasMore || current.isRefreshing ||
            current.isLoadingMore || current.errorMessage != null || (!retry && current.loadMoreError != null)
        ) return
        start(refresh = false, key = nextKey ?: return)
    }

    private fun publish(value: HomePagingState<T>) {
        _state.value = value
        onStateChanged(value)
    }

    private fun start(refresh: Boolean, key: K) {
        val version = ++generation
        val keepOldCursor = refresh && prependOnRefresh && items.isNotEmpty()
        request?.cancel()
        // Set the guard before launching, including with a queued dispatcher.
        publish(state.value.copy(
            isRefreshing = refresh,
            isLoadingMore = !refresh,
            isInitialLoading = refresh && (state.value.isInitialLoading || state.value.items.isEmpty()),
            errorMessage = null,
            loadMoreError = null,
            connectionFailed = false
        ))
        request = scope.launch {
            var acceptedPage = false
            try {
                var cursor = key
                var addedCount = 0
                val visitedCursors = HashSet<K>(maxPagesPerLoad)
                for (pageIndex in 0 until maxPagesPerLoad) {
                    visitedCursors.add(cursor)
                    val page = loadPage(cursor)
                    currentCoroutineContext().ensureActive()
                    if (version != generation) return@launch
                    page.onAccepted()
                    if (refresh && !acceptedPage && !prependOnRefresh) {
                        items.clear()
                        acceptedItemKeys.clear()
                    }
                    val additions = page.items.filterTo(ArrayList(page.items.size)) {
                        acceptedItemKeys.add(itemKey(it))
                    }
                    if (additions.isNotEmpty()) {
                        // 连续补页时，新卡片按返回顺序插到旧列表前。
                        if (keepOldCursor) items.addAll(addedCount, additions) else items.addAll(additions)
                        addedCount += additions.size
                    }
                    acceptedPage = true
                    val next = page.nextKey?.takeUnless { it in visitedCursors }
                    if (!keepOldCursor) nextKey = next
                    val moreInBatch = next != null && addedCount < batchSize && pageIndex + 1 < maxPagesPerLoad
                    val noContent = !moreInBatch && addedCount == 0 && next != null && !keepOldCursor
                    // 末页与加载结束合并发布，避免界面短暂出现追加占位。
                    publish(state.value.copy(
                        items = items.toList(),
                        hasLoaded = true,
                        hasMore = nextKey != null,
                        isRefreshing = refresh && moreInBatch,
                        isInitialLoading = state.value.isInitialLoading && moreInBatch,
                        isLoadingMore = !refresh && moreInBatch,
                        loadMoreError = if (noContent) "暂未获取到新内容，请点击重试" else null,
                        refreshBoundaryIndex = if (keepOldCursor && addedCount > 0) addedCount
                            else state.value.refreshBoundaryIndex
                    ))
                    if (!moreInBatch) break
                    cursor = next ?: break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (version != generation) return@launch
                onError(e)
                val message = e.message?.takeIf { it.isNotBlank() } ?: "加载失败，请重试"
                val failed = state.value.copy(
                    connectionFailed = e.isNetworkConnectionFailure(),
                    isRefreshing = false, isLoadingMore = false, isInitialLoading = false
                )
                publish(if (refresh && (!acceptedPage || keepOldCursor)) failed.copy(errorMessage = message)
                    else failed.copy(loadMoreError = message))
            } finally {
                if (version == generation && (state.value.isRefreshing || state.value.isLoadingMore)) {
                    publish(state.value.copy(isRefreshing = false, isLoadingMore = false, isInitialLoading = false))
                }
            }
        }
    }
}
