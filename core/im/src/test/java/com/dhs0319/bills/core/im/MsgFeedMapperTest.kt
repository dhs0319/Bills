package com.dhs0319.bills.core.im

import com.bapis.bilibili.im.gateway.interfaces.v1.AtBiz
import com.bapis.bilibili.im.gateway.interfaces.v1.AtCard
import com.bapis.bilibili.im.gateway.interfaces.v1.CommonMsgCard
import com.bapis.bilibili.im.gateway.interfaces.v1.MsgFeedMsgCard
import com.bapis.bilibili.im.gateway.interfaces.v1.MsgItem
import com.bapis.bilibili.im.gateway.interfaces.v1.ReplyBiz
import com.bapis.bilibili.im.gateway.interfaces.v1.ReplyCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MsgFeedMapperTest {
    private val link = "bilibili://comment/detail/1/123/456?anchor=789&scene=1&title=test"

    @Test fun replyUsesSubjectInsteadOfLastPathSegment() {
        val biz = ReplyBiz.newBuilder().setSubjectId(123).setRootId(456).setSourceId(789)
            .setSourceContent("回复").setRootReplyContent("根评论").setTargetReplyContent("目标").build()
        for (url in listOf(link, "", "bilibili://video/123")) {
            val item = reply(url, biz)
            assertEquals(123L, item.subjectId)
            assertEquals(1L, item.businessId)
            assertEquals(456L, item.rootId)
            assertEquals(789L, item.sourceId)
            assertEquals("回复", item.sourceContent)
            assertEquals("根评论", item.rootReplyContent)
            assertEquals("目标", item.targetReplyContent)
        }
    }

    @Test fun mentionPreservesStructuredIdsWithoutLink() {
        val at = AtCard.newBuilder()
            .setAtMsg(CommonMsgCard.newBuilder().setBusinessId(17))
            .setAtBiz(AtBiz.newBuilder().setSubjectId(123).setRootId(456).setSourceId(789).setSourceContent("提及"))
        val item = requireNotNull(MsgFeedMsgCard.newBuilder().setMsgItem(MsgItem.newBuilder().setAtCard(at))
            .build().toMsgFeedItem())
        assertEquals(17L, item.businessId)
        assertEquals(123L, item.subjectId)
        assertEquals(456L, item.rootId)
        assertEquals(789L, item.sourceId)
        assertEquals("提及", item.sourceContent)
    }

    @Test fun missingFieldsUseDetailPathOrLegacyVideoLink() {
        val item = reply(link, type = 0)
        assertEquals(123L, item.subjectId)
        assertEquals(1L, item.businessId)
        assertEquals(456L, item.rootId)
        assertEquals(789L, item.sourceId)
        assertEquals(123L, reply("bilibili://video/123?comment_root_id=456").subjectId)
        assertEquals(0L, reply("bilibili://comment/detail/1/invalid/456").subjectId)
        assertNull(MsgFeedMsgCard.getDefaultInstance().toMsgFeedItem())
    }

    @Test fun legacyLinksOnlySupplyMissingIdsFromKnownSubjects() {
        val url = "bilibili://video/123?comment_root_id=456&comment_secondary_id=789"
        val item = reply(url, ReplyBiz.newBuilder().setSourceId(999).build(), type = 0)
        assertEquals(123L, item.subjectId)
        assertEquals(456L, item.rootId)
        assertEquals(999L, item.sourceId)
        assertEquals(1L, item.businessId)
        val dynamic = reply("https://t.bilibili.com/123?comment_root_id=456&comment_secondary_id=789", type = 0)
        assertEquals(17L, dynamic.businessId)
        assertEquals(789L, dynamic.sourceId)
        assertEquals(456L, dynamic.rootId)
        for (bad in listOf("bilibili://space/123", "bilibili://live/123", "https://example.invalid/123")) {
            assertEquals(0L, reply("$bad?comment_root_id=456").subjectId)
        }
    }

    private fun reply(url: String, biz: ReplyBiz = ReplyBiz.getDefaultInstance(), type: Long = 1L) =
        requireNotNull(MsgFeedMsgCard.newBuilder().setMsgItem(MsgItem.newBuilder().setReplyCard(
            ReplyCard.newBuilder().setReplyBiz(biz)
                .setReplyMsg(CommonMsgCard.newBuilder().setNativeUri(url).setBusinessId(type))
        )).build().toMsgFeedItem())
}
