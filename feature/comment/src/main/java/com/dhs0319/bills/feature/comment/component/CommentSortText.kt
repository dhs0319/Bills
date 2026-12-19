package com.dhs0319.bills.feature.comment.component

import com.dhs0319.bills.core.model.CommentSort

internal fun commentSortText(sort: CommentSort): String = when (sort) {
    CommentSort.HOT -> "按热度"
    CommentSort.TIME -> "按时间"
}
