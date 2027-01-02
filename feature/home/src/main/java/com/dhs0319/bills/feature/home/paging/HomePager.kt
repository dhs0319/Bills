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
    val removedOnAppend: Int = 0,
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
    // 默认只跨过空页或整页重复的数据，有新增后由网格按实际可见范围续取。
    private val batchSize: Int = 1,
    private val maxPagesPerLoad: Int = 3,
    private val prependOnRefresh: Boolean = false,
    private val window: HomePageWindow<T>? = null
) {
    init {
        // 窗口以一批新增作为一个完整页，前插刷新有新增后即交由网格决定是否续取。
        require(window == null || (prependOnRefresh && batchSize == 1))
    }

    private val _state = MutableStateFlow(HomePagingState<T>())
    val state = _state.asStateFlow()
    private var nextKey: K? = null
    // 未配置历史上限的标签仍与个人空间页一样按快照追加。
    private val items = if (window == null) mutableStateListOf<T>() else null
    private val acceptedItemKeys = HashSet<Any>()
    private var request: Job? = null
    private var generation = 0
    private var handledRefreshRequest = 0

    // 账号或推荐条件变化时清空旧列表、去重记录和翻页位置，等页面激活再请求。
    fun reset() {
        generation++
        request?.cancel()
        request = null
        nextKey = null
        window?.clear()
        items?.clear()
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
        // 前插刷新断网时，原列表游标仍有效。只允许用户手动恢复，避免短列表自动重试。
        val resumeAppend = retry && prependOnRefresh && current.connectionFailed && current.items.isNotEmpty()
        if (!current.hasLoaded || !current.hasMore || current.isRefreshing ||
            current.isLoadingMore || (current.errorMessage != null && !resumeAppend) ||
            (!retry && current.loadMoreError != null)
        ) return
        start(refresh = false, key = nextKey ?: return)
    }

    private fun publish(value: HomePagingState<T>) {
        _state.value = value
        onStateChanged(value)
    }

    private fun merge(page: List<T>, prepend: Boolean, offset: Int): Int {
        val additions = page.filterTo(ArrayList(page.size)) { acceptedItemKeys.add(itemKey(it)) }
        if (additions.isEmpty()) return 0
        if (window != null) {
            window.add(additions, prepend) { acceptedItemKeys.remove(itemKey(it)) }
        } else {
            val target = checkNotNull(items)
            if (prepend) target.addAll(offset, additions) else target.addAll(additions)
        }
        return additions.size
    }

    private fun start(refresh: Boolean, key: K) {
        val version = ++generation
        val keepOldCursor = refresh && prependOnRefresh && state.value.items.isNotEmpty()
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
                        items?.clear()
                        acceptedItemKeys.clear()
                    }
                    val before = state.value
                    addedCount += merge(page.items, keepOldCursor, addedCount)
                    acceptedPage = true
                    val next = page.nextKey?.takeUnless { it in visitedCursors }
                    if (!keepOldCursor) nextKey = next
                    val moreInBatch = next != null && addedCount < batchSize && pageIndex + 1 < maxPagesPerLoad
                    val noContent = !moreInBatch && addedCount == 0 && next != null && !keepOldCursor
                    // 末页与加载结束合并发布，避免界面短暂出现追加占位。
                    publish(before.copy(
                        items = window?.snapshot ?: checkNotNull(items).toList(),
                        removedOnAppend = window?.removedOnAppend ?: 0,
                        hasLoaded = true,
                        hasMore = nextKey != null,
                        isRefreshing = refresh && moreInBatch,
                        isInitialLoading = before.isInitialLoading && moreInBatch,
                        isLoadingMore = !refresh && moreInBatch,
                        loadMoreError = if (noContent) "暂未获取到新内容，请点击重试" else null,
                        refreshBoundaryIndex = when {
                            window != null -> window.boundary
                            keepOldCursor && addedCount > 0 -> addedCount
                            else -> before.refreshBoundaryIndex
                        }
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
