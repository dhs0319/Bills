package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Fullscreen
import com.composables.icons.materialsymbols.outlinedfilled.Fullscreen_exit
import com.composables.icons.materialsymbols.outlinedfilled.Pause
import com.composables.icons.materialsymbols.outlinedfilled.Play_arrow
import com.dhs0319.bills.core.model.PlaybackMarker
import com.dhs0319.bills.core.model.PlaybackProgress
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerBottomControls(
    isPlaying: Boolean,
    isFullscreen: Boolean,
    fullscreenContentDescription: String,
    onTogglePlay: () -> Unit,
    playEnabled: Boolean = true,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
    progress: (@Composable () -> Unit)? = null,
    optionActions: @Composable () -> Unit = {}
) {
    val gradient = remember {
        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.54f)))
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(gradient)
            .playerInsets(isFullscreen, WindowInsetsSides.Bottom)
            .heightIn(min = 68.dp)
            .padding(horizontal = PlayerControlDefaults.HorizontalPadding)
            .padding(bottom = 2.dp),
        verticalArrangement = Arrangement.Bottom
    ) {
        progress?.invoke()
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onTogglePlay,
                enabled = playEnabled,
                modifier = Modifier.size(PlayerControlDefaults.ButtonSize)
            ) {
                Icon(
                    imageVector = if (isPlaying) MaterialSymbols.OutlinedFilled.Pause else MaterialSymbols.OutlinedFilled.Play_arrow,
                    contentDescription = if (isPlaying) "暂停" else "播放",
                    tint = if (playEnabled) Color.White else Color.White.copy(alpha = 0.45f)
                )
            }
            if (isFullscreen) {
                // 两端按钮始终保留完整宽度，窄屏或大字体时只换行中间的选项。
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.End
                ) {
                    optionActions()
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            IconButton(
                onClick = onToggleFullscreen,
                modifier = Modifier.size(PlayerControlDefaults.ButtonSize)
            ) {
                Icon(
                    imageVector = if (isFullscreen) MaterialSymbols.OutlinedFilled.Fullscreen_exit else MaterialSymbols.OutlinedFilled.Fullscreen,
                    contentDescription = fullscreenContentDescription,
                    tint = Color.White
                )
            }
        }
    }
}

@Composable
fun PlayerProgressRow(
    progressFlow: StateFlow<PlaybackProgress>,
    fallbackDurationMs: Long,
    gestureState: PlayerGestureState,
    onSeek: (Long) -> Unit,
    formatSeconds: (Long) -> String = ::formatPlayerSeconds,
    markers: List<PlaybackMarker> = emptyList()
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    val durationMs = progress.durationMs.takeIf { it > 0L } ?: fallbackDurationMs.coerceAtLeast(0L)
    val positionMs = (gestureState.dragSeekPosMs ?: progress.positionMs).coerceIn(0L, durationMs)
    val seconds = gestureState.scrubState.displaySeconds(positionMs)
    val durationText = remember(durationMs / 1_000L, formatSeconds) { formatSeconds(durationMs / 1_000L) }
    val timeText = remember(seconds, durationText, formatSeconds) { "${formatSeconds(seconds)} / $durationText" }
    val label = MaterialTheme.typography.labelSmall
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom
    ) {
        Text(
            text = timeText,
            color = Color.White,
            style = remember(label) { label.copy(fontFeatureSettings = "tnum") },
            maxLines = 1
        )
        Spacer(modifier = Modifier.size(6.dp))
        PlaybackProgressBar(
            positionMs = positionMs,
            durationMs = durationMs,
            bufferedPositionMs = progress.bufferedPositionMs,
            scrubState = gestureState.scrubState,
            markers = markers,
            onSeek = onSeek,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun PlayerControlTextButton(
    text: String,
    onClick: () -> Unit,
    label: String? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val foreground = if (enabled) Color.White else Color.White.copy(alpha = 0.45f)

    Box(
        modifier = modifier
            .clickable(
                interactionSource = null,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 6.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            label?.let {
                Text(
                    text = it,
                    color = foreground.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
            Text(
                text = text,
                color = foreground,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
