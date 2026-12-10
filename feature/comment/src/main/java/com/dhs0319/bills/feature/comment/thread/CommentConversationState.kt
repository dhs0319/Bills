package com.dhs0319.bills.feature.comment.thread

import androidx.compose.runtime.Immutable
import com.dhs0319.bills.core.model.CommentConversationPage
import com.dhs0319.bills.core.model.CommentReply
import com.dhs0319.bills.feature.comment.withTranslation

@Immutable
data class CommentConversationState(
    val rootRpid: Long,
    val dialogRpid: Long,
    val selectedReply: CommentReply,
    val items: List<CommentReply> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val loadMoreError: String? = null,
    val nextOffset: String? = null
) {
    val hasMore: Boolean
        get() = nextOffset != null
}

internal fun CommentConversationState.withPage(
    page: CommentConversationPage,
    append: Boolean,
    knownReplies: List<CommentReply> = emptyList()
): CommentConversationState {
    val translations = buildMap {
        knownReplies.forEach { reply -> reply.translatedMessage?.let { put(reply.rpid, it) } }
        items.forEach { reply -> reply.translatedMessage?.let { put(reply.rpid, it) } }
    }
    val merged = LinkedHashMap<Long, CommentReply>(items.size + page.items.size)
    if (append) items.forEach { merged[it.rpid] = it }
    page.items.forEach { reply -> merged[reply.rpid] = reply.withTranslation(translations[reply.rpid]) }
    if (!append) items.forEach { merged.putIfAbsent(it.rpid, it) }
    return copy(
        items = merged.values.toList(),
        loading = false,
        loadingMore = false,
        error = null,
        loadMoreError = null,
        nextOffset = page.nextOffset
    )
}

internal fun CommentConversationState.withPublishedReply(reply: CommentReply): CommentConversationState {
    if (reply.rootRpid != rootRpid) return this
    val belongsToConversation = reply.dialogRpid == dialogRpid ||
        reply.parentRpid == selectedReply.rpid || items.any { it.rpid == reply.parentRpid }
    if (!belongsToConversation || items.any { it.rpid == reply.rpid }) return this
    return copy(items = items + reply)
}

internal fun CommentConversationState.withoutReply(rpid: Long): CommentConversationState {
    val remaining = items.filterNot { it.rpid == rpid }
    return copy(
        items = remaining,
        selectedReply = if (selectedReply.rpid == rpid) remaining.firstOrNull() ?: selectedReply else selectedReply
    )
}
