package com.dhs0319.bills.feature.im.feed

import com.dhs0319.bills.core.model.im.MsgFeedItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MsgFeedDestinationTest {
    private val item = MsgFeedItem(
        msgId = 1, msgTime = 100, msgType = "ReplyMsg", users = emptyList(), coverImage = null,
        subjectId = 123, rootId = 456, sourceId = 789, businessId = 1,
        sourceContent = "回复", rootReplyContent = "", targetReplyContent = ""
    )

    @Test fun replyAndMentionKeepThreadAndTargetSeparate() {
        for (message in listOf(item, item.copy(msgType = "AtMsg"))) {
            val record = requireNotNull(message.toPublishedRecord())
            assertEquals(123L, record.targetId)
            assertEquals(456L, record.rootId)
            assertEquals(789L, record.itemId)
            assertEquals(456L, message.copy(sourceId = 0).toPublishedRecord()?.itemId)
        }
    }

    @Test fun incompleteMessagesCannotOpenInvalidDetails() {
        assertNull(item.copy(subjectId = 0).toPublishedRecord())
        assertNull(item.copy(businessId = 0).toPublishedRecord())
        assertNull(item.copy(rootId = 0, sourceId = 0).toPublishedRecord())
    }
}
