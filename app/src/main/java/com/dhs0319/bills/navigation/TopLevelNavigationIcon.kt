package com.dhs0319.bills.navigation

import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.dhs0319.bills.core.designsystem.component.ImUnreadBadgedBox
import com.dhs0319.bills.core.model.ImUnreadBadge

@Stable
internal class TopLevelUnreadBadges(
    val dynamic: State<ImUnreadBadge>,
    val message: State<ImUnreadBadge>
)

@Composable
internal fun TopLevelNavigationIcon(
    tab: TopLevelRoute,
    selected: Boolean,
    unreadBadges: TopLevelUnreadBadges,
    modifier: Modifier = Modifier,
    contentDescription: String? = tab.label,
    tint: Color? = null
) {
    // Keep unread-count invalidation local to the icon that displays it.
    val unreadBadge = when (tab) {
        TopLevelRoute.DYNAMIC -> if (selected) ImUnreadBadge.None else unreadBadges.dynamic.value
        TopLevelRoute.MESSAGE -> unreadBadges.message.value
        TopLevelRoute.HOME, TopLevelRoute.PROFILE -> ImUnreadBadge.None
    }
    val unreadContentDescription = if (tab == TopLevelRoute.DYNAMIC && unreadBadge is ImUnreadBadge.Count) {
        "${unreadBadge.count} 条未读动态"
    } else {
        null
    }
    ImUnreadBadgedBox(
        unread = unreadBadge,
        modifier = modifier,
        unreadContentDescription = unreadContentDescription
    ) { iconModifier ->
        Icon(
            modifier = iconModifier,
            imageVector = if (selected) tab.selectedIcon else tab.icon,
            contentDescription = contentDescription,
            tint = tint ?: LocalContentColor.current
        )
    }
}
