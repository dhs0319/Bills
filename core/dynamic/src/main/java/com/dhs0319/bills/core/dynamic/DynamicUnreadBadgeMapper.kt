package com.dhs0319.bills.core.dynamic

import com.bapis.bilibili.app.dynamic.v1.DynRedBadge
import com.bapis.bilibili.app.dynamic.v1.DynRedReply
import com.dhs0319.bills.core.model.ImUnreadBadge

internal fun DynRedReply.toDynamicUnreadBadge(): ImUnreadBadge {
    // An explicit current badge, including an empty one, supersedes legacy data.
    if (redStyle.hasBadge()) return redStyle.badge.toUnreadBadge()

    when (redType) {
        "no_point" -> return ImUnreadBadge.None
        "point" -> return ImUnreadBadge.Dot
    }

    val text = if (redStyle.cornerType == TEXT_CORNER_TYPE) redStyle.cornerMark.trim() else ""
    val count = dynRedItem.count.takeIf { it > 0L } ?: text.toBadgeCount()
    return count?.toUnreadBadge(text) ?: ImUnreadBadge.None
}

private fun DynRedBadge.toUnreadBadge(): ImUnreadBadge {
    val count = number.takeIf { it > 0L } ?: text.toBadgeCount()
    return when {
        count != null -> count.toUnreadBadge(text.trim())
        // Keep non-numeric update hints visible as dots.
        type > 0 && type != NUMERIC_BADGE_TYPE -> ImUnreadBadge.Dot
        else -> ImUnreadBadge.None
    }
}

private fun Long.toUnreadBadge(text: String): ImUnreadBadge.Count = ImUnreadBadge.Count(
    count = this,
    text = text.ifBlank { if (this > 99L) "99+" else toString() }
)

private fun String.toBadgeCount(): Long? = trim().removeSuffix("+").toLongOrNull()
    ?.takeIf { it > 0L }

private const val TEXT_CORNER_TYPE = 1
private const val NUMERIC_BADGE_TYPE = 5
