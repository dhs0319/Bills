package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.model.PlaybackMarker

@Stable
class PlaybackScrubState {
    private var previewMs by mutableLongStateOf(-1L)
    val isScrubbing by derivedStateOf { previewMs >= 0L }

    // 时间标签只观察整秒变化，毫秒级预览留给滑轨。
    private val previewSeconds by derivedStateOf { if (previewMs >= 0L) previewMs / 1_000L else -1L }

    fun displaySeconds(positionMs: Long): Long =
        if (previewSeconds >= 0L) previewSeconds else positionMs.coerceAtLeast(0L) / 1_000L

    fun displayPositionMs(positionMs: Long): Long = if (previewMs >= 0L) previewMs else positionMs

    internal fun preview(positionMs: Long) {
        previewMs = positionMs
    }

    internal fun finish(durationMs: Long, onSeek: (Long) -> Unit) {
        val target = previewMs
        previewMs = -1L
        if (target >= 0L && durationMs > 0L) onSeek(target.coerceAtMost(durationMs))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybackProgressBar(
    positionMs: Long,
    durationMs: Long,
    bufferedPositionMs: Long,
    scrubState: PlaybackScrubState,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    markers: List<PlaybackMarker> = emptyList()
) {
    val enabled = durationMs > 0L
    val activeColor = if (enabled) color else color.copy(alpha = 0.28f)
    val inactiveColor = if (enabled) color.copy(alpha = 0.32f) else color.copy(alpha = 0.14f)
    val bufferedColor = if (enabled) color.copy(alpha = 0.56f) else color.copy(alpha = 0.22f)
    val position = scrubState.displayPositionMs(positionMs)
    val value = if (enabled) position.coerceIn(0L, durationMs).toFloat() / durationMs else 0f
    val buffered = if (enabled) bufferedPositionMs.coerceIn(0L, durationMs).toFloat() / durationMs else 0f
    // 滑块和轨道使用等高画布，保持圆点和轨道的垂直中心一致。
    val barHeight = 16.dp
    val thumbSize = 14.dp
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Slider(
            value = value,
            onValueChange = { scrubState.preview((durationMs * it).toLong()) },
            onValueChangeFinished = { scrubState.finish(durationMs, onSeek) },
            enabled = enabled,
            thumb = {
                Canvas(Modifier.size(width = thumbSize, height = barHeight)) {
                    drawCircle(activeColor)
                }
            },
            track = { sliderState ->
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barHeight)
                ) {
                    val rtl = layoutDirection == LayoutDirection.Rtl
                    val startX = if (rtl) size.width else 0f
                    val span = if (rtl) -size.width else size.width
                    val played = sliderState.coercedValueAsFraction
                    val activeEnd = Offset(startX + span * played, center.y)
                    val stroke = 4.dp.toPx()

                    // 只在未播放段叠加缓冲色，分段交界处由滑块覆盖。
                    if (played < 1f) {
                        drawLine(inactiveColor, activeEnd, Offset(startX + span, center.y), stroke, StrokeCap.Round)
                    }
                    if (buffered > played) {
                        drawLine(bufferedColor, activeEnd, Offset(startX + span * buffered, center.y), stroke, StrokeCap.Round)
                    }
                    if (played > 0f) {
                        drawLine(activeColor, Offset(startX, center.y), activeEnd, stroke, StrokeCap.Round)
                    }
                    if (enabled && markers.isNotEmpty()) {
                        val pixelsPerMs = span / durationMs
                        for (index in markers.indices) {
                            val marker = markers[index]
                            if (marker.startMs !in 0L..durationMs || marker.endMs < marker.startMs) continue
                            val from = startX + pixelsPerMs * marker.startMs
                            val to = startX + pixelsPerMs * marker.endMs.coerceAtMost(durationMs)
                            // 用圆点显示时间点和比轨道粗细更窄的片段。
                            if (kotlin.math.abs(to - from) < stroke) {
                                drawCircle(Color(marker.color), stroke / 2, Offset((from + to) / 2, center.y))
                            } else {
                                drawLine(Color(marker.color), Offset(from, center.y), Offset(to, center.y), stroke)
                            }
                        }
                    }
                }
            },
            modifier = modifier.height(barHeight)
        )
    }
}
