package com.dhs0319.bills.core.comment

import com.dhs0319.bills.core.model.CommentSubject

internal fun buildReplyLikeParams(
    subject: CommentSubject,
    rpid: Long,
    liked: Boolean
): Map<String, String> {
    require(subject.oid > 0L && subject.type > 0L) { "评论区信息无效" }
    require(rpid > 0L) { "评论信息无效" }
    return mapOf(
        "oid" to subject.oid.toString(),
        "type" to subject.type.toString(),
        "rpid" to rpid.toString(),
        "action" to if (liked) "1" else "0"
    )
}
