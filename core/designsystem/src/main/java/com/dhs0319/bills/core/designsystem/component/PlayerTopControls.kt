package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Subtitles
import com.composables.icons.materialsymbols.outlined.Subtitles_off

object PlayerControlDefaults {
    val HorizontalPadding = 8.dp
    val ButtonSize = 36.dp
    val IconSize = 21.dp
    val ActionArrangement = Arrangement.spacedBy(2.dp)
}

@Composable
internal fun Modifier.playerInsets(isFullscreen: Boolean, edge: WindowInsetsSides): Modifier =
    if (isFullscreen) windowInsetsPadding(WindowInsets.safeDrawing.only(edge + WindowInsetsSides.Horizontal))
    else this

@Composable
fun BoxScope.PlayerTopControls(
    isFullscreen: Boolean,
    statusBar: (@Composable () -> Unit)? = null,
    navigation: @Composable RowScope.() -> Unit = {},
    actions: @Composable RowScope.() -> Unit
) {
    val gradient = remember {
        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.54f), Color.Transparent))
    }
    Column(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .background(gradient)
            .playerInsets(isFullscreen, WindowInsetsSides.Top)
            .padding(horizontal = PlayerControlDefaults.HorizontalPadding)
            .heightIn(min = if (statusBar == null) 58.dp else 78.dp)
    ) {
        statusBar?.invoke()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // 先为操作按钮保留空间，长标题只占用剩余宽度。
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                content = navigation
            )
            Row(
                horizontalArrangement = PlayerControlDefaults.ActionArrangement,
                verticalAlignment = Alignment.CenterVertically,
                content = actions
            )
        }
    }
}

@Composable
fun PlayerDanmakuButton(
    danmakuOn: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(PlayerControlDefaults.ButtonSize)
    ) {
        Icon(
            imageVector = if (danmakuOn) MaterialSymbols.Outlined.Subtitles else MaterialSymbols.Outlined.Subtitles_off,
            contentDescription = if (danmakuOn) "关闭弹幕" else "开启弹幕",
            modifier = Modifier.size(PlayerControlDefaults.IconSize),
            tint = Color.White
        )
    }
}
