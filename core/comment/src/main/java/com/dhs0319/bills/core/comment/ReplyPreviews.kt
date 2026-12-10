package com.dhs0319.bills.core.comment

import com.bapis.bilibili.main.community.reply.v1.ReplyInfo

internal fun selectReplyPreviews(replies: List<ReplyInfo>): List<ReplyInfo> {
    // MainList already supplies the preview selection and order; do not rank by likes.
    return replies.asSequence()
        .filter { it.id > 0L && !it.replyControl.invisible && !it.replyControl.blocked }
        .distinctBy { it.id }
        .take(2)
        .toList()
}
