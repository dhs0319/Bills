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
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.component.DanmakuSettingsSection
import com.dhs0319.bills.core.designsystem.component.PlaybackOption
import com.dhs0319.bills.core.designsystem.component.PlaybackOptionSidebar
import com.dhs0319.bills.core.designsystem.component.PlaybackSettingsPanel
import com.dhs0319.bills.core.designsystem.component.PlayerBottomControls
import com.dhs0319.bills.core.designsystem.component.PlayerControlDefaults
import com.dhs0319.bills.core.designsystem.component.PlayerDanmakuButton
import com.dhs0319.bills.core.designsystem.component.PlayerTopControls
import com.dhs0319.bills.core.designsystem.component.PlayerControlTextButton
import com.dhs0319.bills.core.designsystem.component.PlayerGestureLayer
import com.dhs0319.bills.core.designsystem.component.PlayerGestureState
import com.dhs0319.bills.core.designsystem.component.PlayerProgressRow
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
    var showControls by remember { mutableStateOf(true) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    val gestureState = remember(state.taskId) { PlayerGestureState() }
    val playRequested = state.playWhenReady && state.playbackStatus != DownloadPlaybackStatus.ENDED && state.error == null

    if (showControls && state.isPlaying && !gestureState.scrubState.isScrubbing &&
        gestureState.dragType == DragType.None && !gestureState.showSpeedBadge &&
        !showSpeedDialog && !showSettingsSheet
    ) {
        LaunchedEffect(Unit) {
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
                view.keepScreenOn = playRequested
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
            PlayerTopControls(isFullscreen = isFull) {
                val buttonSize = PlayerControlDefaults.headerButtonSize(isFull)
                val icon = Modifier.size(PlayerControlDefaults.headerIconSize(isFull))
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier.align(Alignment.TopStart).size(buttonSize)
                ) {
                    Icon(MirroredSymbols.ArrowBack, contentDescription = "返回", modifier = icon, tint = Color.White)
                }
                Row(
                    modifier = Modifier.align(Alignment.TopEnd),
                    horizontalArrangement = PlayerControlDefaults.actionArrangement(isFull),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayerDanmakuButton(danmakuConfig.enabled, isFull) {
                        viewModel.updateDanmaku(danmakuConfig.copy(enabled = !danmakuConfig.enabled))
                    }
                    IconButton(
                        onClick = {
                            showSettingsSheet = true
                            showSpeedDialog = false
                        },
                        modifier = Modifier.size(buttonSize)
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.OutlinedFilled.More_vert,
                            contentDescription = "更多设置",
                            modifier = icon,
                            tint = Color.White
                        )
                    }
                }
            }

            PlayerBottomControls(
                isPlaying = playRequested,
                isFullscreen = isFull,
                fullscreenContentDescription = if (isFull) "还原" else "全屏",
                onTogglePlay = viewModel::togglePlayPause,
                onToggleFullscreen = onToggleFull,
                modifier = Modifier.align(Alignment.BottomCenter),
                progress = {
                    PlayerProgressRow(
                        progressFlow = viewModel.playbackProgress,
                        fallbackDurationMs = state.durationMs,
                        gestureState = gestureState,
                        onSeek = viewModel::seekTo
                    )
                },
                optionActions = {
                    PlayerControlTextButton(
                        label = "倍速",
                        text = remember(state.speed) { formatDownloadSpeed(state.speed) },
                        onClick = {
                            showSpeedDialog = true
                            showSettingsSheet = false
                        }
                    )
                }
            )
        }

        if (showSettingsSheet) {
            DownloadPlayerSettingsSheet(
                settingsState = settingsState,
                onDismiss = { showSettingsSheet = false },
                onDanmakuConfigChange = viewModel::updateDanmaku,
                onBackgroundPlaybackChange = viewModel::updateBackgroundPlayback,
                embedded = isFull
            )
        }

        if (showSpeedDialog) {
            val options = remember(state.speed) {
                playbackSpeedOptions.map { speed ->
                    PlaybackOption(
                        id = speed.toString(),
                        label = formatDownloadSpeed(speed),
                        selected = speed == state.speed
                    )
                }
            }
            PlaybackOptionSidebar(
                embedded = isFull,
                title = "播放速度",
                options = options,
                onDismiss = { showSpeedDialog = false },
                onSelect = { speed ->
                    viewModel.setSpeed(speed.toFloat())
                    showSpeedDialog = false
                }
            )
        }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadPlayerSettingsSheet(
    settingsState: PlayerSettingsState,
    onDismiss: () -> Unit,
    onDanmakuConfigChange: (DanmakuConfig) -> Unit,
    onBackgroundPlaybackChange: (Boolean) -> Unit,
    embedded: Boolean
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

private fun formatDownloadSpeed(value: Float): String {
    val formatted = if (value % 1f == 0f) {
        String.format(Locale.ROOT, "%.0f", value)
    } else {
        String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
    }
    return "${formatted}x"
}
