package com.dhs0319.bills.feature.comment

import com.dhs0319.bills.core.model.CommentReply
import com.dhs0319.bills.core.model.CommentUser
import com.dhs0319.bills.feature.comment.thread.CommentConversationState
import com.dhs0319.bills.feature.comment.thread.CommentThreadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class CommentReplyUpdatesTest {
    private val reply = CommentReply(rpid = 2L, user = CommentUser(2L, "reply"))
    private val root = CommentReply(rpid = 1L, user = CommentUser(1L, "root"), previewReplies = listOf(reply))
    private val state = CommentUiState(
        items = listOf(root),
        threadPane = CommentThreadState(rootRpid = 1L, root = root, items = listOf(reply)),
        conversationPane = CommentConversationState(
            rootRpid = 1L,
            dialogRpid = 2L,
            selectedReply = reply,
            items = listOf(reply)
        )
    )

    @Test
    fun `translation stays consistent across previews thread and conversation`() {
        val next = state.withReplyTranslation(2L, "translated")
        val thread = requireNotNull(next.threadPane)
        val conversation = requireNotNull(next.conversationPane)

        listOf(
            next.items.single().previewReplies.single(),
            thread.root.previewReplies.single(),
            thread.items.single(),
            conversation.selectedReply,
            conversation.items.single()
        ).forEach { assertEquals("translated", it.translatedMessage) }
        assertNull(reply.translatedMessage)
        assertSame(next, next.withReplyTranslation(2L, "translated"))
    }

    @Test
    fun `an unrelated translation keeps all state references`() {
        assertSame(state, state.withReplyTranslation(99L, "translated"))
    }

    @Test
    fun `translating a root keeps child lists and the conversation unchanged`() {
        val next = state.withReplyTranslation(1L, "translated root")

        assertSame(root.previewReplies, next.items.single().previewReplies)
        assertSame(state.threadPane?.items, next.threadPane?.items)
        assertSame(state.conversationPane, next.conversationPane)
        assertEquals("translated root", next.threadPane?.root?.translatedMessage)
    }
}
