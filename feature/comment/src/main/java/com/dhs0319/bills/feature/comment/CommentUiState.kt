package com.dhs0319.bills.feature.comment

import androidx.compose.runtime.Immutable
import com.dhs0319.bills.core.model.CommentReply
import com.dhs0319.bills.core.model.CommentSort
import com.dhs0319.bills.core.model.CommentSubject
import com.dhs0319.bills.feature.comment.thread.CommentThreadState
import com.dhs0319.bills.feature.comment.thread.CommentConversationState

@Immutable
data class CommentUiState(
    val subject: CommentSubject? = null,
    val currentMid: Long = 0L,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val busyReplyIds: Set<Long> = emptySet(),
    val error: String? = null,
    val loadMoreError: String? = null,
    val count: Long = 0L,
    val sort: CommentSort = CommentSort.HOT,
    val canSwitchSort: Boolean = true,
    val items: List<CommentReply> = emptyList(),
    val threadPane: CommentThreadState? = null,
    val conversationPane: CommentConversationState? = null,
    val replyCheckDialogText: String? = null,
    val nextOffset: String? = null
) {
    val hasMore: Boolean
        get() = nextOffset != null
}
