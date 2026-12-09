package com.dhs0319.bills.feature.comment.component

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow

@Composable
internal fun CommentLoadMoreEffect(
    listState: LazyListState,
    enabled: Boolean,
    nextOffset: String?,
    onLoadMore: () -> Unit
) {
    val currentEnabled by rememberUpdatedState(enabled)
    val currentNextOffset by rememberUpdatedState(nextOffset)
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(listState) {
        snapshotFlow {
            if (!currentEnabled) return@snapshotFlow null
            // A new cursor can arrive before Compose observes an intermediate loading frame.
            val offset = currentNextOffset ?: return@snapshotFlow null
            val layout = listState.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            offset.takeIf { layout.totalItemsCount > 0 && last >= layout.totalItemsCount - 3 }
        }.collect { offset ->
            if (offset != null) currentOnLoadMore()
        }
    }
}
