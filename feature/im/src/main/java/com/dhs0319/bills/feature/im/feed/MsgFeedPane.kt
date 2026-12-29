package com.dhs0319.bills.feature.im.feed

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.component.AvatarImage
import com.dhs0319.bills.core.designsystem.component.BiliPullToRefreshBox
import com.dhs0319.bills.core.designsystem.component.CoverImage
import com.dhs0319.bills.core.designsystem.component.StateMessageCard
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.model.PUBLISHED_RECORD_KIND_COMMENT
import com.dhs0319.bills.core.model.PublishedRecord
import com.dhs0319.bills.core.model.im.MsgFeedItem
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun MsgFeedPane(
    state: MsgFeedUiState<MsgFeedItem>,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenCommentDetail: (PublishedRecord) -> Unit
) {
    val context = LocalContext.current

    BiliPullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier
    ) {
        if (state.items.isEmpty()) {
            if (state.canLoadMore && !state.isBusy && state.loadMoreError == null && state.errorMessage == null) {
                LaunchedEffect(state.cursor) { onLoadMore() }
            }
            when {
                state.isBusy -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                state.errorMessage != null || state.loadMoreError != null -> {
                    StateMessageCard(
                        text = state.errorMessage ?: state.loadMoreError.orEmpty(),
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        isError = true,
                        actionText = "重试",
                        onAction = if (state.loadMoreError != null) onLoadMore else onRefresh
                    )
                }
                else -> {
                    StateMessageCard(
                        text = if (state.isLoggedIn) state.notice ?: "暂无通知" else "请先登录",
                        modifier = Modifier.fillMaxSize().padding(16.dp)
                    )
                }
            }
            return@BiliPullToRefreshBox
        }

        val listState = rememberLazyListState()
        LaunchedEffect(
            listState,
            state.cursor,
            state.isBusy,
            state.errorMessage,
            state.loadMoreError
        ) {
            snapshotFlow {
                val total = listState.layoutInfo.totalItemsCount
                val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                state.canLoadMore &&
                    !state.isBusy &&
                    state.errorMessage == null && state.loadMoreError == null &&
                    total > 0 &&
                    last >= total - 4
            }
                .distinctUntilChanged()
                .collect { shouldLoadMore ->
                    if (shouldLoadMore) onLoadMore()
                }
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                state.errorMessage?.let { message ->
                    item(key = "refresh_error") {
                        StateMessageCard(
                            text = message,
                            isError = true,
                            actionText = "重试",
                            onAction = onRefresh
                        )
                    }
                }
                items(state.items, key = { it.key }) { item ->
                    MsgFeedCard(
                        item = item,
                        onClick = {
                            val record = item.toPublishedRecord()
                            if (record != null) {
                                onOpenCommentDetail(record)
                            } else {
                                context.showAppToast("暂时无法打开该消息对应的内容")
                            }
                        }
                    )
                }

                if (state.isLoadingMore) {
                    item(key = "loading_more") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (!state.loadMoreError.isNullOrBlank()) {
                    item(key = "load_more_error") {
                        StateMessageCard(
                            text = state.loadMoreError.orEmpty(),
                            modifier = Modifier.padding(vertical = 8.dp),
                            isError = true,
                            actionText = "重试",
                            onAction = onLoadMore
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MsgFeedCard(
    item: MsgFeedItem,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            val user = item.users.firstOrNull()
            Row(verticalAlignment = Alignment.Top) {
                if (user != null) {
                    AvatarImage(
                        url = user.avatar,
                        contentDescription = user.name,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = user.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (item.msgType == "AtMsg") "@了你" else "回复了你的评论",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        text = if (item.msgType == "AtMsg") "未知用户@了你" else "未知用户回复了你",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = item.msgTime
                        .takeIf { it > 0L }
                        ?.let { DateFormat.format("MM-dd HH:mm", it * 1000L).toString() }
                        .orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.sourceContent,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (!item.coverImage.isNullOrBlank()) {
                    CoverImage(
                        url = item.coverImage,
                        contentDescription = null,
                        modifier = Modifier.size(width = 96.dp, height = 54.dp)
                    )
                }
            }
            if (item.rootReplyContent.isNotBlank() || item.targetReplyContent.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = item.targetReplyContent.takeIf { it.isNotBlank() } ?: item.rootReplyContent,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

internal fun MsgFeedItem.toPublishedRecord(): PublishedRecord? {
    val replyId = sourceId.takeIf { it > 0L } ?: rootId
    if (subjectId <= 0L || businessId <= 0L || replyId <= 0L) return null
    val user = users.firstOrNull()
    return PublishedRecord(
        key = "feed_$key",
        kind = PUBLISHED_RECORD_KIND_COMMENT,
        itemId = replyId,
        targetId = subjectId,
        targetType = businessId,
        senderMid = user?.mid ?: 0L,
        senderName = user?.name.orEmpty(),
        senderAvatar = user?.avatar.orEmpty(),
        content = sourceContent,
        ctime = msgTime,
        rootId = rootId,
        parentId = 0L
    )
}
