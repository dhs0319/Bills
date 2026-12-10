package com.dhs0319.bills.core.comment

import com.bapis.bilibili.main.community.reply.v1.DetailListReq
import com.bapis.bilibili.main.community.reply.v1.Mode
import com.bapis.bilibili.pagination.FeedPagination
import com.dhs0319.bills.core.model.CommentSort
import com.dhs0319.bills.core.model.CommentSubject

internal fun buildReplyDetailRequest(
    subject: CommentSubject,
    rootRpid: Long,
    rpid: Long,
    sort: CommentSort,
    offset: String,
    extra: String = ""
): DetailListReq {
    return DetailListReq.newBuilder()
        .setOid(subject.oid)
        .setType(subject.type)
        .setRoot(rootRpid)
        .setRpid(rpid)
        // Request an explicit order instead of relying on the server's default mode.
        .setMode(
            when (sort) {
                CommentSort.HOT -> Mode.MAIN_LIST_HOT
                CommentSort.TIME -> Mode.MAIN_LIST_TIME
            }
        )
        .setPagination(
            FeedPagination.newBuilder()
                .setOffset(offset)
                .build()
        )
        .setExtra(extra)
        .setAdExtra("")
        .setNeedSubjectTitle(false)
        .build()
}
