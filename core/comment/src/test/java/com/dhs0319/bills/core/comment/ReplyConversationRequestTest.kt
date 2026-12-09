package com.dhs0319.bills.core.comment

import com.bapis.bilibili.main.community.reply.v1.DialogListReq
import com.dhs0319.bills.core.model.CommentSubject
import org.junit.Assert.assertEquals
import org.junit.Test

class ReplyConversationRequestTest {
    @Test
    fun `conversation requests preserve the thread and dialog on every page`() {
        listOf("", "next-dialog-page").forEach { offset ->
            val request = buildReplyConversationRequest(
                subject = CommentSubject(oid = 123L, type = 17L),
                rootRpid = 456L,
                dialogRpid = 789L,
                offset = offset,
                extra = "{\"spmid\":\"comment.detail\"}"
            )
            val sent = DialogListReq.parseFrom(request.toByteArray())

            assertEquals(123L, sent.oid)
            assertEquals(17L, sent.type)
            assertEquals(456L, sent.root)
            assertEquals(789L, sent.dialog)
            assertEquals(offset, sent.pagination.offset)
            assertEquals("{\"spmid\":\"comment.detail\"}", sent.extra)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a reply without a dialog never requests an unrelated conversation`() {
        buildReplyConversationRequest(
            subject = CommentSubject(oid = 123L, type = 1L),
            rootRpid = 456L,
            dialogRpid = 0L,
            offset = ""
        )
    }
}
