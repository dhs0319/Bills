package com.dhs0319.bills.core.model

import androidx.compose.runtime.Immutable

@Immutable
sealed interface ImUnreadBadge {
    data object None : ImUnreadBadge
    data object Dot : ImUnreadBadge
    data class Count(
        val count: Long,
        val text: String = if (count > 99L) "99+" else count.toString()
    ) : ImUnreadBadge {
        companion object {
            fun from(count: Long, text: String): Count =
                if (text.isBlank()) Count(count) else Count(count, text)
        }
    }
}

@Immutable
data class ImNotificationBadges(
    val repliesAndMentions: ImUnreadBadge = ImUnreadBadge.None,
    val likes: ImUnreadBadge = ImUnreadBadge.None,
    val followers: ImUnreadBadge = ImUnreadBadge.None
)
