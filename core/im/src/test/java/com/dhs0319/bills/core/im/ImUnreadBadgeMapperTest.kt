package com.dhs0319.bills.core.im

import com.bapis.bilibili.app.im.v1.GetQuickLinkUnreadReply
import com.bapis.bilibili.app.im.v1.QuickLinkItemType
import com.bapis.bilibili.app.im.v1.QuickLinkItemType.QUICK_LINK_ITEM_TYPE_AT
import com.bapis.bilibili.app.im.v1.QuickLinkItemType.QUICK_LINK_ITEM_TYPE_FOLLOW
import com.bapis.bilibili.app.im.v1.QuickLinkItemType.QUICK_LINK_ITEM_TYPE_LIKE
import com.bapis.bilibili.app.im.v1.QuickLinkItemType.QUICK_LINK_ITEM_TYPE_OLD_LIKE
import com.bapis.bilibili.app.im.v1.QuickLinkItemType.QUICK_LINK_ITEM_TYPE_OLD_REPLY
import com.bapis.bilibili.app.im.v1.QuickLinkItemType.QUICK_LINK_ITEM_TYPE_REPLY
import com.bapis.bilibili.app.im.v1.QuickLinkItemType.QUICK_LINK_ITEM_TYPE_SYSTEM
import com.bapis.bilibili.app.im.v1.QuickLinkUnreadItem
import com.bapis.bilibili.app.im.v1.Unread
import com.bapis.bilibili.app.im.v1.UnreadStyle
import com.bapis.bilibili.im.interfaces.v1.MsgFeedUnreadRsp
import com.bapis.bilibili.im.interfaces.v1.NewTotalUnread
import com.bapis.bilibili.im.interfaces.v1.RspTotalUnread
import com.bapis.bilibili.im.interfaces.v1.SessionSingleUnreadRsp
import com.bapis.bilibili.im.interfaces.v1.SysMsgInterfaceLastMsgRsp
import com.dhs0319.bills.core.model.ImNotificationBadges
import com.dhs0319.bills.core.model.ImUnreadBadge
import org.junit.Assert.assertEquals
import org.junit.Test

class ImUnreadBadgeMapperTest {
    @Test
    fun sessionKeepsDotAndFallsBackToPositiveNumberWithoutStyle() {
        val unread = Unread.newBuilder().setNumber(100)
        assertEquals(ImUnreadBadge.None, unread.build().toImUnreadBadge())
        assertEquals(ImUnreadBadge.Count(100, "99+"), unread.build().toImUnreadBadge(session = true))
        unread.setNumberShow("•")
        assertEquals(ImUnreadBadge.Dot, unread.build().toImUnreadBadge(session = true))
        unread.setStyle(UnreadStyle.UNREAD_STYLE_DOT).setNumber(0).clearNumberShow()
        assertEquals(ImUnreadBadge.Dot, unread.build().toImUnreadBadge(session = true))
        assertEquals(ImUnreadBadge.None, Unread.getDefaultInstance().toImUnreadBadge(session = true))
    }

    @Test
    fun countsSessionAndFeedDetailsOnceWhenReportedTotalIsLower() {
        val reply = RspTotalUnread.newBuilder()
            .setSessionSingleUnread(
                SessionSingleUnreadRsp.newBuilder()
                    .setFollowUnread(5)
                    .setUnfollowPushMsg(1)
                    .setCustomUnread(3)
            )
            .setCustomUnread(3)
            .setMsgFeedUnread(MsgFeedUnreadRsp.newBuilder().putUnread("reply", 1))
            .setTotalUnread(9)
            .build()

        assertEquals(ImUnreadBadge.Count(10, "10"), reply.toImUnreadBadge())
    }

    @Test
    fun sumsOnlySelectedCategoriesAndKeepsFullCountAbove99() {
        val reply = RspTotalUnread.newBuilder()
            .setSessionSingleUnread(
                SessionSingleUnreadRsp.newBuilder()
                    .setUnfollowUnread(90)
                    .setBizMsgFollowUnread(2)
                    .setBizMsgUnfollowUnread(3)
                    .setDustbinUnread(15)
            )
            .setMsgFeedUnread(
                MsgFeedUnreadRsp.newBuilder()
                    .putUnread("at", 1)
                    .putUnread("like", 2)
                    .putUnread("sys_msg", 3)
                    .putUnread("total", 6)
            )
            .setSysMsgInterfaceLastMsg(SysMsgInterfaceLastMsgRsp.newBuilder().setUnread(3))
            .setTotalUnread(116)
            .build()

        assertEquals(ImUnreadBadge.Count(101, "99+"), reply.toImUnreadBadge())
    }

    @Test
    fun usesSameResponseTotalsWhenDetailsAreMissing() {
        val reply = RspTotalUnread.newBuilder()
            .setSessionSingleUnread(SessionSingleUnreadRsp.newBuilder().setFollowUnread(5))
            .setTotalUnread(8)
            .build()
        assertEquals(ImUnreadBadge.Count(8, "8"), reply.toImUnreadBadge())

        val summary = RspTotalUnread.newBuilder()
            .setNewTotalUnread(NewTotalUnread.newBuilder().setUnreadCount(9))
            .build()
        assertEquals(ImUnreadBadge.Count(9, "9"), summary.toImUnreadBadge())
    }

    @Test
    fun preservesAvailableDetailsWithoutTotalsAndHidesEmptyBadge() {
        val reply = RspTotalUnread.newBuilder()
            .setCustomUnread(3)
            .setMsgFeedUnread(MsgFeedUnreadRsp.newBuilder().putUnread("at", 1))
            .build()
        assertEquals(ImUnreadBadge.Count(4, "4"), reply.toImUnreadBadge())
        assertEquals(ImUnreadBadge.None, RspTotalUnread.getDefaultInstance().toImUnreadBadge())
    }

    @Test
    fun mapsCurrentEntriesWithoutDoubleCountingLegacyItems() {
        val result = GetQuickLinkUnreadReply.newBuilder()
            .addItems(count(QUICK_LINK_ITEM_TYPE_REPLY, 103, "99+"))
            .addItems(count(QUICK_LINK_ITEM_TYPE_OLD_REPLY, 71))
            .addItems(count(QUICK_LINK_ITEM_TYPE_AT, 32))
            .addItems(item(QUICK_LINK_ITEM_TYPE_LIKE, Unread.getDefaultInstance()))
            .addItems(count(QUICK_LINK_ITEM_TYPE_OLD_LIKE, 8))
            .addItems(
                item(
                    QUICK_LINK_ITEM_TYPE_FOLLOW,
                    Unread.newBuilder().setStyle(UnreadStyle.UNREAD_STYLE_DOT).build()
                )
            )
            .addItems(count(QUICK_LINK_ITEM_TYPE_SYSTEM, 1))
            .build()
            .toImNotificationBadges()

        assertEquals(
            ImNotificationBadges(
                repliesAndMentions = ImUnreadBadge.Count(103, "99+"),
                followers = ImUnreadBadge.Dot
            ),
            result
        )
    }

    @Test
    fun combinesLegacyRepliesAndMentionsWhenTheCurrentEntryIsMissing() {
        val result = GetQuickLinkUnreadReply.newBuilder()
            .addItems(count(QUICK_LINK_ITEM_TYPE_OLD_REPLY, 75))
            .addItems(count(QUICK_LINK_ITEM_TYPE_AT, 33))
            .addItems(count(QUICK_LINK_ITEM_TYPE_OLD_LIKE, 4))
            .build()
            .toImNotificationBadges()

        assertEquals(
            ImNotificationBadges(
                repliesAndMentions = ImUnreadBadge.Count(108, "99+"),
                likes = ImUnreadBadge.Count(4, "4")
            ),
            result
        )
    }

    private fun count(type: QuickLinkItemType, count: Long, text: String = "") = item(
        type,
        Unread.newBuilder()
            .setStyle(UnreadStyle.UNREAD_STYLE_NUMBER)
            .setNumber(count)
            .setNumberShow(text)
            .build()
    )

    private fun item(type: QuickLinkItemType, unread: Unread): QuickLinkUnreadItem =
        QuickLinkUnreadItem.newBuilder().setItemType(type).setUnread(unread).build()
}
