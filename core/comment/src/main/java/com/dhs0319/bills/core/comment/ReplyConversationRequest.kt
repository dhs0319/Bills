package com.dhs0319.bills.core.comment

import com.bapis.bilibili.main.community.reply.v1.DialogListReq
import com.bapis.bilibili.pagination.FeedPagination
import com.dhs0319.bills.core.model.CommentSubject

internal fun buildReplyConversationRequest(
    subject: CommentSubject,
    rootRpid: Long,
    dialogRpid: Long,
    offset: String,
    extra: String = ""
): DialogListReq {
    require(rootRpid > 0L && dialogRpid > 0L) { "缺少对话信息" }
    return DialogListReq.newBuilder()
        .setOid(subject.oid)
        .setType(subject.type)
        .setRoot(rootRpid)
        .setDialog(dialogRpid)
        .setPagination(FeedPagination.newBuilder().setOffset(offset).build())
        .setExtra(extra)
        .setAdExtra("")
        .build()
}
