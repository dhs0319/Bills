package com.dhs0319.bills.feature.comment.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.component.StateMessageCard
import com.dhs0319.bills.core.designsystem.component.InlineOptionSelector
import com.dhs0319.bills.core.model.CommentSort
import com.dhs0319.bills.feature.comment.component.CommentListFooter
import com.dhs0319.bills.feature.comment.component.CommentLoadMoreEffect
import com.dhs0319.bills.feature.comment.component.CommentReplyAction
import com.dhs0319.bills.feature.comment.component.CommentReplyRow
import com.dhs0319.bills.feature.comment.component.commentSortText
import kotlinx.coroutines.flow.first

@Composable
internal fun CommentThreadPane(
    state: CommentThreadState,
    listState: LazyListState,
    currentMid: Long,
    busyReplyIds: Set<Long>,
    onReplyAction: (CommentReplyAction) -> Unit,
    onDismiss: () -> Unit,
    onSelectSort: (CommentSort) -> Unit,
    onLoadMore: () -> Unit,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
    isDetailMode: Boolean = true,
    isActive: Boolean = true,
    onSeekTo: ((Long) -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        CommentThreadContent(
            state = state,
            listState = listState,
            currentMid = currentMid,
            busyReplyIds = busyReplyIds,
            onReplyAction = onReplyAction,
            onSeekTo = onSeekTo,
            onDismiss = onDismiss,
            onSelectSort = onSelectSort,
            onLoadMore = onLoadMore,
            bottomPadding = bottomPadding,
            modifier = Modifier.fillMaxSize(),
            isDetailMode = isDetailMode,
            isActive = isActive
        )
    }
}

@Composable
private fun CommentThreadContent(
    state: CommentThreadState,
    listState: LazyListState,
    currentMid: Long,
    busyReplyIds: Set<Long>,
    onReplyAction: (CommentReplyAction) -> Unit,
    onDismiss: () -> Unit,
    onSelectSort: (CommentSort) -> Unit,
    onLoadMore: () -> Unit,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
    isDetailMode: Boolean,
    isActive: Boolean,
    onSeekTo: ((Long) -> Unit)?
) {
    CommentLoadMoreEffect(
        listState = listState,
        enabled = isActive && !state.loading && !state.loadingMore &&
            state.loadMoreError.isNullOrBlank() && state.items.isNotEmpty(),
        nextOffset = state.nextOffset,
        onLoadMore = onLoadMore
    )
    val canHighlight = state.highlightRpid > 0L && !state.loading && state.error.isNullOrBlank()
    LaunchedEffect(state.rootRpid, state.highlightRpid, canHighlight, isActive) {
        if (!canHighlight || !isActive) return@LaunchedEffect
        val targetIndex = if (state.root.rpid == state.highlightRpid) {
            0
        } else {
            val i = state.items.indexOfFirst { it.rpid == state.highlightRpid }
            if (i >= 0) 2 + i else -1
        }
        if (targetIndex >= 0) {
            snapshotFlow { listState.layoutInfo.totalItemsCount > targetIndex }.first { it }
            if (targetIndex > 3) {
                listState.scrollToItem(targetIndex - 3)
            }
            listState.animateScrollToItem(targetIndex)
        }
    }
    Column(modifier = modifier.fillMaxSize()) {
        CommentPaneHeader(
            title = state.title,
            onDismiss = onDismiss,
            backContentDescription = if (isDetailMode) "返回" else "返回评论列表",
            isDetailMode = isDetailMode,
            onOpenOriginal = { onReplyAction(CommentReplyAction.OpenOriginalContent(state.root)) }
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                bottom = 16.dp + bottomPadding
            ),
            verticalArrangement = Arrangement.Top
        ) {
            item(
                key = "reply_root",
                contentType = "root"
            ) {
                CommentReplyRow(
                    reply = state.root,
                    currentMid = currentMid,
                    busy = state.root.rpid in busyReplyIds,
                    onAction = onReplyAction,
                    onSeekTo = onSeekTo
                )
            }
            item(
                key = "reply_info",
                contentType = "info"
            ) {
                ThreadInfoBar(
                    count = state.count,
                    sort = state.sort,
                    canSwitchSort = state.canSwitchSort,
                    onSelectSort = onSelectSort
                )
            }

            when {
                !state.error.isNullOrBlank() && state.items.isEmpty() -> {
                    item(
                        key = "reply_error",
                        contentType = "state"
                    ) {
                        StateMessageCard(text = state.error, isError = true)
                    }
                }

                state.items.isEmpty() && !state.loading -> {
                    item(
                        key = "reply_empty",
                        contentType = "state"
                    ) {
                        StateMessageCard("还没有回复")
                    }
                }

                else -> {
                    items(
                        items = state.items,
                        key = { it.rpid },
                        contentType = { "reply" }
                    ) { reply ->
                        CommentReplyRow(
                            reply = reply,
                            currentMid = currentMid,
                            busy = reply.rpid in busyReplyIds,
                            onAction = onReplyAction,
                            onSeekTo = onSeekTo,
                            showConversation = true
                        )
                    }
                }
            }

            if (!state.loadMoreError.isNullOrBlank()) {
                item(
                    key = "reply_load_more_error",
                    contentType = "footer"
                ) {
                    StateMessageCard(text = state.loadMoreError, isError = true)
                }
            } else if (
                !state.loading && !state.loadingMore && state.error.isNullOrBlank() &&
                !state.hasMore && state.items.isNotEmpty()
            ) {
                item(
                    key = "reply_end",
                    contentType = "footer"
                ) {
                    CommentListFooter()
                }
            }
        }
    }
}

@Composable
private fun ThreadInfoBar(
    count: Long,
    sort: CommentSort,
    canSwitchSort: Boolean,
    onSelectSort: (CommentSort) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (count > 0L) {
                "相关回复共${count}条"
            } else {
                "相关回复"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (canSwitchSort) {
            InlineOptionSelector(
                options = CommentSort.entries,
                selectedOption = sort,
                optionValue = { it },
                optionLabel = ::commentSortText,
                onOptionSelected = onSelectSort
            )
        } else {
            Text(
                text = commentSortText(sort),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
