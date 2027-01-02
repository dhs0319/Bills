package com.dhs0319.bills.feature.home.paging

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridItemScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.component.AdaptiveMediaGrid
import com.dhs0319.bills.core.designsystem.component.BiliPullToRefreshBox
import com.dhs0319.bills.core.designsystem.component.LoadFailedState
import com.dhs0319.bills.core.designsystem.component.StateMessageCard
import com.dhs0319.bills.core.designsystem.component.VideoGridCardSkeleton
import com.dhs0319.bills.core.designsystem.component.VideoGridCardSkeletonStyle
import com.dhs0319.bills.core.designsystem.component.rememberAdaptiveGridColumnCount
import com.dhs0319.bills.core.designsystem.component.videoGridCardSkeletonHeight
import com.dhs0319.bills.core.designsystem.theme.LocalAnimations
import com.dhs0319.bills.core.designsystem.theme.LocalTopLevelNavSpace
import kotlinx.coroutines.launch
import kotlin.math.ceil

internal val HomeGridSpacing = 6.dp
private val HomeGridPadding = PaddingValues(start = HomeGridSpacing, end = HomeGridSpacing, bottom = 4.dp)

// null 沿用图片加载器的淡入时长，只有关闭动画时才覆盖。
@Composable
internal fun homeCoverCrossfade(): Boolean? = if (LocalAnimations.current.enabled) null else false

internal fun homeGridCardWidth(width: Dp, columns: Int): Dp =
    ((width - HomeGridSpacing * (columns + 1)) / columns).coerceAtLeast(1.dp)

@Composable
internal fun <T> HomeMediaGrid(
    paging: HomePagingState<T>,
    isActive: Boolean,
    gridState: LazyStaggeredGridState,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
    key: (Int, T) -> Any,
    contentType: (Int, T) -> Any? = { _, _ -> null },
    columns: Int = rememberAdaptiveGridColumnCount(),
    scrollToTopOnRefresh: Boolean = true,
    resumeAfterOfflineRefresh: Boolean = false,
    estimatedRowHeight: Dp? = null,
    skeletonStyle: VideoGridCardSkeletonStyle = VideoGridCardSkeletonStyle.VIDEO,
    loadingContent: @Composable LazyStaggeredGridItemScope.() -> Unit = { VideoGridCardSkeleton(style = skeletonStyle) },
    headerContent: (@Composable LazyStaggeredGridItemScope.() -> Unit)? = null,
    separatorIndex: Int? = null,
    separatorContent: (@Composable (refresh: () -> Unit) -> Unit)? = null,
    itemContent: @Composable LazyStaggeredGridItemScope.(T) -> Unit
) {
    val scope = rememberCoroutineScope()
    val refresh = {
        onRefresh()
        if (scrollToTopOnRefresh && paging.items.isNotEmpty()) {
            scope.launch { gridState.scrollToItem(0) }
        }
        Unit
    }
    val loadError = paging.errorMessage ?: paging.loadMoreError
    val awaitingContent = paging.isInitialLoading || paging.isLoadingMore ||
        (!paging.hasLoaded && loadError == null)
    if (paging.items.isEmpty() && !awaitingContent && loadError != null) {
        BiliPullToRefreshBox(
            isRefreshing = false,
            onRefresh = refresh,
            modifier = Modifier.fillMaxSize()
        ) {
            LoadFailedState(
                description = loadError,
                onRetry = if (paging.loadMoreError != null) onRetryLoadMore else refresh,
                modifier = Modifier.padding(bottom = LocalTopLevelNavSpace.current)
            )
        }
        return
    }

    if (paging.items.isEmpty() && awaitingContent) {
        // 独立的骨架网格避免占位卡影响真实列表的列分配和滚动位置。
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val rowHeight = estimatedRowHeight
                ?: (videoGridCardSkeletonHeight(homeGridCardWidth(maxWidth, columns), skeletonStyle) + HomeGridSpacing)
            val placeholderCount = (ceil(maxHeight / rowHeight).toInt() + 1) * columns
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = false,
                horizontalArrangement = Arrangement.spacedBy(HomeGridSpacing),
                verticalItemSpacing = HomeGridSpacing,
                contentPadding = HomeGridPadding
            ) {
                items(placeholderCount, contentType = { "loading" }) { loadingContent() }
            }
        }
        return
    }
    // 网络提示由全局浮层展示。恢复入口放在列表底部，避免在首行插入错误卡导致跳动。
    val offlineRefresh = resumeAfterOfflineRefresh && paging.connectionFailed && paging.errorMessage != null
    AdaptiveMediaGrid(
        items = paging.items,
        isRefreshing = paging.isRefreshing && !paging.isInitialLoading,
        isLoadingMore = paging.isLoadingMore || paging.isInitialLoading,
        onRefresh = refresh,
        onLoadMore = onLoadMore,
        modifier = Modifier.fillMaxSize(),
        state = gridState,
        columns = columns,
        horizontalSpacing = HomeGridSpacing,
        verticalSpacing = HomeGridSpacing,
        contentPadding = HomeGridPadding,
        errorMessage = paging.errorMessage.takeUnless { paging.connectionFailed },
        loadMoreEnabled = isActive && paging.hasLoaded && paging.hasMore &&
            paging.errorMessage == null,
        prefetchRows = 1,
        loadMoreError = when {
            !offlineRefresh -> paging.loadMoreError
            paging.hasMore -> "刷新失败，可继续加载原列表"
            else -> "刷新失败，请重试"
        },
        showLoadMoreErrorMessage = offlineRefresh || !paging.connectionFailed,
        onRetryLoadMore = if (offlineRefresh && !paging.hasMore) refresh else onRetryLoadMore,
        endReached = paging.hasLoaded && !paging.hasMore,
        key = key,
        contentType = contentType,
        loadingContent = loadingContent,
        headerContent = headerContent,
        separatorIndex = separatorIndex,
        separatorContent = separatorContent?.let { content -> { content(refresh) } },
        emptyContent = {
            StateMessageCard(
                text = "暂无内容，下拉试试重新获取",
                actionText = "重试",
                onAction = refresh,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 48.dp)
            )
        },
        errorContent = { message ->
            StateMessageCard(text = message, isError = true, actionText = "重试", onAction = refresh)
        },
        itemContent = itemContent
    )
}
