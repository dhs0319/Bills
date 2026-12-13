package com.dhs0319.bills.playback

import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Close
import com.composables.icons.materialsymbols.outlinedfilled.Music_note
import com.composables.icons.materialsymbols.outlinedfilled.Play_arrow
import com.dhs0319.bills.core.designsystem.component.CoverImage
import com.dhs0319.bills.core.designsystem.icon.AppIcons
import com.dhs0319.bills.core.model.PlaybackProgress
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.feature.listen.playback.ListenPlaybackTarget
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive

@OptIn(UnstableApi::class)
@Composable
internal fun ListenAudioHost(
    viewModel: AudioPlaybackViewModel,
    onOpenDetails: (ListenPlaybackTarget) -> Unit,
    modifier: Modifier = Modifier
) {
    val source by viewModel.currentSource.collectAsStateWithLifecycle()
    val audioSource = source?.takeIf { it.isAudioOnly } ?: return
    val player by viewModel.player.collectAsStateWithLifecycle()
    val state by viewModel.playbackState.collectAsStateWithLifecycle()
    var metadata by remember(player) { mutableStateOf(player?.mediaMetadata ?: MediaMetadata.EMPTY) }
    DisposableEffect(player) {
        metadata = player?.mediaMetadata ?: MediaMetadata.EMPTY
        val listener = object : Player.Listener {
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                metadata = mediaMetadata
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    val target = ListenPlaybackTarget.from(metadata) ?: return
    AudioMiniPlayer(
        title = target.title,
        cover = target.cover,
        progress = viewModel.playbackProgress,
        isPlaying = state.isPlaying,
        playRequested = state.playWhenReady && state.playbackState != PlaybackState.Ended && state.errorMessage == null,
        buffering = state.playbackState == PlaybackState.Buffering,
        onExpand = { if (viewModel.currentSource.value === audioSource) onOpenDetails(target) },
        onTogglePlay = { viewModel.togglePlayPause(audioSource) },
        onClose = { viewModel.close(audioSource) },
        modifier = modifier
    )
}

@Composable
internal fun AudioMiniPlayer(
    title: String,
    cover: String?,
    progress: StateFlow<PlaybackProgress>,
    isPlaying: Boolean,
    playRequested: Boolean,
    buffering: Boolean,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rotation = remember(cover) { Animatable(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(isPlaying, rotation, lifecycleOwner) {
        if (!isPlaying) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                rotation.animateTo(rotation.value + 360f, tween(20_000, easing = LinearEasing))
                rotation.snapTo(rotation.value % 360f)
            }
        }
    }

    DraggableMiniPlayerHost(
        modifier = modifier.padding(12.dp),
        width = 64.dp,
        aspectRatio = 64f / 88f
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            tonalElevation = 2.dp,
            shadowElevation = 4.dp
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clickable(onClickLabel = "返回播放页：$title", onClick = onExpand),
                    contentAlignment = Alignment.Center
                ) {
                    AudioProgressRing(progress, Modifier.size(54.dp).offset(y = 4.dp))
                    CoverImage(
                        url = cover,
                        modifier = Modifier.size(48.dp).offset(y = 4.dp).graphicsLayer { rotationZ = rotation.value },
                        shape = CircleShape,
                        placeholderContent = {
                            Icon(
                                MaterialSymbols.OutlinedFilled.Music_note,
                                contentDescription = title.ifBlank { "音频播放" },
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(32.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Box(
                        modifier = Modifier.size(32.dp)
                            .clickable(
                                interactionSource = null,
                                indication = null,
                                role = Role.Button,
                                onClick = onTogglePlay
                            )
                            .semantics {
                                contentDescription = if (playRequested) "暂停音频" else "播放音频"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (playRequested && buffering) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = if (playRequested) AppIcons.Pause else MaterialSymbols.OutlinedFilled.Play_arrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier.size(32.dp)
                            .clickable(
                                interactionSource = null,
                                indication = null,
                                role = Role.Button,
                                onClick = onClose
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            MaterialSymbols.OutlinedFilled.Close,
                            contentDescription = "关闭音频播放",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioProgressRing(progressFlow: StateFlow<PlaybackProgress>, modifier: Modifier = Modifier) {
    val progress = progressFlow.collectAsStateWithLifecycle()
    val activeColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.18f)
    Canvas(modifier) {
        val current = progress.value
        val fraction = if (current.durationMs > 0L) {
            (current.positionMs.toFloat() / current.durationMs).coerceIn(0f, 1f)
        } else 0f
        val strokeWidth = 2.dp.toPx()
        drawCircle(trackColor, radius = (size.minDimension - strokeWidth) / 2f, style = Stroke(strokeWidth))
        if (fraction > 0f) {
            drawArc(
                color = activeColor,
                startAngle = -90f,
                sweepAngle = fraction * 360f,
                useCenter = false,
                topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
                size = Size(size.width - strokeWidth, size.height - strokeWidth),
                style = Stroke(strokeWidth, cap = StrokeCap.Round)
            )
        }
    }
}
