package com.dhs0319.bills.feature.comment.thread

import com.dhs0319.bills.core.model.CommentReply
import com.dhs0319.bills.core.model.CommentUser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentConversationAvailabilityTest {
    @Test
    fun `independent replies do not expose conversations just because the thread has many replies`() {
        val root = reply(rpid = 1L, dialogRpid = 0L).copy(replyCount = 14L)
        val thread = CommentThreadState(
            rootRpid = root.rpid,
            root = root,
            count = root.replyCount,
            items = listOf(
                reply(rpid = 10L, dialogRpid = 10L),
                reply(rpid = 20L, dialogRpid = 20L),
                reply(rpid = 30L, dialogRpid = 30L)
            )
        )

        assertTrue(thread.items.none { it.hasConversation })
    }

    @Test
    fun `only replies belonging to another conversation start expose the entry`() {
        val first = reply(rpid = 10L, dialogRpid = 10L)
        val continuation = reply(rpid = 20L, dialogRpid = 10L).copy(parentRpid = first.rpid)
        val independent = reply(rpid = 30L, dialogRpid = 30L)

        // Child replies commonly have count == 0 even when they belong to a real dialog.
        assertEquals(0L, continuation.replyCount)
        assertEquals(listOf(20L), listOf(first, continuation, independent).filter { it.hasConversation }.map { it.rpid })
    }

    @Test
    fun `missing or invalid identifiers cannot open conversations`() {
        assertFalse(reply(rpid = 10L, dialogRpid = 0L).hasConversation)
        assertFalse(reply(rpid = 10L, dialogRpid = -1L).hasConversation)
        assertFalse(reply(rpid = 0L, dialogRpid = 10L).hasConversation)
    }

    @Test
    fun `conversation identifiers keep their full long precision`() {
        val id = 9_123_456_789_012L

        assertFalse(reply(rpid = id, dialogRpid = id).hasConversation)
        assertTrue(reply(rpid = id + 1L, dialogRpid = id).hasConversation)
    }

    private fun reply(rpid: Long, dialogRpid: Long) = CommentReply(
        rpid = rpid,
        rootRpid = 1L,
        parentRpid = 1L,
        dialogRpid = dialogRpid,
        user = CommentUser(mid = 100L, name = "回复用户")
    )
}
