package com.dhs0319.bills.core.comment

import com.dhs0319.bills.core.model.CommentSubject
import org.junit.Assert.assertEquals
import org.junit.Test

class ReplyLikeRequestTest {
    @Test
    fun `like and unlike use explicit actions for the same comment`() {
        val subject = CommentSubject(oid = 123L, type = 1L)
        val like = buildReplyLikeParams(subject, rpid = 456L, liked = true)
        val unlike = buildReplyLikeParams(subject, rpid = 456L, liked = false)

        assertEquals(mapOf("oid" to "123", "type" to "1", "rpid" to "456", "action" to "1"), like)
        assertEquals(like + ("action" to "0"), unlike)
    }

    @Test
    fun `dynamic comments preserve their subject type and long identifiers`() {
        val params = buildReplyLikeParams(
            subject = CommentSubject(oid = 9_123_456_789_012L, type = 17L),
            rpid = 8_123_456_789_012L,
            liked = true
        )

        assertEquals("9123456789012", params["oid"])
        assertEquals("17", params["type"])
        assertEquals("8123456789012", params["rpid"])
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid comment ids are rejected before sending`() {
        buildReplyLikeParams(CommentSubject(oid = 123L, type = 1L), rpid = 0L, liked = true)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid subjects are rejected before sending`() {
        buildReplyLikeParams(CommentSubject(oid = 0L, type = 1L), rpid = 456L, liked = true)
    }
}
