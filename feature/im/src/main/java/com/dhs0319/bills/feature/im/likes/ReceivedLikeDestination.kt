package com.dhs0319.bills.feature.im.likes

import com.dhs0319.bills.core.im.commentLink
import com.dhs0319.bills.core.model.PUBLISHED_RECORD_KIND_COMMENT
import com.dhs0319.bills.core.model.PublishedRecord
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.core.model.WebLinkParser
import com.dhs0319.bills.core.model.WebLinkTarget
import com.dhs0319.bills.core.model.im.ReceivedLikeItem

internal sealed interface ReceivedLikeDestination {
    data class Comment(val record: PublishedRecord) : ReceivedLikeDestination
    data class Content(val target: WebLinkTarget) : ReceivedLikeDestination
    data class Dynamic(val id: String) : ReceivedLikeDestination
}

internal fun ReceivedLikeItem.destination(): ReceivedLikeDestination? {
    val link = VideoTargetTool.ParsedUri(nativeUri)
    val contentTarget = WebLinkParser.parse(link)
    val comment = link.commentLink(originId, contentTarget)
    if (bizType == "reply" || comment?.rootId != null || comment?.replyId != null) {
        if (comment == null || comment.oid <= 0L) return null
        val replyId = comment.replyId ?: itemId.takeIf { bizType == "reply" && it > 0L }
            ?: comment.rootId ?: return null
        return commentDestination(comment.oid, comment.type, comment.rootId ?: replyId, replyId)
    }
    link.dynamicId()?.let { return ReceivedLikeDestination.Dynamic(it.toString()) }
    return when (contentTarget) {
        is WebLinkTarget.ToVideo, is WebLinkTarget.ToLive, is WebLinkTarget.ToSpace ->
            ReceivedLikeDestination.Content(contentTarget)
        WebLinkTarget.External, WebLinkTarget.Stay -> null
    }
}

private fun ReceivedLikeItem.commentDestination(
    subjectId: Long, subjectType: Long, rootId: Long, replyId: Long
) = ReceivedLikeDestination.Comment(
    PublishedRecord(
        key = "received_like:$key:$replyId",
        kind = PUBLISHED_RECORD_KIND_COMMENT,
        itemId = replyId,
        targetId = subjectId,
        targetType = subjectType,
        // 点赞用户不是原评论作者。
        senderMid = 0L,
        senderName = "",
        senderAvatar = "",
        content = coverText,
        ctime = msgTime,
        rootId = rootId
    )
)
