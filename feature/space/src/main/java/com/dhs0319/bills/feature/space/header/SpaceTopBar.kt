package com.dhs0319.bills.feature.space.header

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Mail
import com.composables.icons.materialsymbols.outlined.More_vert
import com.composables.icons.materialsymbols.outlinedfilled.Search
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.feature.space.SpaceHeaderUiState

internal val ToolbarHeight = 52.dp

@Composable
internal fun SpaceTopBar(
    header: SpaceHeaderUiState?,
    scroll: SpaceBannerScroll,
    onBack: () -> Unit,
    onSearch: (SpaceRoute) -> Unit,
    onOpenIm: ((Long, String, String?) -> Unit)?,
    onToggleBlock: () -> Unit
) {
    val background = MaterialTheme.colorScheme.background
    val solid by remember(scroll) { derivedStateOf { scroll.collapse >= 0.65f } }
    val window = LocalActivity.current?.window
    val lightTheme = background.luminance() > 0.5f
    if (window != null) {
        val darkIcons = lightTheme && solid
        LifecycleResumeEffect(window, darkIcons, lightTheme) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = darkIcons
            onPauseOrDispose { controller.isAppearanceLightStatusBars = lightTheme }
        }
    }
    Row(
        Modifier.fillMaxWidth()
            .drawBehind {
                val alpha = scroll.collapse
                if (alpha > 0f) drawRect(background, alpha = alpha)
            }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .height(ToolbarHeight).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToolbarButton(MirroredSymbols.ArrowBack, "返回", solid, onBack)
        if (header == null) return@Row
        val profile = header.profile
        if (solid) {
            Text(
                profile.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp).graphicsLayer {
                    alpha = ((scroll.collapse - 0.65f) / 0.35f).coerceIn(0f, 1f)
                }
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (profile.mid > 0) {
            ToolbarButton(MaterialSymbols.OutlinedFilled.Search, "搜索空间", solid) {
                onSearch(SpaceRoute(profile.mid, profile.name))
            }
        }
        if (profile.mid > 0 && !header.isSelf && onOpenIm != null) {
            ToolbarButton(MaterialSymbols.Outlined.Mail, "聊天", solid) {
                onOpenIm(profile.mid, profile.name, profile.face)
            }
        }
        if (header.isLogin && !header.isSelf && profile.relation != -1) {
            var menu by remember { mutableStateOf(false) }
            var confirm by remember { mutableStateOf(false) }
            Box {
                ToolbarButton(MaterialSymbols.Outlined.More_vert, "更多操作", solid) { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (header.profile.guestRelation == -1) "对方已拉黑你，拉黑对方" else "拉黑") },
                        enabled = header.canModify,
                        onClick = { menu = false; confirm = true }
                    )
                }
            }
            if (confirm) RelationDialog("拉黑", header.profile.name, onToggleBlock) { confirm = false }
        }
    }
}

@Composable
private fun ToolbarButton(icon: ImageVector, label: String, solid: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            icon, label, tint = if (solid) MaterialTheme.colorScheme.onSurface else Color.White,
            modifier = if (solid) Modifier else Modifier.background(Color.Black.copy(alpha = 0.24f), CircleShape)
                .padding(6.dp)
        )
    }
}
