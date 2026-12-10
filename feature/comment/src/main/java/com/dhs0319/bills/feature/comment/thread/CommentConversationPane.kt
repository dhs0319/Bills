package com.dhs0319.bills.feature.comment.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.component.CommentRowSkeleton
import com.dhs0319.bills.core.designsystem.component.StateMessageCard
import com.dhs0319.bills.feature.comment.component.CommentListFooter
import com.dhs0319.bills.feature.comment.component.CommentLoadMoreEffect
import com.dhs0319.bills.feature.comment.component.CommentReplyAction
import com.dhs0319.bills.feature.comment.component.CommentReplyRow
import kotlinx.coroutines.delay

@Composable
internal fun CommentConversationPane(
    state: CommentConversationState,
    listState: LazyListState,
    currentMid: Long,
    busyReplyIds: Set<Long>,
    onReplyAction: (CommentReplyAction) -> Unit,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    bottomPadding: Dp,
    isActive: Boolean,
    isDetailMode: Boolean,
    onSeekTo: ((Long) -> Unit)?,
    modifier: Modifier = Modifier
) {
    var showLoadingIndicator by remember(state.rootRpid, state.dialogRpid, state.loading, state.loadingMore) {
        mutableStateOf(false)
    }
    LaunchedEffect(state.rootRpid, state.dialogRpid, state.loading, state.loadingMore) {
        if (state.loading || state.loadingMore) {
            delay(250)
            showLoadingIndicator = true
        }
    }
    CommentLoadMoreEffect(
        listState = listState,
        enabled = isActive && !state.loading && !state.loadingMore &&
            state.error == null && state.loadMoreError == null,
        nextOffset = state.nextOffset,
        onLoadMore = onLoadMore
    )

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column {
            CommentPaneHeader(
                title = "对话列表",
                onDismiss = onDismiss,
                backContentDescription = "返回回复详情",
                isDetailMode = isDetailMode
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp + bottomPadding),
                verticalArrangement = Arrangement.Top
            ) {
                if (state.loading && state.items.isEmpty()) {
                    if (showLoadingIndicator) {
                        items(count = 3, key = { "conversation_skeleton_$it" }, contentType = { "skeleton" }) {
                            CommentRowSkeleton()
                        }
                    }
                } else if (state.error != null) {
                    item(key = "conversation_error", contentType = "state") {
                        ConversationRetry(text = state.error, onRetry = onRetry)
                    }
                } else if (state.items.isEmpty() && !state.hasMore) {
                    item(key = "conversation_empty", contentType = "state") {
                        StateMessageCard("暂无对话")
                    }
                } else {
                    items(items = state.items, key = { it.rpid }, contentType = { "reply" }) { reply ->
                        CommentReplyRow(
                            reply = reply,
                            currentMid = currentMid,
                            busy = reply.rpid in busyReplyIds,
                            onAction = onReplyAction,
                            onSeekTo = onSeekTo
                        )
                    }
                }

                when {
                    state.loadingMore -> {
                        item(key = "conversation_footer", contentType = "footer") {
                            CommentListFooter(text = if (showLoadingIndicator) "加载中…" else "")
                        }
                    }
                    state.loadMoreError != null -> {
                        item(key = "conversation_load_more_error", contentType = "state") {
                            ConversationRetry(text = state.loadMoreError, onRetry = onLoadMore)
                        }
                    }
                    !state.loading && state.error == null && !state.hasMore && state.items.isNotEmpty() -> {
                        item(key = "conversation_footer", contentType = "footer") {
                            CommentListFooter()
                        }
                    }
                    state.hasMore && state.items.isEmpty() && !state.loading -> {
                        item(key = "conversation_load_more", contentType = "state") {
                            TextButton(onClick = onLoadMore, modifier = Modifier.fillMaxWidth()) {
                                Text("加载更多")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationRetry(text: String, onRetry: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        StateMessageCard(text = text, isError = true)
        TextButton(onClick = onRetry) { Text("重试") }
    }
}
