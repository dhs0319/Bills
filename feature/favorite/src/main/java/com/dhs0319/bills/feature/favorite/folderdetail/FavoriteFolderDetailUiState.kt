package com.dhs0319.bills.feature.favorite.folderdetail

import androidx.compose.runtime.Immutable
import com.dhs0319.bills.core.model.FavoriteContentItem

@Immutable
data class FavoriteFolderDetailUiState(
    val invalidated: Boolean = false,
    val title: String = "收藏夹",
    val createdAtSec: Long = 0L,
    val items: List<FavoriteContentItem> = emptyList(),
    val page: Int = 1,
    val totalCount: Int = 0,
    val isPublic: Boolean? = null,
    val isDefault: Boolean? = null,
    val deleting: Boolean = false,
    val deleted: Boolean = false,
    val hasInvalid: Boolean = false,
    val hasMore: Boolean = false,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val errorOnLoadMore: Boolean = false
) {
    val countAndVisibility: String
        get() = when (isPublic) {
            true -> "${totalCount}个内容 · 公开"
            false -> "${totalCount}个内容 · 私密"
            null -> "${totalCount}个内容"
        }

    val canLoadMore: Boolean
        get() = hasMore &&
            !isLoading &&
            !isRefreshing &&
            !isLoadingMore
}
