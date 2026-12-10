package com.dhs0319.bills.feature.comment

import com.dhs0319.bills.core.model.CommentReply

/** Keep unchanged list instances so unrelated rows and panes can skip recomposition. */
internal inline fun <T> List<T>.mapChanged(transform: (T) -> T): List<T> {
    var result: MutableList<T>? = null
    for (index in indices) {
        val item = this[index]
        val next = transform(item)
        if (next !== item && result == null) {
            result = ArrayList<T>(size).apply {
                for (previous in 0 until index) add(this@mapChanged[previous])
            }
        }
        result?.add(next)
    }
    return result ?: this
}

internal fun CommentReply.mapReplies(update: (CommentReply) -> CommentReply): CommentReply {
    val previews = previewReplies.mapChanged { it.mapReplies(update) }
    return update(if (previews === previewReplies) this else copy(previewReplies = previews))
}

internal fun CommentUiState.mapReplies(update: (CommentReply) -> CommentReply): CommentUiState {
    val nextItems = items.mapChanged { it.mapReplies(update) }
    val nextThread = threadPane?.let { thread ->
        val root = thread.root.mapReplies(update)
        val items = thread.items.mapChanged { it.mapReplies(update) }
        if (root === thread.root && items === thread.items) thread else thread.copy(root = root, items = items)
    }
    val nextConversation = conversationPane?.let { conversation ->
        val selected = conversation.selectedReply.mapReplies(update)
        val items = conversation.items.mapChanged { it.mapReplies(update) }
        if (selected === conversation.selectedReply && items === conversation.items) conversation
        else conversation.copy(selectedReply = selected, items = items)
    }
    return if (nextItems === items && nextThread === threadPane && nextConversation === conversationPane) this
    else copy(items = nextItems, threadPane = nextThread, conversationPane = nextConversation)
}

internal fun CommentReply.withTranslation(translation: String?): CommentReply =
    if (translation == null || translatedMessage == translation) this else copy(translatedMessage = translation)

internal fun CommentUiState.withReplyTranslation(rpid: Long, translation: String): CommentUiState =
    mapReplies { if (it.rpid == rpid) it.withTranslation(translation) else it }
