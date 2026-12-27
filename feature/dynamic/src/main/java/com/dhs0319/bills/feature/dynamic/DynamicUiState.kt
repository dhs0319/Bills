package com.dhs0319.bills.feature.dynamic

import androidx.compose.runtime.Immutable
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.DynamicRefresh
import com.dhs0319.bills.core.model.DynamicUpList

@Immutable
data class DynamicUiState(
    val currentMid: Long = 0L,
    val upList: DynamicUpList? = null,
    val items: List<DynamicItem> = emptyList(),
    val loading: DynamicRefresh? = null,
    val hasMore: Boolean = false,
    val errorMessage: String? = null,
    val loadMoreError: String? = null
) {
    val isLoggedIn get() = currentMid > 0L
    val isLoading get() = loading == DynamicRefresh.NEW && items.isEmpty()
    val isRefreshing get() = loading == DynamicRefresh.NEW && items.isNotEmpty()
    val isLoadingMore get() = loading == DynamicRefresh.HISTORY
    val canLoadMore get() = hasMore && items.isNotEmpty() && loading == null && errorMessage == null
}
