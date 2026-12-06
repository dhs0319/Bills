package com.dhs0319.bills.feature.download.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.More_vert
import com.composables.icons.materialsymbols.outlinedfilled.Subtitles
import com.composables.icons.materialsymbols.outlinedfilled.Subtitles_off
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.component.DanmakuSettingsSection
import com.dhs0319.bills.core.designsystem.component.PlaybackOption
import com.dhs0319.bills.core.designsystem.component.PlaybackOptionBottomSheet
import com.dhs0319.bills.core.designsystem.component.PlaybackOptionSidebar
import com.dhs0319.bills.core.designsystem.component.PlaybackSettingsPanel
import com.dhs0319.bills.core.designsystem.component.shouldShowPlaybackSidebar
import com.dhs0319.bills.core.designsystem.component.PlayerBottomControls
import com.dhs0319.bills.core.designsystem.component.PlayerControlTextButton
import com.dhs0319.bills.core.designsystem.component.PlayerGestureLayer
import com.dhs0319.bills.core.designsystem.component.PlayerGestureState
import com.dhs0319.bills.core.designsystem.component.DragType
import com.dhs0319.bills.core.model.DanmakuCanvasMode
import com.dhs0319.bills.infra.player.BindPlayerView
import com.dhs0319.bills.infra.player.danmaku.DanmakuLayer
import com.dhs0319.bills.infra.player.danmaku.rememberDanmakuOverlayState
import com.dhs0319.bills.core.model.DanmakuConfig
import com.dhs0319.bills.core.model.PlayerSettingsState
import com.dhs0319.bills.core.model.DownloadPlaybackState
import com.dhs0319.bills.core.model.DownloadPlaybackStatus
import com.dhs0319.bills.core.model.playbackSpeedOptions
import kotlinx.coroutines.delay
import java.util.Locale

@Suppress("UnsafeOptInUsageError")
@UnstableApi
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DownloadPlayerPane(
    modifier: Modifier,
    viewModel: DownloadPlayerViewModel,
    isFull: Boolean,
    onToggleFull: () -> Unit,
    onBackClick: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val settingsState by viewModel.settingsState.collectAsStateWithLifecycle(initialValue = PlayerSettingsState())

    val context = LocalContext.current
    val useSidebar = shouldShowPlaybackSidebar(isFull)
    var showControls by remember { mutableStateOf(true) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var dragPositionMs by remember { mutableStateOf<Long?>(null) }
    val isScrubbing by remember { derivedStateOf { dragPositionMs != null } }
    val gestureState = remember(state.taskId) { PlayerGestureState() }
    val playRequested = state.playWhenReady && state.playbackStatus != DownloadPlaybackStatus.ENDED && state.error == null

    LaunchedEffect(showControls, state.isPlaying, isScrubbing, gestureState.dragType, gestureState.showSpeedBadge, showSpeedDialog, showSettingsSheet) {
        if (showControls && state.isPlaying && !isScrubbing && gestureState.dragType == DragType.None &&
            !gestureState.showSpeedBadge && !showSpeedDialog && !showSettingsSheet) {
            delay(3_000)
            showControls = false
        }
    }

    val danmakuConfig = settingsState.danmaku
    val playerView = remember(context) {
        PlayerView(context).apply {
            useController = false
            setKeepContentOnPlayerReset(true)
            setEnableComposeSurfaceSyncWorkaround(true)
        }
    }
    BindPlayerView(playerView, player)

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            factory = { playerView },
            update = { view ->
                view.keepScreenOn = playRequested && state.error == null
            },
            modifier = Modifier.fillMaxSize()
        )

        DownloadDanmakuLayer(viewModel, state, danmakuConfig, playerView, settingsState.danmakuCanvasMode)

        PlayerGestureLayer(
            state = gestureState,
            interaction = settingsState.interaction,
            gestureSpeed = settingsState.playback.gestureSpeed,
            isFull = isFull,
            onToggleControls = { showControls = !showControls },
            onTogglePlay = viewModel::togglePlayPause,
            onSeekTo = viewModel::seekTo,
            onSetSpeed = viewModel::setSpeed,
            playbackSpeed = { player?.playbackParameters?.speed ?: state.speed },
            isPlayRequested = { playRequested },
            positionMs = { player?.currentPosition ?: viewModel.playbackProgress.value.positionMs },
            durationMs = { player?.duration?.takeIf { it > 0L } ?: state.durationMs }
        )

        if (showControls) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(
                        start = 12.dp,
                        top = 12.dp,
                        end = if (isFull) 20.dp else 10.dp,
                        bottom = 12.dp
                    ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = MirroredSymbols.ArrowBack,
                        contentDescription = "返回",
                        tint = Color.White
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(if (isFull) 0.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            showControls = true
                            viewModel.updateDanmaku(
                                danmakuConfig.copy(enabled = !danmakuConfig.enabled)
                            )
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = if (danmakuConfig.enabled) {
                                MaterialSymbols.OutlinedFilled.Subtitles
                            } else {
                                MaterialSymbols.OutlinedFilled.Subtitles_off
                            },
                            contentDescription = if (danmakuConfig.enabled) "关闭弹幕" else "开启弹幕",
                            tint = Color.White
                        )
                    }
                    IconButton(
                        onClick = {
                            showControls = true
                            showSettingsSheet = true
                            showSpeedDialog = false
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.OutlinedFilled.More_vert,
                            contentDescription = "更多设置",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        if (showControls) {
            DownloadPlayerControls(
                viewModel = viewModel,
                state = state,
                isFull = isFull,
                dragPositionMs = { dragPositionMs },
                gestureSeekMs = { gestureState.dragSeekPosMs },
                onDragPositionChange = { dragPositionMs = it },
                onShowControls = { showControls = true },
                onToggleFullscreen = {
                    showControls = true
                    onToggleFull()
                },
                modifier = Modifier.align(Alignment.BottomCenter),
                onOpenSpeedDialog = {
                    showControls = true
                    showSpeedDialog = true
                    showSettingsSheet = false
                }
            )
        }

        if (showSettingsSheet && useSidebar) {
            DownloadPlayerSettingsSheet(
                settingsState = settingsState,
                onDismiss = { showSettingsSheet = false },
                onDanmakuConfigChange = viewModel::updateDanmaku,
                onBackgroundPlaybackChange = viewModel::updateBackgroundPlayback,
                embedded = true
            )
        }

        if (showSpeedDialog && useSidebar) {
            PlaybackOptionSidebar(
                embedded = true,
                title = "播放速度",
                options = playbackSpeedOptions.map { speed ->
                    PlaybackOption(
                        id = speed.toString(),
                        label = formatDownloadSpeed(speed),
                        selected = speed == state.speed
                    )
                },
                onDismiss = { showSpeedDialog = false },
                onSelect = { speed ->
                    viewModel.setSpeed(speed.toFloat())
                    showSpeedDialog = false
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    if (showSpeedDialog && !useSidebar) {
        PlaybackOptionBottomSheet(
            title = "播放速度",
            options = playbackSpeedOptions.map { speed ->
                PlaybackOption(
                    id = speed.toString(),
                    label = formatDownloadSpeed(speed),
                    selected = speed == state.speed
                )
            },
            onDismiss = { showSpeedDialog = false },
            onSelect = { speed ->
                viewModel.setSpeed(speed.toFloat())
                showSpeedDialog = false
            }
        )
    }

    if (showSettingsSheet && !useSidebar) {
        DownloadPlayerSettingsSheet(
            settingsState = settingsState,
            onDismiss = { showSettingsSheet = false },
            onDanmakuConfigChange = viewModel::updateDanmaku,
            onBackgroundPlaybackChange = viewModel::updateBackgroundPlayback
        )
    }
}

@UnstableApi
@Composable
private fun DownloadDanmakuLayer(
    viewModel: DownloadPlayerViewModel,
    state: DownloadPlaybackState,
    config: DanmakuConfig,
    playerView: PlayerView,
    canvasMode: DanmakuCanvasMode
) {
    val danmakuState by viewModel.danmakuState.collectAsStateWithLifecycle()
    val positionMs = viewModel.playbackProgress.value.positionMs
    val overlay = rememberDanmakuOverlayState(config, positionMs, state.isPlaying, state.speed, canvasMode)
    DanmakuLayer(playerView, overlay, danmakuState, config, positionMs, state.isPlaying,
        state.speed, state.seekEventId, state.taskId != null)
}

@Composable
private fun DownloadPlayerControls(
    viewModel: DownloadPlayerViewModel,
    state: DownloadPlaybackState,
    isFull: Boolean,
    dragPositionMs: () -> Long?,
    gestureSeekMs: () -> Long?,
    onDragPositionChange: (Long?) -> Unit,
    onShowControls: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenSpeedDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress by viewModel.playbackProgress.collectAsStateWithLifecycle()
    val durationMs = progress.durationMs.takeIf { it > 0L } ?: state.durationMs.coerceAtLeast(0L)
    val positionMs = (dragPositionMs() ?: gestureSeekMs() ?: progress.positionMs).coerceIn(0L, durationMs)
    val playRequested = state.playWhenReady && state.playbackStatus != DownloadPlaybackStatus.ENDED && state.error == null
    PlayerBottomControls(
        isPlaying = playRequested,
        playContentDescription = if (playRequested) "暂停" else "播放",
        timeText = remember(positionMs / 1_000L, durationMs / 1_000L) { formatDownloadPlaybackTime(positionMs, durationMs) },
        progressValue = if (durationMs > 0L) positionMs.toFloat() / durationMs else 0f,
        bufferedProgressValue = if (durationMs > 0L) progress.bufferedPositionMs.toFloat() / durationMs else 0f,
        progressEnabled = durationMs > 0L,
        isFullscreen = isFull,
        fullscreenContentDescription = if (isFull) "还原" else "全屏",
        onTogglePlay = viewModel::togglePlayPause,
        onToggleFullscreen = onToggleFullscreen,
        onProgressChange = { fraction ->
            onShowControls()
            onDragPositionChange((durationMs * fraction).toLong())
        },
        onProgressChangeFinished = {
            dragPositionMs()?.let(viewModel::seekTo)
            onDragPositionChange(null)
        },
        modifier = modifier,
        optionActions = {
            PlayerControlTextButton(label = "倍速", text = formatDownloadSpeed(state.speed), onClick = onOpenSpeedDialog)
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadPlayerSettingsSheet(
    settingsState: PlayerSettingsState,
    onDismiss: () -> Unit,
    onDanmakuConfigChange: (DanmakuConfig) -> Unit,
    onBackgroundPlaybackChange: (Boolean) -> Unit,
    embedded: Boolean = false
) {
    PlaybackSettingsPanel(title = "更多设置", onDismiss = onDismiss, embedded = embedded) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DownloadSwitchCard(
                title = "后台播放",
                subtitle = "退出页面或切到后台后继续播放",
                checked = settingsState.playback.backgroundPlayback,
                onCheckedChange = onBackgroundPlaybackChange
            )
            DanmakuSettingsSection(
                config = settingsState.danmaku,
                onConfigChange = onDanmakuConfigChange
            )
        }
    }
}

@Composable
private fun DownloadSwitchCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

internal fun formatDownloadPlaybackTime(
    positionMs: Long,
    durationMs: Long
): String {
    return "${formatDownloadDuration(positionMs)} / ${formatDownloadDuration(durationMs)}"
}

private fun formatDownloadDuration(valueMs: Long): String {
    val totalSec = (valueMs / 1_000L).coerceAtLeast(0L)
    val hour = totalSec / 3600L
    val minute = (totalSec % 3600L) / 60L
    val second = totalSec % 60L
    return if (hour > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hour, minute, second)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minute, second)
    }
}

internal fun formatDownloadSpeed(value: Float): String {
    val formatted = if (value % 1f == 0f) {
        String.format(Locale.ROOT, "%.0f", value)
    } else {
        String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
    }
    return "${formatted}x"
}
