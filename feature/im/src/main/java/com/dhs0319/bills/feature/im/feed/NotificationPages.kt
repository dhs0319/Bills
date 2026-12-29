package com.dhs0319.bills.feature.im.feed

import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.model.MsgFeedFilter
import com.dhs0319.bills.core.model.im.MsgFeedCursor
import com.dhs0319.bills.core.model.im.MsgFeedPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class NotificationPages<T>(
    private val scope: CoroutineScope,
    sessionMids: Flow<Long>,
    private val key: (T) -> String,
    private val fetch: suspend (MsgFeedFilter, MsgFeedCursor?) -> MsgFeedPage<T>
) {
    private val state = MutableStateFlow(MsgFeedUiState<T>())
    val uiState = state.asStateFlow()
    private var loadJob: Job? = null
    private val keys = HashSet<String>()
    private val cursors = HashSet<MsgFeedCursor>()
    private var emptyPages = 0

    init {
        scope.launch {
            sessionMids.collect { mid ->
                reset(state.value.filterType, mid > 0L)
            }
        }
    }

    fun changeFilter(filter: MsgFeedFilter) {
        if (state.value.filterType != filter) reset(filter, state.value.isLoggedIn)
    }

    private fun reset(filter: MsgFeedFilter, loggedIn: Boolean) {
        loadJob?.cancel()
        clearPageIndex()
        state.value = MsgFeedUiState(
            sessionId = state.value.sessionId + 1,
            isLoggedIn = loggedIn,
            filterType = filter
        )
        if (loggedIn) refresh()
    }

    private fun clearPageIndex() {
        keys.clear()
        cursors.clear()
        emptyPages = 0
    }

    fun refresh() = load(reset = true)

    fun loadMore() = load(reset = false)

    private fun load(reset: Boolean) {
        val old = state.value
        if (!old.isLoggedIn || old.isBusy || (!reset && !old.canLoadMore)) return
        state.value = old.copy(
            isLoading = reset && old.items.isEmpty(),
            isRefreshing = reset && old.items.isNotEmpty(),
            isLoadingMore = !reset,
            errorMessage = null,
            loadMoreError = null
        )
        loadJob = scope.launch {
            try {
                val page = fetch(old.filterType, if (reset) null else old.cursor)
                ensureActive()
                // 刷新成功再重置索引，失败时仍可沿旧游标重试。
                if (reset) clearPageIndex()
                val added = page.items.filter { keys.add(key(it)) }
                emptyPages = if (added.isEmpty()) emptyPages + 1 else 0
                // 允许跳过被过滤的空页，同时防止游标循环或连续空页触发无限请求。
                val next = page.cursor?.takeIf { !it.isEnd && emptyPages < 3 && cursors.add(it) }
                state.value = MsgFeedUiState(
                    sessionId = old.sessionId,
                    isLoggedIn = true,
                    filterType = old.filterType,
                    items = when {
                        reset -> added
                        added.isEmpty() -> old.items
                        else -> old.items + added
                    },
                    cursor = next,
                    notice = page.notice
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                val message = e.message?.takeIf(String::isNotBlank)
                    ?: if (reset) "加载失败" else "加载更多失败"
                Logger.e("NotificationPages", e) { "加载通知失败" }
                state.value = old.copy(
                    errorMessage = if (reset) message else null,
                    loadMoreError = if (reset) null else message
                )
            }
        }
    }
}
