package com.dhs0319.bills.feature.history.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.component.HorizontalVideoCardSkeleton
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

const val LOAD_MORE_SKELETON_COUNT = 2
const val LOAD_MORE_TRIGGER_OFFSET = 3

internal val HistoryGridSpacing = 6.dp
internal val HistoryGridPadding = PaddingValues(
    start = HistoryGridSpacing,
    end = HistoryGridSpacing,
    bottom = 4.dp
)

internal fun historyCardWidth(gridWidth: Dp, columns: Int): Dp =
    ((gridWidth - HistoryGridSpacing * (columns + 1)) / columns).coerceAtLeast(0.dp)

@Composable
fun HistoryListLoading(
    skeletonPrefix: String,
    modifier: Modifier = Modifier,
    count: Int = 8
) {
    val isTablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(
            count = count,
            key = { index -> "${skeletonPrefix}_$index" },
            contentType = { "skeleton" }
        ) {
            HorizontalVideoCardSkeleton(isTablet = isTablet)
        }
    }
}

@Composable
fun LoadMoreTrigger(
    listState: LazyListState,
    canLoadMore: () -> Boolean,
    isLoadingMore: () -> Boolean,
    hasError: () -> Boolean,
    onLoadMore: () -> Unit
) {
    val canLoadMoreLatest by rememberUpdatedState(canLoadMore)
    val isLoadingMoreLatest by rememberUpdatedState(isLoadingMore)
    val hasErrorLatest by rememberUpdatedState(hasError)
    val onLoadMoreLatest by rememberUpdatedState(onLoadMore)

    LaunchedEffect(listState) {
        snapshotFlow {
            val total = listState.layoutInfo.totalItemsCount
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            total to last
        }
            .distinctUntilChanged()
            .filter { (total, last) ->
                canLoadMoreLatest() &&
                        !isLoadingMoreLatest() &&
                        !hasErrorLatest() &&
                        total > 0 &&
                        last >= total - LOAD_MORE_TRIGGER_OFFSET
            }
            .collect {
                onLoadMoreLatest()
            }
    }
}

fun formatVideoDuration(sec: Long): String {
    val total = sec.coerceAtLeast(0L)
    val hour = total / 3600
    val minute = (total % 3600) / 60
    val second = total % 60
    return if (hour > 0L) {
        "%d:%02d:%02d".format(hour, minute, second)
    } else {
        "%02d:%02d".format(minute, second)
    }
}
