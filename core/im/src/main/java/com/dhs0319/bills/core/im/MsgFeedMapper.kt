package com.dhs0319.bills.core.im

import com.bapis.bilibili.im.gateway.interfaces.v1.MsgFeedMsgCard
import com.dhs0319.bills.core.common.media.httpsImageUrlOrNull
import com.dhs0319.bills.core.model.CommentSubjectTool
import com.dhs0319.bills.core.model.User
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.core.model.im.MsgFeedItem
import com.dhs0319.bills.core.model.WebLinkParser
import com.dhs0319.bills.core.model.WebLinkTarget

data class CommentLink(val type: Long, val oid: Long, val rootId: Long?, val replyId: Long?)

fun VideoTargetTool.ParsedUri.commentLink(
    originId: Long = 0L,
    content: WebLinkTarget = WebLinkParser.parse(this)
): CommentLink? {
    val uri = parsed ?: return null
    fun String.id() = toLongOrNull()?.takeIf { it > 0L }
    // 扫码账号的消息可能直接指向评论线程，最后一段是根评论 ID。
    if (uri.scheme == "bilibili" && uri.host == "comment") {
        val parts = uri.rawPath.orEmpty().trimEnd('/').split('/')
        if (parts.size != 5 || parts[1] != "detail") return null
        return CommentLink(
            parts[2].id() ?: return null,
            parts[3].id() ?: return null,
            parts[4].id() ?: return null,
            arg("anchor")?.id()
        )
    }

    val type: Long
    val oid: Long
    if (content is WebLinkTarget.ToVideo) {
        type = CommentSubjectTool.TYPE_VIDEO
        val aid = when (val target = content.target) {
            is VideoTarget.Ugc -> target.aid
            is VideoTarget.Pgc -> target.aid
            is VideoTarget.Pugv -> target.aid
        }
        oid = aid.takeIf { it > 0L } ?: originId.takeIf { it > 0L } ?: 0L
    } else {
        oid = dynamicId() ?: return null
        type = arg("comment_type")?.id() ?: CommentSubjectTool.TYPE_DYNAMIC
    }
    return CommentLink(type, oid, arg("comment_root_id")?.id(), arg("comment_secondary_id")?.id())
}

internal fun MsgFeedMsgCard.toMsgFeedItem(): MsgFeedItem? {
    val msg = when {
        msgItem.hasReplyCard() -> msgItem.replyCard.replyMsg
        msgItem.hasAtCard() -> msgItem.atCard.atMsg
        else -> return null
    }
    val biz = if (msgItem.hasReplyCard()) msgItem.replyCard.replyBiz else null
    val subjectId = biz?.subjectId ?: msgItem.atCard.atBiz.subjectId
    val rootId = biz?.rootId ?: msgItem.atCard.atBiz.rootId
    val sourceId = biz?.sourceId ?: msgItem.atCard.atBiz.sourceId

    // 完整的业务字段不需要再解析链接。旧版视频、动态链接仍可补齐缺失的评论区 ID。
    val detail = if (subjectId <= 0L || msg.businessId <= 0L || rootId <= 0L || sourceId <= 0L) {
        VideoTargetTool.ParsedUri(msg.nativeUri).commentLink()
    } else null
    return MsgFeedItem(
        msgId = msgId,
        msgTime = msgTime.takeIf { it > 0L } ?: msg.msgTime,
        msgType = msgType.name,
        users = msg.usersList.map { User(it.mid, it.nickname, it.avatar.httpsImageUrlOrNull().orEmpty()) },
        coverImage = msg.coverImage.httpsImageUrlOrNull(),
        subjectId = subjectId.takeIf { it > 0L } ?: detail?.oid ?: 0L,
        rootId = rootId.takeIf { it > 0L } ?: detail?.rootId ?: 0L,
        sourceId = sourceId.takeIf { it > 0L }
            ?: detail?.replyId ?: 0L,
        businessId = msg.businessId.takeIf { it > 0L } ?: detail?.type ?: 0L,
        sourceContent = biz?.sourceContent ?: msgItem.atCard.atBiz.sourceContent,
        rootReplyContent = biz?.rootReplyContent.orEmpty(),
        targetReplyContent = biz?.targetReplyContent.orEmpty()
    )
}
