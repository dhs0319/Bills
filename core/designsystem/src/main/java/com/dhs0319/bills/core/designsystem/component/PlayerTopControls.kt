package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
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
    private val actionSpacing = Arrangement.spacedBy(2.dp)

    fun headerButtonSize(isFullscreen: Boolean) = if (isFullscreen) 40.dp else ButtonSize
    fun headerIconSize(isFullscreen: Boolean) = if (isFullscreen) 24.dp else IconSize
    fun actionArrangement(isFullscreen: Boolean) =
        if (isFullscreen) Arrangement.Start else actionSpacing
}

@Composable
fun BoxScope.PlayerTopControls(
    isFullscreen: Boolean,
    statusBar: (@Composable () -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val gradient = remember {
        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.54f), Color.Transparent))
    }
    val insets = if (isFullscreen) WindowInsets.displayCutout else WindowInsets(0)
    Column(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .background(gradient)
            .windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .heightIn(min = if (isFullscreen) 82.dp else 58.dp)
    ) {
        statusBar?.invoke()
        Box(
            modifier = Modifier.fillMaxWidth().padding(
                start = if (isFullscreen) 10.dp else PlayerControlDefaults.HorizontalPadding,
                end = if (isFullscreen) 20.dp else PlayerControlDefaults.HorizontalPadding,
                top = if (isFullscreen && statusBar == null) 12.dp else 0.dp
            ),
            content = content
        )
    }
}

@Composable
fun PlayerDanmakuButton(
    danmakuOn: Boolean,
    isFullscreen: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(PlayerControlDefaults.headerButtonSize(isFullscreen))
    ) {
        Icon(
            imageVector = if (danmakuOn) MaterialSymbols.Outlined.Subtitles else MaterialSymbols.Outlined.Subtitles_off,
            contentDescription = if (danmakuOn) "关闭弹幕" else "开启弹幕",
            modifier = Modifier.size(PlayerControlDefaults.headerIconSize(isFullscreen)),
            tint = Color.White
        )
    }
}
