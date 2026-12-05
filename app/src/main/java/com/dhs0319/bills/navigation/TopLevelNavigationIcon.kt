package com.dhs0319.bills.navigation

import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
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
    tint: Color? = null,
    animatedTint: ColorProducer? = null
) {
    // Keep unread-count invalidation local to the icon that displays it.
    val unreadBadge = when (tab) {
        TopLevelRoute.DYNAMIC -> if (selected) ImUnreadBadge.None else unreadBadges.dynamic.value
        TopLevelRoute.MESSAGE -> unreadBadges.message.value
        TopLevelRoute.HOME, TopLevelRoute.PROFILE -> ImUnreadBadge.None
    }
    val unreadContentDescription = if (tab == TopLevelRoute.DYNAMIC) {
        when (unreadBadge) {
            is ImUnreadBadge.Count -> "${unreadBadge.count} 条未读动态"
            ImUnreadBadge.Dot -> "有未读动态"
            ImUnreadBadge.None -> null
        }
    } else {
        null
    }
    ImUnreadBadgedBox(
        unread = unreadBadge,
        modifier = modifier,
        unreadContentDescription = unreadContentDescription
    ) { iconModifier ->
        val vector = if (selected) tab.selectedIcon else tab.icon
        val vectorPainter = rememberVectorPainter(vector)
        val painter = if (animatedTint == null) {
            vectorPainter
        } else {
            // Apply the animated tint during the vector draw itself.
            remember(vectorPainter, animatedTint) {
                object : Painter() {
                    override val intrinsicSize get() = vectorPainter.intrinsicSize

                    override fun DrawScope.onDraw() {
                        with(vectorPainter) {
                            draw(size, colorFilter = ColorFilter.tint(animatedTint()))
                        }
                    }
                }
            }
        }
        Icon(
            modifier = iconModifier,
            painter = painter,
            contentDescription = contentDescription,
            tint = if (animatedTint == null) tint ?: LocalContentColor.current else Color.Unspecified
        )
    }
}
