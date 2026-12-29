package com.dhs0319.bills.feature.im.feed

import com.dhs0319.bills.core.model.MsgFeedFilter
import com.dhs0319.bills.core.model.im.MsgFeedCursor

data class MsgFeedUiState<T>(
    val sessionId: Long = 0L,
    val isLoggedIn: Boolean = false,
    val filterType: MsgFeedFilter = MsgFeedFilter.ALL,
    val items: List<T> = emptyList(),
    val cursor: MsgFeedCursor? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val loadMoreError: String? = null,
    val notice: String? = null
) {
    val canLoadMore: Boolean get() = cursor?.isEnd == false
    val isBusy: Boolean get() = isLoading || isRefreshing || isLoadingMore
}
