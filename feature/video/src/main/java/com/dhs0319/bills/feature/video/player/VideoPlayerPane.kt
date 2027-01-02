package com.dhs0319.bills.feature.video.player

import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Aspect_ratio
import com.composables.icons.materialsymbols.outlined.Headphones
import com.composables.icons.materialsymbols.outlinedfilled.Home
import com.composables.icons.materialsymbols.outlinedfilled.More_vert
import com.composables.icons.materialsymbols.outlinedfilled.Replay
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.component.PlaybackBufferingOverlay
import com.dhs0319.bills.core.designsystem.component.BiliImageVariant
import com.dhs0319.bills.core.designsystem.component.PlaybackOption
import com.dhs0319.bills.core.designsystem.component.PlaybackOptionSidebar
import com.dhs0319.bills.core.designsystem.component.PlayerBottomControls
import com.dhs0319.bills.core.designsystem.component.PlayerControlDefaults
import com.dhs0319.bills.core.designsystem.component.PlayerDanmakuButton
import com.dhs0319.bills.core.designsystem.component.PlayerTopControls
import com.dhs0319.bills.core.designsystem.component.PlayerControlTextButton
import com.dhs0319.bills.core.designsystem.component.formatPlaybackDownloadSpeed
import com.dhs0319.bills.core.designsystem.component.rememberBiliImageRequest
import com.dhs0319.bills.core.designsystem.theme.LocalAppFontScale
import com.dhs0319.bills.core.designsystem.R as DesignSystemR
import com.dhs0319.bills.infra.player.danmaku.DanmakuLayer
import com.dhs0319.bills.infra.player.danmaku.rememberDanmakuOverlayState
import com.dhs0319.bills.core.designsystem.component.PlayerGestureLayer
import com.dhs0319.bills.core.designsystem.component.PlayerGestureState
import com.dhs0319.bills.core.designsystem.component.PlayerProgressRow
import com.dhs0319.bills.core.video.formatVideoSeconds
import com.dhs0319.bills.core.designsystem.component.DragType
import com.dhs0319.bills.core.model.DanmakuConfig
import com.dhs0319.bills.core.model.DanmakuCanvasMode
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.core.model.PlayerOverlayPrefs
import com.dhs0319.bills.core.model.PlayerSettingsState
import com.dhs0319.bills.core.model.SegmentCategory
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.playback.SegmentPrompt
import com.dhs0319.bills.feature.video.R
import com.dhs0319.bills.feature.video.VideoViewModel
import com.dhs0319.bills.feature.video.formatSpeed
import com.dhs0319.bills.feature.video.getQualityName
import com.dhs0319.bills.core.model.playbackSpeedOptions
import kotlinx.coroutines.delay

internal enum class PlayerVideoResizeMode {
    Fit,
    Zoom,
    Fill
}

private enum class PlayerDialog {
    Subtitle,
    Quality,
    Speed
}

private data class PlayerOptionPanelState(
    val title: String,
    val options: List<PlaybackOption>,
    val onSelect: (String) -> Unit
)

@Composable
internal fun PlayerNavigationButtons(
    onBackClick: () -> Unit,
    onGoHome: () -> Unit,
    showHome: Boolean = true,
    interactive: Boolean = true
) {
    val button = Modifier.size(PlayerControlDefaults.ButtonSize)
    val iconSize = PlayerControlDefaults.IconSize
    if (!interactive) {
        val icon = button.wrapContentSize().size(iconSize)
        Icon(MirroredSymbols.ArrowBack, contentDescription = null, modifier = icon, tint = Color.White)
        if (showHome) Icon(MaterialSymbols.OutlinedFilled.Home, contentDescription = null, modifier = icon, tint = Color.White)
        return
    }
    IconButton(onClick = onBackClick, modifier = button) {
        Icon(MirroredSymbols.ArrowBack, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(iconSize))
    }
    if (showHome) {
        IconButton(onClick = onGoHome, modifier = button) {
            Icon(MaterialSymbols.OutlinedFilled.Home, contentDescription = "首页", tint = Color.White, modifier = Modifier.size(iconSize))
        }
    }
}

@Suppress("UnsafeOptInUsageError")
@UnstableApi
@Composable
internal fun VideoPlayerPane(
    modifier: Modifier,
    playbackSurfaceVisible: @Composable () -> Boolean,
    canInteract: Boolean,
    viewModel: VideoViewModel,
    state: VideoPlaybackState,
    settingsState: PlayerSettingsState,
    returnCoverVisible: Boolean,
    isFull: Boolean,
    onToggleFull: () -> Unit,
    onBackClick: () -> Unit,
    onGoHome: () -> Unit,
    onShowPlaybackSettings: () -> Unit,
    onOpenAudioOnly: () -> Unit
) {
    val danmakuOn = settingsState.danmaku.enabled
    val waiting = state.waitingForPlay
    val player = if (waiting) null else viewModel.player.collectAsStateWithLifecycle().value
    val subtitleState = if (waiting) null else viewModel.subtitles.state.collectAsStateWithLifecycle().value
    var activeDialog by remember(isFull, waiting) { mutableStateOf<PlayerDialog?>(null) }
    var showPlaybackSheet by remember(isFull, waiting) { mutableStateOf(false) }
    var showCtrl by remember(waiting) { mutableStateOf(false) }
    var videoResizeMode by rememberSaveable { mutableStateOf(PlayerVideoResizeMode.Fit) }
    val settingsVisible = isFull && showPlaybackSheet
    val showOverlay = canInteract && !waiting && !settingsVisible
    val dismissDialog = { activeDialog = null }
    val activeOptionPanel = when (activeDialog) {
        PlayerDialog.Quality -> state.playbackSource?.let { source ->
            val selectedQuality = state.currentStream?.quality
            remember(source.qualityOptions, selectedQuality, viewModel, dismissDialog) {
                PlayerOptionPanelState(
                    title = "选择画质",
                    options = source.qualityOptions.map { option ->
                        PlaybackOption(
                            id = option.quality.toString(),
                            label = option.description,
                            selected = option.quality == selectedQuality,
                            needVip = option.needVip,
                            supportingText = option.limit?.message
                        )
                    }
                ) { quality ->
                    viewModel.switchQuality(quality.toInt())
                    dismissDialog()
                }
            }
        }

        PlayerDialog.Speed -> {
            val selectedSpeed = state.speed
            remember(selectedSpeed, viewModel, dismissDialog) {
                PlayerOptionPanelState(
                    title = "播放速度",
                    options = playbackSpeedOptions.map { speed ->
                        PlaybackOption(
                            id = speed.toString(),
                            label = formatSpeed(speed),
                            selected = speed == selectedSpeed
                        )
                    }
                ) { speed ->
                    viewModel.setSpeed(speed.toFloat())
                    dismissDialog()
                }
            }
        }

        PlayerDialog.Subtitle, null -> null
    }

    Box(
        modifier = modifier
            .background(if (returnCoverVisible && waiting) Color.Transparent else Color.Black)
    ) {
        if (player != null && playbackSurfaceVisible()) {
            VideoPlaybackSurface(player, state, isFull, videoResizeMode) { playerView ->
                VideoDanmakuLayer(
                    viewModel = viewModel,
                    state = state,
                    danmakuConfig = settingsState.danmaku,
                    canvasMode = settingsState.danmakuCanvasMode,
                    player = player,
                    playerView = playerView
                )
            }
        }

        if (!settingsVisible && (!returnCoverVisible || waiting)) {
            VideoCoverOverlay(
                url = state.playerCover,
                title = state.detail?.title,
                detailLoading = state.detailLoading,
                waitingForPlay = waiting,
                showCoverImage = !returnCoverVisible,
                showBeforeFirstFrame = !state.hasRenderedFirstFrame &&
                    (state.isPreparing || state.playbackSource != null),
                showBuffering = !waiting && state.playerError.isNullOrBlank() &&
                    (state.isPreparing || state.playbackState == PlaybackState.Buffering),
                isFull = isFull,
                interactive = canInteract,
                onPlay = viewModel::resume
            )
        }

        if (!settingsVisible && state.hasRenderedFirstFrame &&
            subtitleState?.primary != null && subtitleState.aid == state.ids.aid &&
            subtitleState.cid == state.ids.cid) {
            VideoSubtitleLayer(
                player = player,
                state = subtitleState,
                isFull = isFull,
                showControls = showCtrl
            )
        }

        if (showOverlay) {
            VideoPlayerOverlay(
                viewModel = viewModel,
                state = state,
                player = player,
                settingsState = settingsState,
                isFull = isFull,
                fitVideo = !isFull || videoResizeMode == PlayerVideoResizeMode.Fit,
                subtitlesEnabled = subtitleState?.selectedTrackId != null,
                showCtrl = showCtrl,
                activeDialog = activeDialog,
                showPlaybackSheet = showPlaybackSheet,
                onShowCtrlChange = { showCtrl = it },
                onShowOption = { dialog ->
                    activeDialog = dialog
                    showPlaybackSheet = false
                    if (dialog == PlayerDialog.Subtitle) viewModel.loadSubtitleTracks()
                },
                onToggleFull = onToggleFull
            )
        }

        val showPlaybackControls = showOverlay && showCtrl
        if (waiting || showPlaybackControls) {
            val showTitle = isFull && showPlaybackControls
            val overlay = settingsState.overlay
            PlayerTopControls(
                isFullscreen = isFull,
                statusBar = if (showTitle && (overlay.showTime || overlay.showBattery || overlay.showNetworkSpeed)) {
                    { FullscreenStatusBar(prefs = overlay, viewModel = viewModel) }
                } else null,
                navigation = {
                    PlayerNavigationButtons(onBackClick, onGoHome, showHome = !showTitle, interactive = canInteract)
                    if (showTitle) {
                        state.detail?.title?.takeIf(String::isNotBlank)?.let { title ->
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                fontSize = 15.sp * LocalAppFontScale.current,
                                lineHeight = 22.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Clip,
                                softWrap = false,
                                modifier = Modifier
                                    .padding(end = PlayerControlDefaults.HorizontalPadding)
                                    .basicMarquee(iterations = Int.MAX_VALUE)
                            )
                        }
                    }
                }
            ) {
                if (showPlaybackControls) {
                    val button = Modifier.size(PlayerControlDefaults.ButtonSize)
                    val icon = Modifier.size(PlayerControlDefaults.IconSize)
                    if (isFull) {
                        val currentResizeMode = videoResizeMode
                        val nextResizeMode = when (currentResizeMode) {
                            PlayerVideoResizeMode.Fit -> PlayerVideoResizeMode.Zoom
                            PlayerVideoResizeMode.Zoom -> PlayerVideoResizeMode.Fill
                            PlayerVideoResizeMode.Fill -> PlayerVideoResizeMode.Fit
                        }
                        IconButton(
                            onClick = { videoResizeMode = nextResizeMode },
                            modifier = button
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.Outlined.Aspect_ratio,
                                contentDescription = "画面尺寸：${videoResizeModeText(currentResizeMode)}，点击切换为${videoResizeModeText(nextResizeMode)}",
                                tint = Color.White,
                                modifier = icon
                            )
                        }
                    }
                    if (state.currentAudio?.url?.isNotBlank() == true) {
                        IconButton(
                            onClick = onOpenAudioOnly,
                            modifier = button
                        ) {
                            Icon(
                                imageVector = MaterialSymbols.Outlined.Headphones,
                                contentDescription = "纯音频播放",
                                tint = Color.White,
                                modifier = icon
                            )
                        }
                    }
                    PlayerDanmakuButton(danmakuOn) {
                        viewModel.updateDanmaku(settingsState.danmaku.copy(enabled = !danmakuOn))
                    }
                    IconButton(
                        onClick = {
                            showCtrl = !isFull
                            activeDialog = null
                            if (isFull) {
                                showPlaybackSheet = true
                            } else {
                                onShowPlaybackSettings()
                            }
                        },
                        modifier = button
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.OutlinedFilled.More_vert,
                            contentDescription = "更多信息",
                            tint = Color.White,
                            modifier = icon
                        )
                    }
                }
            }
        }

        if (canInteract && (showPlaybackSheet || activeDialog != null)) {
            val panelModifier = if (isFull) {
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxSize()
                    .then(
                        if (showPlaybackSheet) Modifier
                        else Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
                    )
            } else {
                Modifier
            }
            when {
                showPlaybackSheet -> VideoPlaybackSidebar(
                    embedded = isFull,
                    state = state,
                    settingsState = settingsState,
                    viewModel = viewModel,
                    onDismiss = { showPlaybackSheet = false },
                    modifier = panelModifier
                )

                activeDialog == PlayerDialog.Subtitle && subtitleState != null -> VideoSubtitlePanel(
                    state = subtitleState,
                    onDismiss = dismissDialog,
                    onSelectTrack = {
                        viewModel.subtitles.selectTrack(it)
                        dismissDialog()
                    },
                    onSelectSecondaryTrack = viewModel.subtitles::selectSecondaryTrack,
                    onBilingualChange = viewModel.subtitles::setBilingual,
                    onLargeTextChange = viewModel.subtitles::setLargeText,
                    onRetry = viewModel.subtitles::retry,
                    embedded = isFull,
                    modifier = panelModifier
                )

                else -> activeOptionPanel?.let { panel ->
                    PlaybackOptionSidebar(
                        title = panel.title,
                        options = panel.options,
                        onDismiss = dismissDialog,
                        onSelect = panel.onSelect,
                        embedded = isFull,
                        modifier = panelModifier
                    )
                }
            }
        }

        if (showOverlay && state.playbackState == PlaybackState.Ended && state.playerError.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.32f))
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clickable(
                            interactionSource = null,
                            indication = null
                        ) {
                            activeDialog = null
                            showPlaybackSheet = false
                            showCtrl = false
                            viewModel.replay()
                        }
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = MaterialSymbols.OutlinedFilled.Replay,
                        contentDescription = "重播",
                        tint = Color.White,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "重播",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
    }
}

// A list hint can be a different crop. Use it only as a fallback once detail loading ends.
internal val VideoPlaybackState.playerCover: String?
    get() = detail?.takeUnless { detailLoading && it.coverFromHint }?.cover

@Composable
internal fun VideoReturnCover(url: String?, title: String?, modifier: Modifier = Modifier) {
    val request = rememberBiliImageRequest(url, BiliImageVariant.PlayerCover, crossfade = false)
    Box(modifier.fillMaxSize().background(Color.Black)) {
        if (request != null) {
            AsyncImage(
                model = request,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

@Composable
internal fun BoxScope.VideoCoverOverlay(
    url: String?,
    title: String?,
    detailLoading: Boolean,
    waitingForPlay: Boolean,
    showCoverImage: Boolean,
    showBeforeFirstFrame: Boolean,
    showBuffering: Boolean,
    isFull: Boolean,
    interactive: Boolean,
    onPlay: () -> Unit
) {
    val coverUrl = url?.takeIf(String::isNotBlank)
    val showCover = waitingForPlay || (showBeforeFirstFrame && (coverUrl != null || detailLoading))
    val showCoverLoading = if (showCover) {
        val request = if (showCoverImage) {
            rememberBiliImageRequest(coverUrl, BiliImageVariant.PlayerCover, crossfade = false)
        } else null
        var imageLoading by remember(request) { mutableStateOf(request != null) }
        val loading = imageLoading || (showCoverImage && coverUrl == null && detailLoading)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (showCoverImage) Color.Black else Color.Transparent)
                .then(
                    if (waitingForPlay && interactive) {
                        Modifier.clickable(role = Role.Button, onClickLabel = "播放视频", onClick = onPlay)
                    } else {
                        Modifier
                    }
                )
        ) {
            if (request != null) {
                AsyncImage(
                    model = request,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    onSuccess = { imageLoading = false },
                    onError = { imageLoading = false }
                )
            }
            if (waitingForPlay && !loading) {
                Image(
                    painter = painterResource(DesignSystemR.drawable.ic_play_video),
                    contentDescription = null,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 12.dp)
                        .size(if (isFull) 80.dp else 64.dp)
                )
            }
        }
        loading
    } else {
        false
    }

    if (showCoverLoading) {
        Image(
            painter = painterResource(R.drawable.video_cover_loading),
            contentDescription = "正在加载封面",
            modifier = Modifier.align(Alignment.Center).size(120.dp)
        )
    } else if (showBuffering) {
        PlaybackBufferingOverlay(visible = true, modifier = Modifier.align(Alignment.Center))
    }
}

@UnstableApi
@Composable
private fun VideoDanmakuLayer(
    viewModel: VideoViewModel,
    state: VideoPlaybackState,
    danmakuConfig: DanmakuConfig,
    canvasMode: DanmakuCanvasMode,
    player: Player,
    playerView: PlayerView
) {
    val danmakuState by viewModel.danmakuState.collectAsStateWithLifecycle()
    val positionMs = player.currentPosition.coerceAtLeast(0L)
    val overlayState = rememberDanmakuOverlayState(
        initialConfig = danmakuConfig,
        initialPositionMs = positionMs,
        initialIsPlaying = state.isPlaying,
        initialSpeed = state.speed,
        canvasMode = canvasMode
    )

    DanmakuLayer(
        playerView = playerView,
        overlayState = overlayState,
        danmakuState = danmakuState,
        danmakuConfig = danmakuConfig,
        positionMs = positionMs,
        isPlaying = state.isPlaying,
        speed = state.speed,
        seekEventId = state.seekEventId,
        hasSource = state.playbackSource != null
    )
}

@Composable
private fun VideoPlayerOverlay(
    viewModel: VideoViewModel,
    state: VideoPlaybackState,
    player: Player?,
    settingsState: PlayerSettingsState,
    isFull: Boolean,
    fitVideo: Boolean,
    subtitlesEnabled: Boolean,
    showCtrl: Boolean,
    activeDialog: PlayerDialog?,
    showPlaybackSheet: Boolean,
    onShowCtrlChange: (Boolean) -> Unit,
    onShowOption: (PlayerDialog) -> Unit,
    onToggleFull: () -> Unit
) {
    val gestureState = remember(state.ids) { PlayerGestureState() }
    var controlsHeight by remember { mutableIntStateOf(0) }
    val skipPrompt by viewModel.skipPrompt.collectAsStateWithLifecycle()
    val sourceDurationMs = state.playbackSource?.durationMs
    val playRequested = state.playRequested

    val overlayIdle = activeDialog == null && !showPlaybackSheet &&
        !gestureState.scrubState.isScrubbing && gestureState.dragType == DragType.None && !gestureState.showSpeedBadge

    if (showCtrl && state.isPlaying && overlayIdle) {
        LaunchedEffect(isFull) {
            delay(2_000)
            onShowCtrlChange(false)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        PlayerGestureLayer(
            state = gestureState,
            interaction = settingsState.interaction,
            gestureSpeed = settingsState.playback.gestureSpeed,
            isFull = isFull,
            onToggleControls = { onShowCtrlChange(!showCtrl) },
            onTogglePlay = viewModel::togglePlayPause,
            onSeekTo = viewModel::seekTo,
            onSetSpeed = viewModel::setSpeed,
            playbackSpeed = { player?.playbackParameters?.speed ?: state.speed },
            isPlayRequested = { playRequested },
            positionMs = {
                gestureState.scrubState.displayPositionMs(
                    gestureState.dragSeekPosMs ?: player?.currentPosition ?: viewModel.playbackProgress.value.positionMs
                )
            },
            durationMs = {
                resolvePlaybackDurationMs(player, viewModel.playbackProgress.value.durationMs, sourceDurationMs)
            }
        )

        if (overlayIdle) {
            skipPrompt?.let { prompt ->
                val size = player?.videoSize
                val aspect = if (fitVideo && size != null && size.width > 0 && size.height > 0) {
                    size.width * size.pixelWidthHeightRatio / size.height
                } else null
                VideoSegmentPrompt(
                    prompt = prompt,
                    onActivate = viewModel.activateSegmentPrompt,
                    onDismiss = viewModel.dismissSegmentPrompt,
                    aspect = aspect,
                    isFull = isFull,
                    controlsHeightPx = if (showCtrl) controlsHeight else 0
                )
            }
        }

        if (showCtrl) {
            PlayerBottomControls(
                isPlaying = playRequested,
                isFullscreen = isFull,
                fullscreenContentDescription = if (isFull) "还原" else "全屏",
                onTogglePlay = viewModel::togglePlayPause,
                onToggleFullscreen = onToggleFull,
                modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { controlsHeight = it.height },
                progress = {
                    PlayerProgressRow(
                        progressFlow = viewModel.playbackProgress,
                        fallbackDurationMs = sourceDurationMs ?: 0L,
                        gestureState = gestureState,
                        onSeek = viewModel::seekTo,
                        markers = viewModel.segmentMarkers.collectAsStateWithLifecycle().value,
                        formatSeconds = ::formatVideoSeconds
                    )
                },
                optionActions = {
                    PlayerControlTextButton(
                        label = "字幕",
                        text = if (subtitlesEnabled) "开" else "关",
                        onClick = { onShowOption(PlayerDialog.Subtitle) }
                    )
                    val qualityName = remember(state.playbackSource, state.currentStream) {
                        getQualityName(state.playbackSource, state.currentStream)
                    }
                    PlayerControlTextButton(
                        label = "画质",
                        text = qualityName,
                        enabled = (state.playbackSource?.qualityOptions?.size ?: 0) > 1,
                        onClick = { onShowOption(PlayerDialog.Quality) }
                    )
                    PlayerControlTextButton(
                        label = "倍速",
                        text = remember(state.speed) { formatSpeed(state.speed) },
                        onClick = { onShowOption(PlayerDialog.Speed) }
                    )
                }
            )
        }
    }
}

@Composable
internal fun VideoSegmentPrompt(
    prompt: SegmentPrompt,
    onActivate: (SegmentPrompt) -> Unit,
    onDismiss: (SegmentPrompt) -> Unit,
    aspect: Float?,
    isFull: Boolean,
    controlsHeightPx: Int
) {
    val safeSides = if (controlsHeightPx > 0) WindowInsetsSides.Horizontal
        else WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
    val insets = if (isFull) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(safeSides)) else Modifier
    Layout(
        modifier = Modifier.fillMaxSize().then(insets),
        content = { SegmentSkipButton(prompt, onActivate, onDismiss, Modifier) }
    ) { children, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val button = children.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val sideBar = if (aspect != null) ((width - height * aspect) / 2).toInt().coerceAtLeast(0) else 0
        val bottomBar = if (aspect != null) ((height - width / aspect) / 2).toInt().coerceAtLeast(0) else 0
        // 优先贴近视频右侧，竖版画面过窄时居中，避免黑边挤掉文案。
        val remaining = width - button.width
        val preferredEnd = sideBar + 32.dp.roundToPx()
        val end = if (remaining - preferredEnd >= sideBar) preferredEnd else remaining / 2
        val bottom = maxOf(bottomBar + 56.dp.roundToPx(), controlsHeightPx + 12.dp.roundToPx())
        layout(width, height) {
            button.placeRelative(width - button.width - end, (height - button.height - bottom).coerceAtLeast(0))
        }
    }
}

@Composable
internal fun SegmentSkipButton(viewModel: VideoViewModel, modifier: Modifier = Modifier) {
    val prompt = viewModel.skipPrompt.collectAsStateWithLifecycle().value ?: return
    SegmentSkipButton(prompt, viewModel.activateSegmentPrompt, viewModel.dismissSegmentPrompt, modifier)
}

@Composable
private fun SegmentSkipButton(
    prompt: SegmentPrompt,
    onActivate: (SegmentPrompt) -> Unit,
    onDismiss: (SegmentPrompt) -> Unit,
    modifier: Modifier
) {
    val category = prompt.segment.category
    val name = if (category == SegmentCategory.Sponsor) "广告/恰饭" else category.title
    Row(
        modifier = modifier.heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.weight(1f, fill = false),
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.72f),
            contentColor = Color.White
        ) {
            val skip = if (prompt.isUndo) Modifier else Modifier.clickable(role = Role.Button) { onActivate(prompt) }
            Row(
                modifier = skip.padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(8.dp).background(Color(prompt.color), CircleShape))
                Text(
                    if (prompt.isUndo) "已跳过$name" else "跳过$name",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        TextButton(
            onClick = { if (prompt.isUndo) onActivate(prompt) else onDismiss(prompt) },
            modifier = Modifier.widthIn(min = 48.dp),
            contentPadding = PaddingValues(start = 6.dp, end = 14.dp, top = 8.dp, bottom = 8.dp)
        ) {
            Text(if (prompt.isUndo) "撤销" else "取消", color = Color.White, maxLines = 1)
        }
    }
}

private fun resolvePlaybackDurationMs(
    player: Player?,
    progressDurationMs: Long,
    sourceDurationMs: Long?
): Long {
    return player?.duration?.takeIf { it > 0L }
        ?: progressDurationMs.takeIf { it > 0L }
        ?: sourceDurationMs?.coerceAtLeast(0L)
        ?: 0L
}

@Composable
private fun FullscreenStatusBar(
    prefs: PlayerOverlayPrefs,
    viewModel: VideoViewModel,
    modifier: Modifier = Modifier
) {
    var time by remember(prefs.showTime) { mutableStateOf<String?>(null) }
    var battery by remember(prefs.showBattery) { mutableStateOf<Int?>(null) }
    if (prefs.showTime || prefs.showBattery) {
        val context = LocalContext.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(context, lifecycle, prefs.showTime, prefs.showBattery) {
            val timeFormat = if (prefs.showTime) android.text.format.DateFormat.getTimeFormat(context) else null
            val batteryManager = if (prefs.showBattery) context.getSystemService(BatteryManager::class.java) else null
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val now = System.currentTimeMillis()
                    time = timeFormat?.format(now)
                    battery = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
                    delay(60_000L - now % 60_000L)
                }
            }
        }
    }

    val color = Color.White.copy(alpha = 0.9f)
    val style = MaterialTheme.typography.labelSmall
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) {
            if (prefs.showNetworkSpeed) FullscreenNetworkSpeed(viewModel, color)
        }
        time?.let { Text(it, style = style, color = color, maxLines = 1) }
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            battery?.let { batteryPercent ->
                Text(text = "$batteryPercent%", style = style, color = color, maxLines = 1)
                BatteryLevelIcon(batteryPercent = batteryPercent)
            }
        }
    }
}

@Composable
private fun FullscreenNetworkSpeed(viewModel: VideoViewModel, color: Color) {
    val speed by viewModel.downloadSpeedBytesPerSecond.collectAsStateWithLifecycle()
    Text(
        text = formatPlaybackDownloadSpeed(speed),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun BatteryLevelIcon(
    batteryPercent: Int,
    modifier: Modifier = Modifier
) {
    val level = batteryPercent.coerceIn(0, 100) / 100f
    val color = Color.White.copy(alpha = 0.9f)

    Canvas(modifier = modifier.size(width = 22.dp, height = 11.dp)) {
        val strokeWidth = 1.dp.toPx()
        val terminalGap = 1.dp.toPx()
        val terminalWidth = 2.dp.toPx()
        val bodyWidth = size.width - terminalGap - terminalWidth
        val innerInset = strokeWidth * 2f
        val innerWidth = (bodyWidth - innerInset * 2f).coerceAtLeast(0f)

        drawRoundRect(
            color = color,
            topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
            size = Size(bodyWidth - strokeWidth, size.height - strokeWidth),
            cornerRadius = CornerRadius(2.dp.toPx()),
            style = Stroke(width = strokeWidth)
        )
        if (level > 0f) {
            drawRoundRect(
                color = color,
                topLeft = Offset(innerInset, innerInset),
                size = Size(innerWidth * level, size.height - innerInset * 2f),
                cornerRadius = CornerRadius(1.dp.toPx())
            )
        }
        drawRoundRect(
            color = color,
            topLeft = Offset(bodyWidth + terminalGap, size.height * 0.3f),
            size = Size(terminalWidth, size.height * 0.4f),
            cornerRadius = CornerRadius(terminalWidth / 2f)
        )
    }
}
