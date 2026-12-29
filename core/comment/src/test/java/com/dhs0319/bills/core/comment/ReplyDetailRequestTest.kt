package com.dhs0319.bills.core.comment

import com.bapis.bilibili.main.community.reply.v1.DetailListReq
import com.dhs0319.bills.core.model.CommentSort
import com.dhs0319.bills.core.model.CommentSubject
import org.junit.Assert.assertEquals
import org.junit.Test

class ReplyDetailRequestTest {
    private val subject = CommentSubject(oid = 123L, type = 1L)

    @Test
    fun `heat sorting is explicit on the first page and subsequent pages`() {
        listOf("", "next-heat-page").forEach { offset ->
            val request = buildReplyDetailRequest(
                subject = subject,
                rootRpid = 456L,
                rpid = 456L,
                sort = CommentSort.HOT,
                offset = offset
            )
            val sent = DetailListReq.parseFrom(request.toByteArray())

            // DetailList's wire value for heat is 3; 0 lets the server choose an order.
            assertEquals(3, sent.modeValue)
            assertEquals(offset, sent.pagination.offset)
        }
    }

    @Test
    fun `time sorting never sends the heat mode when loading reply pages`() {
        listOf("", "next-time-page").forEach { offset ->
            val request = buildReplyDetailRequest(
                subject = subject,
                rootRpid = 456L,
                rpid = 789L,
                sort = CommentSort.TIME,
                offset = offset
            )
            val sent = DetailListReq.parseFrom(request.toByteArray())

            assertEquals(2, sent.modeValue)
            assertEquals(123L, sent.oid)
            assertEquals(1L, sent.type)
            assertEquals(456L, sent.root)
            assertEquals(789L, sent.rpid)
            assertEquals(offset, sent.pagination.offset)
        }
    }
}
