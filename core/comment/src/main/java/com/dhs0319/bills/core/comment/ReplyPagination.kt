package com.dhs0319.bills.core.comment

internal fun nextReplyOffset(next: String, current: String, isEnd: Boolean): String? =
    next.takeIf { !isEnd && it.isNotBlank() && it != current }
