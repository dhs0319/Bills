package com.dhs0319.bills.core.im

import com.bapis.bilibili.app.im.v1.GetQuickLinkUnreadReply
import com.bapis.bilibili.app.im.v1.QuickLinkItemType
import com.bapis.bilibili.app.im.v1.Unread
import com.bapis.bilibili.app.im.v1.UnreadStyle
import com.bapis.bilibili.im.interfaces.v1.RspTotalUnread
import com.dhs0319.bills.core.model.ImNotificationBadges
import com.dhs0319.bills.core.model.ImUnreadBadge

internal fun RspTotalUnread.toImUnreadBadge(): ImUnreadBadge {
    var count = 0L
    fun add(value: Long) {
        count += value.coerceIn(0L, Long.MAX_VALUE - count)
    }

    val sessions = sessionSingleUnread
    add(sessions.followUnread)
    add(sessions.unfollowUnread)
    add(sessions.bizMsgFollowUnread)
    add(sessions.bizMsgUnfollowUnread)
    add(sessions.unfollowPushMsg.toLong())
    // 自定义未读可能同时出现在会话明细和顶层，优先取明细。
    add(sessions.customUnread.takeIf { it > 0L } ?: customUnread)

    val feed = msgFeedUnread
    add(feed.getUnreadOrDefault("reply", 0L))
    add(feed.getUnreadOrDefault("at", 0L))
    add(feed.getUnreadOrDefault("like", 0L))
    add(feed.getUnreadOrDefault("sys_msg", 0L))

    // 分类缺失时只用同一响应的总数兜底，避免把已包含的明细再加一次。
    if (!hasSessionSingleUnread() || feed.unreadCount == 0) {
        count = maxOf(count, totalUnread.toLong(), newTotalUnread.unreadCount.toLong())
    }
    return if (count > 0L) ImUnreadBadge.Count(count) else ImUnreadBadge.None
}

// 会话可能只下发数量，互动入口则以服务端指定的样式为准。
internal fun Unread.toImUnreadBadge(session: Boolean = false): ImUnreadBadge = when {
    style == UnreadStyle.UNREAD_STYLE_DOT -> ImUnreadBadge.Dot
    number <= 0L || (!session && style != UnreadStyle.UNREAD_STYLE_NUMBER) -> ImUnreadBadge.None
    session && numberShow == "•" -> ImUnreadBadge.Dot
    else -> ImUnreadBadge.Count.from(number, numberShow)
}

internal fun GetQuickLinkUnreadReply.toImNotificationBadges(): ImNotificationBadges {
    var replies: Unread? = null
    var oldReplies: Unread? = null
    var mentions: Unread? = null
    var likes: Unread? = null
    var oldLikes: Unread? = null
    var followers: Unread? = null
    for (item in itemsList) {
        when (item.itemType) {
            QuickLinkItemType.QUICK_LINK_ITEM_TYPE_REPLY -> replies = item.unread
            QuickLinkItemType.QUICK_LINK_ITEM_TYPE_OLD_REPLY -> oldReplies = item.unread
            QuickLinkItemType.QUICK_LINK_ITEM_TYPE_AT -> mentions = item.unread
            QuickLinkItemType.QUICK_LINK_ITEM_TYPE_LIKE -> likes = item.unread
            QuickLinkItemType.QUICK_LINK_ITEM_TYPE_OLD_LIKE -> oldLikes = item.unread
            QuickLinkItemType.QUICK_LINK_ITEM_TYPE_FOLLOW -> followers = item.unread
            else -> Unit
        }
    }
    return ImNotificationBadges(
        repliesAndMentions = replies?.toImUnreadBadge()
            ?: mergeUnreadBadges(oldReplies?.toImUnreadBadge(), mentions?.toImUnreadBadge()),
        likes = (likes ?: oldLikes)?.toImUnreadBadge() ?: ImUnreadBadge.None,
        followers = followers?.toImUnreadBadge() ?: ImUnreadBadge.None
    )
}

private fun mergeUnreadBadges(reply: ImUnreadBadge?, mention: ImUnreadBadge?): ImUnreadBadge = when {
    reply == ImUnreadBadge.Dot || mention == ImUnreadBadge.Dot -> ImUnreadBadge.Dot
    reply is ImUnreadBadge.Count && mention is ImUnreadBadge.Count -> {
        val count = reply.count + mention.count.coerceAtMost(Long.MAX_VALUE - reply.count)
        ImUnreadBadge.Count(count)
    }
    reply is ImUnreadBadge.Count -> reply
    mention is ImUnreadBadge.Count -> mention
    else -> ImUnreadBadge.None
}
