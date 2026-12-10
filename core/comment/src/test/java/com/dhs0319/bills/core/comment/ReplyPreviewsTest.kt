package com.dhs0319.bills.core.comment

import com.bapis.bilibili.main.community.reply.v1.ReplyControl
import com.bapis.bilibili.main.community.reply.v1.ReplyInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyPreviewsTest {
    @Test
    fun `keeps the first two server previews without applying a like threshold`() {
        val selected = selectReplyPreviews(
            listOf(reply(30L, likes = 0L), reply(10L, likes = 4L), reply(20L, likes = 900L))
        )

        assertEquals(listOf(30L, 10L), selected.map { it.id })
    }

    @Test
    fun `hidden blocked invalid and duplicate replies do not occupy preview slots`() {
        val selected = selectReplyPreviews(
            listOf(
                reply(0L),
                reply(1L, invisible = true),
                reply(2L, blocked = true),
                reply(3L),
                reply(3L),
                reply(4L),
                reply(5L)
            )
        )

        assertEquals(listOf(3L, 4L), selected.map { it.id })
    }

    @Test
    fun `empty and single reply selections remain unchanged`() {
        assertTrue(selectReplyPreviews(emptyList()).isEmpty())
        assertEquals(listOf(1L), selectReplyPreviews(listOf(reply(1L))).map { it.id })
    }

    private fun reply(
        id: Long,
        likes: Long = 0L,
        invisible: Boolean = false,
        blocked: Boolean = false
    ): ReplyInfo {
        return ReplyInfo.newBuilder()
            .setId(id)
            .setLike(likes)
            .setReplyControl(
                ReplyControl.newBuilder()
                    .setInvisible(invisible)
                    .setBlocked(blocked)
                    .build()
            )
            .build()
    }
}
