package com.dhs0319.bills.feature.comment.thread

import com.dhs0319.bills.core.model.CommentConversationPage
import com.dhs0319.bills.core.model.CommentReply
import com.dhs0319.bills.core.model.CommentUser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentConversationStateTest {
    private val first = reply(10L)
    private val second = reply(20L)
    private val state = CommentConversationState(
        rootRpid = 1L,
        dialogRpid = 10L,
        selectedReply = second
    )

    @Test
    fun `pagination keeps the conversation order and updates repeated replies without losing translations`() {
        val current = state.copy(
            items = listOf(first.copy(translatedMessage = "translated"), second),
            loadingMore = true,
            nextOffset = "next"
        )
        val next = current.withPage(
            page = CommentConversationPage(items = listOf(first.copy(likeCount = 8L), reply(30L))),
            append = true
        )

        assertEquals(listOf(10L, 20L, 30L), next.items.map { it.rpid })
        assertEquals(8L, next.items.first().likeCount)
        assertEquals("translated", next.items.first().translatedMessage)
        assertFalse(next.loadingMore)
        assertFalse(next.hasMore)
    }

    @Test
    fun `opening a conversation reuses translations from comment detail`() {
        val next = state.copy(loading = true, error = "old error").withPage(
            page = CommentConversationPage(items = listOf(first, second), nextOffset = "next"),
            append = false,
            knownReplies = listOf(second.copy(translatedMessage = "translated"))
        )

        assertEquals("translated", next.items.last().translatedMessage)
        assertFalse(next.loading)
        assertNull(next.error)
        assertTrue(next.hasMore)
    }

    @Test
    fun `untranslated pages reuse reply objects and existing conversation entries`() {
        val current = state.copy(items = listOf(first))
        val next = current.withPage(CommentConversationPage(listOf(second)), append = true)

        assertSame(first, next.items.first())
        assertSame(second, next.items.last())
        assertSame(current, current.withPublishedReply(first))
    }

    @Test
    fun `a reply sent during initial loading survives the first page response`() {
        val published = reply(30L).copy(parentRpid = second.rpid)
        val current = state.copy(loading = true).withPublishedReply(published)
        val next = current.withPage(CommentConversationPage(listOf(first, second)), append = false)

        assertEquals(listOf(10L, 20L, 30L), next.items.map { it.rpid })
    }

    @Test
    fun `publishing to another thread or conversation does not leak into the open conversation`() {
        assertSame(state, state.withPublishedReply(reply(30L).copy(rootRpid = 2L)))
        assertSame(state, state.withPublishedReply(reply(30L).copy(dialogRpid = 40L, parentRpid = 40L)))
    }

    @Test
    fun `deleting the selected reply chooses a remaining reply as the editor target`() {
        val next = state.copy(items = listOf(first, second)).withoutReply(second.rpid)

        assertEquals(listOf(first), next.items)
        assertEquals(first, next.selectedReply)
    }

    private fun reply(rpid: Long) = CommentReply(
        rpid = rpid,
        rootRpid = 1L,
        dialogRpid = 10L,
        user = CommentUser(mid = rpid, name = "user$rpid")
    )
}
