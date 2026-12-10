package com.dhs0319.bills.feature.comment

import com.dhs0319.bills.core.model.CommentReply
import com.dhs0319.bills.core.model.CommentSubject
import com.dhs0319.bills.core.model.CommentUser
import com.dhs0319.bills.feature.comment.thread.CommentConversationState
import com.dhs0319.bills.feature.comment.thread.CommentThreadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentReplyLikesTest {
    private val child = CommentReply(
        rpid = 20L,
        message = "回复内容",
        translatedMessage = "translated",
        likeCount = 3L,
        replyCount = 2L,
        user = CommentUser(2L, "回复用户")
    )
    private val root = CommentReply(
        rpid = 10L,
        likeCount = 9L,
        topLabel = "置顶",
        user = CommentUser(1L, "评论用户"),
        previewReplies = listOf(child)
    )
    private val other = CommentReply(rpid = 30L, likeCount = 5L, user = CommentUser(3L, "其他用户"))
    private val state = CommentUiState(
        subject = CommentSubject(123L, 1L),
        currentMid = 99L,
        items = listOf(root, other),
        threadPane = CommentThreadState(rootRpid = root.rpid, root = root, items = listOf(child)),
        conversationPane = CommentConversationState(
            rootRpid = root.rpid,
            dialogRpid = child.rpid,
            selectedReply = child,
            items = listOf(child, other),
            nextOffset = "next-page"
        )
    )

    @Test
    fun `liking and unliking changes the count once and never below zero`() {
        assertEquals(CommentReplyLikeState(true, 4L), child.likeState().toggled())
        assertEquals(child.likeState(), child.likeState().toggled().toggled())
        assertEquals(CommentReplyLikeState(false, 0L), CommentReplyLikeState(true, 0L).toggled())
    }

    @Test
    fun `likes update main comments previews detail and conversation together`() {
        val likes = mapOf(root.rpid to root.likeState().toggled(), child.rpid to child.likeState().toggled())
        val next = state.withReplyLikes(likes)
        val thread = requireNotNull(next.threadPane)
        val conversation = requireNotNull(next.conversationPane)

        listOf(next.items.first(), thread.root).forEach { reply ->
            assertTrue(reply.isLiked)
            assertEquals(10L, reply.likeCount)
            assertEquals("置顶", reply.topLabel)
        }
        listOf(
            next.items.first().previewReplies.single(),
            thread.root.previewReplies.single(),
            thread.items.single(),
            conversation.selectedReply,
            conversation.items.first()
        ).forEach { reply ->
            assertTrue(reply.isLiked)
            assertEquals(4L, reply.likeCount)
            assertEquals(child.message, reply.message)
            assertEquals(child.translatedMessage, reply.translatedMessage)
            assertEquals(child.replyCount, reply.replyCount)
        }
        assertSame(other, next.items.last())
        assertSame(other, conversation.items.last())
        assertEquals("next-page", conversation.nextOffset)
        assertSame(next, next.withReplyLikes(likes))
    }

    @Test
    fun `unchanged likes and unknown replies keep the original state`() {
        assertSame(state, state.withReplyLikes(mapOf(child.rpid to child.likeState())))
        assertSame(state, state.withReplyLikes(mapOf(999L to CommentReplyLikeState(true, 1L))))
        assertSame(state, state.withoutReplyLikeSelections())
    }

    @Test
    fun `liking a main comment preserves unrelated panes lists and previews`() {
        val next = state.withReplyLikes(mapOf(root.rpid to root.likeState().toggled()))

        assertSame(state.threadPane?.items, next.threadPane?.items)
        assertSame(state.conversationPane, next.conversationPane)
        assertSame(root.previewReplies, next.items.first().previewReplies)
        assertSame(other, next.items.last())
    }

    @Test
    fun `a page overlay replaces only replies whose like values changed`() {
        val replies = List(2_000) { index -> other.copy(rpid = index.toLong()) }
        val likes = mapOf(1_000L to CommentReplyLikeState(true, 6L))
        val next = replies.withReplyLikes(likes)

        assertTrue(next[1_000].isLiked)
        assertEquals(6L, next[1_000].likeCount)
        replies.indices.filter { it != 1_000 }.forEach { assertSame(replies[it], next[it]) }
        assertSame(next, next.withReplyLikes(likes))
        assertFalse(replies[1_000].isLiked)
    }

    @Test
    fun `a failed request restores the original flags and exact counts in all lists`() {
        val likes = mapOf(root.rpid to root.likeState().toggled(), child.rpid to child.likeState().toggled())
        val original = mapOf(root.rpid to root.likeState(), child.rpid to child.likeState())

        assertEquals(state, state.withReplyLikes(likes).withReplyLikes(original))
        val zeroCount = state.withReplyLikes(mapOf(child.rpid to CommentReplyLikeState(true, 0L)))
        val optimistic = zeroCount.withReplyLikes(mapOf(child.rpid to CommentReplyLikeState(false, 0L)))
        assertEquals(zeroCount, optimistic.withReplyLikes(mapOf(child.rpid to CommentReplyLikeState(true, 0L))))
    }

    @Test
    fun `late pages keep the local like without losing new server content`() {
        val refreshed = child.copy(message = "服务器更新的正文", translatedMessage = "new translation")
        val loaded = state.copy(threadPane = state.threadPane?.copy(items = listOf(refreshed)))
            .withReplyLikes(mapOf(child.rpid to CommentReplyLikeState(true, 4L)))
        val reply = requireNotNull(loaded.threadPane).items.single()

        assertTrue(reply.isLiked)
        assertEquals(4L, reply.likeCount)
        assertEquals(refreshed.message, reply.message)
        assertEquals(refreshed.translatedMessage, reply.translatedMessage)
    }

    @Test
    fun `account changes clear selections while keeping like counts`() {
        val liked = state.withReplyLikes(mapOf(root.rpid to CommentReplyLikeState(true, 10L), child.rpid to CommentReplyLikeState(true, 4L)))
        val cleared = liked.withoutReplyLikeSelections()

        assertFalse(cleared.items.first().isLiked)
        assertEquals(10L, cleared.items.first().likeCount)
        assertFalse(cleared.items.first().previewReplies.single().isLiked)
        assertFalse(requireNotNull(cleared.threadPane).items.single().isLiked)
        assertFalse(requireNotNull(cleared.conversationPane).selectedReply.isLiked)
        assertEquals(4L, requireNotNull(cleared.conversationPane).items.first().likeCount)
    }
}
