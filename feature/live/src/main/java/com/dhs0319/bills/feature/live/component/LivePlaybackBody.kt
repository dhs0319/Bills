package com.dhs0319.bills.feature.live.component

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.component.PlayerFullscreenOrientationEffect
import com.dhs0319.bills.core.designsystem.component.isLandscapeVideo
import com.dhs0319.bills.core.model.LivePlaybackViewState
import com.dhs0319.bills.core.model.LiveRoomSessionState
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.PlayerSettingsState
import com.dhs0319.bills.feature.live.player.LivePlayerPane
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun LivePlaybackBody(
    route: LiveRoute?,
    playbackState: LivePlaybackViewState,
    roomSessionState: StateFlow<LiveRoomSessionState>,
    player: androidx.media3.common.Player?,
    isExpanded: Boolean,
    isFull: Boolean,
    onToggleFull: () -> Unit,
    onTogglePlay: () -> Unit,
    onToggleDanmaku: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onSwitchQuality: (Int) -> Unit,
    onSendDanmaku: suspend (String) -> Unit,
    settingsState: PlayerSettingsState,
    modifier: Modifier = Modifier
) {
    if (isFull) LiveFullscreenOrientation(route?.roomId, playbackState)

    val wide = isExpanded && !isFull
    // 三种布局共用一个播放节点，只改变测量尺寸，避免原生视图解绑再挂载。
    Layout(
        modifier = if (wide) modifier.padding(16.dp) else modifier,
        content = {
            LivePlayerPane(
                route = route,
                player = player,
                playbackState = playbackState,
                roomSessionState = roomSessionState,
                isFull = isFull,
                onToggleFull = onToggleFull,
                onTogglePlay = onTogglePlay,
                onToggleDanmaku = onToggleDanmaku,
                onRetry = onRetry,
                onSwitchQuality = onSwitchQuality,
                settingsState = settingsState,
                modifier = if (wide) Modifier.clip(MaterialTheme.shapes.extraLarge) else Modifier
            )
            if (!isFull) {
                LiveDetailPane(
                    route = route,
                    playbackState = playbackState,
                    roomSessionState = roomSessionState,
                    onSendDanmaku = onSendDanmaku,
                    showHeader = true,
                    horizontalPad = if (wide) 0.dp else 16.dp
                )
            }
        }
    ) { children, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val gap = if (wide) 16.dp.roundToPx().coerceAtMost(width) else 0
        val playerWidth = if (wide) ((width - gap) * 0.54f).roundToInt() else width
        val playerHeight = if (wide || isFull) height else (width * 9f / 16f).roundToInt().coerceAtMost(height)
        val video = children.first().measure(Constraints.fixed(playerWidth, playerHeight))
        val x = if (wide) playerWidth + gap else 0
        val y = if (wide) 0 else playerHeight
        val detail = children.getOrNull(1)?.measure(Constraints.fixed(width - x, height - y))
        layout(width, height) {
            video.placeRelative(0, 0)
            detail?.placeRelative(x, y)
        }
    }
}

@Composable
private fun LiveFullscreenOrientation(roomId: Long?, state: LivePlaybackViewState) {
    val sourceRoomId = state.playbackSource?.roomId
    if (roomId == null || (sourceRoomId != null && sourceRoomId != roomId)) return
    // 切画质期间宽高可能暂时归零，仅在本次全屏、同一直播间内沿用上次方向。
    var lastLandscape by remember(roomId) { mutableStateOf(false) }
    val landscape = if (state.videoWidth > 0 && state.videoHeight > 0) {
        isLandscapeVideo(state.videoWidth, state.videoHeight)
    } else lastLandscape
    if (landscape != lastLandscape) SideEffect { lastLandscape = landscape }
    if (landscape) PlayerFullscreenOrientationEffect()
}
