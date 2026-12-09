package com.dhs0319.bills.feature.comment

import com.dhs0319.bills.core.model.CommentReply

internal data class CommentReplyLikeState(
    val isLiked: Boolean,
    val likeCount: Long
) {
    fun toggled(): CommentReplyLikeState = copy(
        isLiked = !isLiked,
        likeCount = (likeCount + if (isLiked) -1L else 1L).coerceAtLeast(0L)
    )
}

internal fun CommentReply.likeState(): CommentReplyLikeState = CommentReplyLikeState(isLiked, likeCount)

internal fun CommentUiState.withReplyLikes(likes: Map<Long, CommentReplyLikeState>): CommentUiState {
    if (likes.isEmpty()) return this
    return mapReplies { it.withLikeState(likes[it.rpid]) }
}

internal fun CommentReply.withReplyLikes(likes: Map<Long, CommentReplyLikeState>): CommentReply =
    if (likes.isEmpty()) this else mapReplies { it.withLikeState(likes[it.rpid]) }

internal fun List<CommentReply>.withReplyLikes(likes: Map<Long, CommentReplyLikeState>): List<CommentReply> =
    if (likes.isEmpty()) this else mapChanged { it.withReplyLikes(likes) }

private fun CommentReply.withLikeState(like: CommentReplyLikeState?): CommentReply =
    if (like == null || isLiked == like.isLiked && likeCount == like.likeCount) this
    else copy(isLiked = like.isLiked, likeCount = like.likeCount)

internal fun CommentUiState.withoutReplyLikeSelections(): CommentUiState = mapReplies { reply ->
    if (reply.isLiked) reply.copy(isLiked = false) else reply
}
