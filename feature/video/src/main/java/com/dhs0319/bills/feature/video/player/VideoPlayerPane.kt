package com.dhs0319.bills.feature.video.player

import android.media.AudioManager
import android.os.BatteryManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.ui.R as Media3UiR
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Aspect_ratio
import com.composables.icons.materialsymbols.outlined.Subtitles
import com.composables.icons.materialsymbols.outlined.Subtitles_off
import com.composables.icons.materialsymbols.outlinedfilled.Home
import com.composables.icons.materialsymbols.outlinedfilled.More_vert
import com.composables.icons.materialsymbols.outlinedfilled.Replay
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.component.PlaybackBufferingOverlay
import com.dhs0319.bills.core.designsystem.component.BiliImageVariant
import com.dhs0319.bills.core.designsystem.component.PlaybackOption
import com.dhs0319.bills.core.designsystem.component.PlaybackOptionSidebar
import com.dhs0319.bills.core.designsystem.component.shouldShowPlaybackSidebar
import com.dhs0319.bills.core.designsystem.component.PlayerBottomControls
import com.dhs0319.bills.core.designsystem.component.PlayerControlTextButton
import com.dhs0319.bills.core.designsystem.component.formatPlaybackDownloadSpeed
import com.dhs0319.bills.core.designsystem.component.rememberBiliImageRequest
import com.dhs0319.bills.core.designsystem.R as DesignSystemR
import com.dhs0319.bills.infra.player.danmaku.DanmakuLayer
import com.dhs0319.bills.infra.player.danmaku.rememberDanmakuOverlayState
import com.dhs0319.bills.infra.player.PlayerViewTargetBinder
import com.dhs0319.bills.core.model.DanmakuConfig
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.core.model.PlayerOverlayPrefs
import com.dhs0319.bills.core.model.PlayerSettingsState
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.feature.video.R
import com.dhs0319.bills.feature.video.VideoViewModel
import com.dhs0319.bills.feature.video.formatPlaybackTime
import com.dhs0319.bills.feature.video.formatSpeed
import com.dhs0319.bills.feature.video.getAudioName
import com.dhs0319.bills.feature.video.getQualityName
import com.dhs0319.bills.core.model.playbackSpeedOptions
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class PlayerVideoResizeMode {
    Fit,
    Zoom,
    Fill
}

private enum class PlayerDialog {
    Subtitle,
    Quality,
    Audio,
    Speed
}

private data class PlayerOptionPanelState(
    val title: String,
    val options: List<PlaybackOption>,
    val onSelect: (String) -> Unit
)

@Suppress("UnsafeOptInUsageError")
@UnstableApi
@Composable
internal fun VideoPlayerPane(
    modifier: Modifier,
    viewModel: VideoViewModel,
    state: VideoPlaybackState,
    settingsState: PlayerSettingsState,
    isFull: Boolean,
    onToggleFull: () -> Unit,
    onBackClick: () -> Unit,
    onGoHome: () -> Unit
) {
    val useSidebar = shouldShowPlaybackSidebar(isFull)
    val danmakuOn = settingsState.danmaku.enabled
    val player by viewModel.player.collectAsStateWithLifecycle()
    val subtitleState by viewModel.subtitles.state.collectAsStateWithLifecycle()
    var activeDialog by remember(isFull) { mutableStateOf<PlayerDialog?>(null) }
    var showPlaybackSheet by remember(isFull) { mutableStateOf(false) }
    var showCtrl by remember { mutableStateOf(false) }
    var videoResizeMode by rememberSaveable { mutableStateOf(PlayerVideoResizeMode.Fit) }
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

        PlayerDialog.Audio -> state.playbackSource?.let { source ->
            val selectedAudioId = state.currentAudio?.id
            remember(source.audios, selectedAudioId, viewModel, dismissDialog) {
                PlayerOptionPanelState(
                    title = "选择音频",
                    options = source.audios.map { audio ->
                        PlaybackOption(
                            id = audio.id.toString(),
                            label = getAudioName(audio.id),
                            selected = audio.id == selectedAudioId
                        )
                    }
                ) { audioId ->
                    viewModel.switchAudio(audioId.toInt())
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
    val resizeMode = when (if (isFull) videoResizeMode else PlayerVideoResizeMode.Fit) {
        PlayerVideoResizeMode.Fit -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        PlayerVideoResizeMode.Zoom -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        PlayerVideoResizeMode.Fill -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    }
    LaunchedEffect(state.waitingForPlay) {
        if (state.waitingForPlay) {
            showCtrl = false
            activeDialog = null
            showPlaybackSheet = false
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
    ) {
        if (!state.waitingForPlay) {
            VideoPlaybackSurface(viewModel, player, state, settingsState, resizeMode)
        }

        VideoCoverOverlay(
            url = state.detail?.cover,
            title = state.detail?.title,
            detailLoading = state.detailLoading,
            waitingForPlay = state.waitingForPlay,
            showBeforeFirstFrame = !state.hasRenderedFirstFrame &&
                (state.isPreparing || state.playbackSource != null),
            showBuffering = !state.waitingForPlay && state.playerError.isNullOrBlank() &&
                (state.isPreparing || state.playbackState == PlaybackState.Buffering),
            isFull = isFull,
            onPlay = {
                showCtrl = false
                activeDialog = null
                showPlaybackSheet = false
                viewModel.resume()
            }
        )

        if (!state.waitingForPlay && state.hasRenderedFirstFrame && subtitleState.primary != null &&
            subtitleState.aid == state.ids.aid && subtitleState.cid == state.ids.cid) {
            VideoSubtitleLayer(
                player = player,
                state = subtitleState,
                isFull = isFull,
                showControls = showCtrl
            )
        }

        if (!state.waitingForPlay) {
            VideoPlayerOverlay(
                viewModel = viewModel,
                state = state,
                player = player,
                settingsState = settingsState,
                isFull = isFull,
                subtitlesEnabled = subtitleState.selectedTrackId != null,
                showCtrl = showCtrl,
                activeDialog = activeDialog,
                showPlaybackSheet = showPlaybackSheet,
                onShowCtrlChange = { showCtrl = it },
                onShowOption = { dialog ->
                    showCtrl = true
                    activeDialog = dialog
                    showPlaybackSheet = false
                    if (dialog == PlayerDialog.Subtitle) viewModel.loadSubtitleTracks()
                },
                onToggleFull = {
                    showCtrl = true
                    onToggleFull()
                }
            )
        }

        val showPlaybackControls = showCtrl && !state.waitingForPlay
        if (state.waitingForPlay || showPlaybackControls) {
            val topGradient = remember {
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.54f), Color.Transparent))
            }
            val headerInsets = if (isFull) WindowInsets.displayCutout else WindowInsets(0)
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(topGradient)
                    .windowInsetsPadding(headerInsets.only(WindowInsetsSides.Top))
                    .heightIn(min = 82.dp)
            ) {
                if (isFull && showPlaybackControls) {
                    FullscreenStatusBar(
                        prefs = settingsState.overlay,
                        viewModel = viewModel,
                        modifier = Modifier.windowInsetsPadding(headerInsets.only(WindowInsetsSides.Horizontal))
                    )
                }

                Box(Modifier.fillMaxWidth()) {
                    val showTitle = isFull && showPlaybackControls
                    val titleArea = if (showTitle) Modifier.fillMaxWidth(0.5f) else Modifier
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .then(titleArea)
                            .windowInsetsPadding(headerInsets.only(WindowInsetsSides.Start))
                            .padding(start = 10.dp),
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
                        if (!showTitle) {
                            IconButton(
                                onClick = onGoHome,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = MaterialSymbols.OutlinedFilled.Home,
                                    contentDescription = "首页",
                                    tint = Color.White
                                )
                            }
                        } else {
                            state.detail?.title?.takeIf(String::isNotBlank)?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip,
                                    softWrap = false,
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .basicMarquee(iterations = Int.MAX_VALUE)
                                )
                            }
                        }
                    }
                    if (showPlaybackControls) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .windowInsetsPadding(headerInsets.only(WindowInsetsSides.End))
                                .padding(end = if (isFull) 20.dp else 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(
                                if (isFull) 0.dp else 8.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isFull) {
                                val currentResizeMode = videoResizeMode
                                val nextResizeMode = when (currentResizeMode) {
                                    PlayerVideoResizeMode.Fit -> PlayerVideoResizeMode.Zoom
                                    PlayerVideoResizeMode.Zoom -> PlayerVideoResizeMode.Fill
                                    PlayerVideoResizeMode.Fill -> PlayerVideoResizeMode.Fit
                                }
                                IconButton(
                                    onClick = {
                                        showCtrl = true
                                        videoResizeMode = nextResizeMode
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = MaterialSymbols.Outlined.Aspect_ratio,
                                        contentDescription = "画面尺寸：${videoResizeModeText(currentResizeMode)}，点击切换为${videoResizeModeText(nextResizeMode)}",
                                        tint = Color.White
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    showCtrl = true
                                    viewModel.updateDanmaku(
                                        settingsState.danmaku.copy(enabled = !settingsState.danmaku.enabled)
                                    )
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = if (danmakuOn) {
                                        MaterialSymbols.Outlined.Subtitles
                                    } else {
                                        MaterialSymbols.Outlined.Subtitles_off
                                    },
                                    contentDescription = if (danmakuOn) "关闭弹幕" else "开启弹幕",
                                    tint = Color.White
                                )
                            }
                            IconButton(
                                onClick = {
                                    showCtrl = true
                                    showPlaybackSheet = true
                                    activeDialog = null
                                },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = MaterialSymbols.OutlinedFilled.More_vert,
                                    contentDescription = "更多信息",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!state.waitingForPlay && (showPlaybackSheet || activeDialog != null)) {
            val panelModifier = if (useSidebar) {
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
            } else {
                Modifier
            }
            when {
                showPlaybackSheet -> VideoPlaybackSidebar(
                    embedded = useSidebar,
                    state = state,
                    settingsState = settingsState,
                    viewModel = viewModel,
                    onDismiss = { showPlaybackSheet = false },
                    modifier = panelModifier
                )

                activeDialog == PlayerDialog.Subtitle -> VideoSubtitlePanel(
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
                    embedded = useSidebar,
                    modifier = panelModifier
                )

                else -> activeOptionPanel?.let { panel ->
                    PlaybackOptionSidebar(
                        title = panel.title,
                        options = panel.options,
                        onDismiss = dismissDialog,
                        onSelect = panel.onSelect,
                        embedded = useSidebar,
                        modifier = panelModifier
                    )
                }
            }
        }

        if (!state.waitingForPlay && state.playbackState == PlaybackState.Ended && state.playerError.isNullOrBlank()) {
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

private enum class CoverLoadState {
    Pending,
    Loading,
    Finished
}

@Composable
private fun BoxScope.VideoCoverOverlay(
    url: String?,
    title: String?,
    detailLoading: Boolean,
    waitingForPlay: Boolean,
    showBeforeFirstFrame: Boolean,
    showBuffering: Boolean,
    isFull: Boolean,
    onPlay: () -> Unit
) {
    val coverUrl = url?.takeIf(String::isNotBlank)
    val waitingForCoverUrl = coverUrl == null && detailLoading
    val showCover = waitingForPlay || (showBeforeFirstFrame && (coverUrl != null || waitingForCoverUrl))
    val showCoverLoading = if (showCover) {
        val coverRequest = rememberBiliImageRequest(coverUrl, BiliImageVariant.PlayerCover)
        var coverLoadState by remember(coverRequest?.data) { mutableStateOf(CoverLoadState.Pending) }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .then(
                    if (waitingForPlay) {
                        Modifier.clickable(onClickLabel = "播放视频", onClick = onPlay)
                    } else {
                        Modifier
                    }
                )
        ) {
            if (coverRequest != null) {
                key(coverRequest.data) {
                    AsyncImage(
                        model = coverRequest,
                        contentDescription = title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                        onLoading = { coverLoadState = CoverLoadState.Loading },
                        onSuccess = { coverLoadState = CoverLoadState.Finished },
                        onError = { coverLoadState = CoverLoadState.Finished }
                    )
                }
            }
            if (waitingForPlay && !waitingForCoverUrl &&
                (coverRequest == null || coverLoadState == CoverLoadState.Finished)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 12.dp)
                        .size(if (isFull) 80.dp else 64.dp)
                        .clickable(role = Role.Button, onClickLabel = "播放视频", onClick = onPlay)
                ) {
                    Image(
                        painter = painterResource(DesignSystemR.drawable.ic_play_video),
                        contentDescription = "播放视频",
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        waitingForCoverUrl || coverLoadState == CoverLoadState.Loading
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
private fun VideoPlaybackSurface(
    viewModel: VideoViewModel,
    player: Player?,
    state: VideoPlaybackState,
    settingsState: PlayerSettingsState,
    resizeMode: Int
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val playerView = remember(context) {
        PlayerView(context).apply {
            useController = false
            setEnableComposeSurfaceSyncWorkaround(true)
            setKeepContentOnPlayerReset(true)
        }
    }
    var lastWarmAspect by remember(playerView) { mutableStateOf<Float?>(null) }

    val contentFrame = remember(playerView) {
        playerView.findViewById<AspectRatioFrameLayout>(Media3UiR.id.exo_content_frame)
    }
    val videoAspect = remember(state.currentStream) {
        val width = state.currentStream?.width?.takeIf { it > 0 } ?: return@remember null
        val height = state.currentStream?.height?.takeIf { it > 0 } ?: return@remember null
        width.toFloat() / height.toFloat()
    }
    val keepScreenOn = state.playWhenReady

    DisposableEffect(owner, playerView, player) {
        val lifecycle = owner.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> PlayerViewTargetBinder.bind(playerView, player)
                Lifecycle.Event.ON_STOP -> PlayerViewTargetBinder.unbind(playerView)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            PlayerViewTargetBinder.unbind(playerView)
        }
    }

    AndroidView(
        factory = { playerView },
        update = { view ->
            view.keepScreenOn = keepScreenOn
            if (contentFrame != null) {
                contentFrame.resizeMode = resizeMode
                if (lastWarmAspect != videoAspect) {
                    contentFrame.setAspectRatio(videoAspect ?: 0f)
                    lastWarmAspect = videoAspect
                }
            }
        },
        modifier = Modifier.fillMaxSize()
    )

    if (settingsState.danmaku.enabled) {
        VideoDanmakuLayer(
            viewModel = viewModel,
            state = state,
            danmakuConfig = settingsState.danmaku,
            playerView = playerView
        )
    }
}

@UnstableApi
@Composable
private fun VideoDanmakuLayer(
    viewModel: VideoViewModel,
    state: VideoPlaybackState,
    danmakuConfig: DanmakuConfig,
    playerView: PlayerView
) {
    val danmakuState by viewModel.danmakuState.collectAsStateWithLifecycle()
    val positionMs = viewModel.playbackProgress.value.positionMs
    val overlayState = rememberDanmakuOverlayState(
        initialConfig = danmakuConfig,
        initialPositionMs = positionMs,
        initialIsPlaying = state.isPlaying,
        initialSpeed = state.speed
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
    subtitlesEnabled: Boolean,
    showCtrl: Boolean,
    activeDialog: PlayerDialog?,
    showPlaybackSheet: Boolean,
    onShowCtrlChange: (Boolean) -> Unit,
    onShowOption: (PlayerDialog) -> Unit,
    onToggleFull: () -> Unit
) {
    val context = LocalContext.current
    val gestureState = remember { VideoGestureState() }
    var dragMs by remember { mutableStateOf<Long?>(null) }
    val isScrubbing by remember { derivedStateOf { dragMs != null } }
    var dragStartBrightness by remember { mutableFloatStateOf(0.5f) }
    var dragMaxVolume by remember { mutableIntStateOf(0) }
    var dragStartVolumeFrac by remember { mutableFloatStateOf(0f) }
    var speedBeforeGesture by remember { mutableFloatStateOf(1f) }
    var lastGestureBrightness by remember { mutableFloatStateOf(Float.NaN) }
    var lastGestureVolumeFrac by remember { mutableFloatStateOf(Float.NaN) }
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    val act = LocalActivity.current
    val sourceDurationMs = state.playbackSource?.durationMs

    if (
        showCtrl &&
            state.isPlaying &&
            !isScrubbing &&
            gestureState.dragType == DragType.None &&
            !gestureState.showSpeedBadge &&
            activeDialog == null &&
            !showPlaybackSheet
    ) {
        LaunchedEffect(isFull) {
            delay(2_000)
            onShowCtrlChange(false)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .videoGestures(
                    state = gestureState,
                    interaction = settingsState.interaction,
                    onToggleControls = { onShowCtrlChange(!showCtrl) },
                    onTogglePlay = viewModel::togglePlayPause,
                    onSeekTo = viewModel::seekTo,
                    onStartSpeedUp = {
                        speedBeforeGesture = state.speed
                        val speed = settingsState.playback.gestureSpeed
                        viewModel.setSpeed(speed)
                        formatSpeed(speed)
                    },
                    onStopSpeedUp = { viewModel.setSpeed(speedBeforeGesture) },
                    onBrightnessDelta = { deltaFrac ->
                        val next = (dragStartBrightness + deltaFrac).coerceIn(0.01f, 1f)
                        if (abs(next - lastGestureBrightness) >= 0.02f || lastGestureBrightness.isNaN()) {
                            adjustWindowBrightness(act, next)
                            lastGestureBrightness = next
                        }
                        next
                    },
                    onVolumeDelta = { deltaFrac ->
                        val maxVol = dragMaxVolume
                        if (maxVol <= 0) {
                            0f
                        } else {
                            val next = (dragStartVolumeFrac + deltaFrac).coerceIn(0f, 1f)
                            if (abs(next - lastGestureVolumeFrac) >= (1f / maxVol.toFloat()) || lastGestureVolumeFrac.isNaN()) {
                                val newVol = (next * maxVol).roundToInt()
                                adjustStreamVolume(audioManager, newVol)
                                lastGestureVolumeFrac = next
                            }
                            next
                        }
                    },
                    onDragStart = { dragType ->
                        when (dragType) {
                            DragType.Brightness -> {
                                dragStartBrightness = act?.window?.attributes?.screenBrightness
                                    ?.takeIf { it in 0f..1f }
                                    ?.coerceIn(0.01f, 1f)
                                    ?: 0.5f
                                lastGestureBrightness = Float.NaN
                            }
                            DragType.Volume -> {
                                val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
                                dragMaxVolume = maxVol
                                val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                                dragStartVolumeFrac = if (maxVol > 0) {
                                    curVol.toFloat() / maxVol.toFloat()
                                } else {
                                    0f
                                }
                                lastGestureVolumeFrac = Float.NaN
                            }
                            else -> Unit
                        }
                    },
                    isPlaying = { state.isPlaying },
                    positionMs = {
                        dragMs ?: gestureState.dragSeekPosMs ?: viewModel.playbackProgress.value.positionMs
                    },
                    durationMs = {
                        resolvePlaybackDurationMs(player, viewModel.playbackProgress.value.durationMs, sourceDurationMs)
                    }
                )
        )

        VideoGestureFeedback(
            state = gestureState,
            isFull = isFull
        )

        if (showCtrl) {
            PlayerCtrlBarHost(
                viewModel = viewModel,
                state = state,
                player = player,
                isFull = isFull,
                subtitlesEnabled = subtitlesEnabled,
                dragMs = { dragMs },
                gestureSeekMs = { gestureState.dragSeekPosMs },
                onDragMsChange = { dragMs = it },
                onShowCtrlChange = onShowCtrlChange,
                onShowOption = onShowOption,
                onToggleFull = onToggleFull,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
            )
        }
    }
}

@Composable
private fun PlayerCtrlBarHost(
    viewModel: VideoViewModel,
    state: VideoPlaybackState,
    player: Player?,
    isFull: Boolean,
    subtitlesEnabled: Boolean,
    dragMs: () -> Long?,
    gestureSeekMs: () -> Long?,
    onDragMsChange: (Long?) -> Unit,
    onShowCtrlChange: (Boolean) -> Unit,
    onShowOption: (PlayerDialog) -> Unit,
    onToggleFull: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress by viewModel.playbackProgress.collectAsStateWithLifecycle()
    val durationMs = resolvePlaybackDurationMs(player, progress.durationMs, state.playbackSource?.durationMs)
    val dragSeekMs = dragMs()
    val barMs = (dragSeekMs ?: gestureSeekMs() ?: progress.positionMs)
        .coerceIn(0L, durationMs)
    val sliderVal = if (durationMs > 0L) {
        (barMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val bufferedSliderVal = if (durationMs > 0L) {
        val bufferedPositionMs = player?.bufferedPosition
            ?.takeIf { it > 0L }
            ?: progress.bufferedPositionMs
        (bufferedPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    PlayerBottomControls(
        isPlaying = state.isPlaying,
        playContentDescription = if (state.isPlaying) "暂停" else "播放",
        timeText = remember(barMs / 1000, durationMs / 1000) { formatPlaybackTime(barMs, durationMs) },
        progressValue = sliderVal,
        bufferedProgressValue = bufferedSliderVal,
        progressEnabled = durationMs > 0L,
        isFullscreen = isFull,
        fullscreenContentDescription = if (isFull) "还原" else "全屏",
        onTogglePlay = viewModel::togglePlayPause,
        onToggleFullscreen = onToggleFull,
        onProgressChange = { frac ->
            onShowCtrlChange(true)
            onDragMsChange((durationMs * frac).toLong())
        },
        onProgressChangeFinished = {
            val next = dragMs() ?: return@PlayerBottomControls
            viewModel.seekTo(next)
            onDragMsChange(null)
        },
        modifier = modifier,
        optionActions = {
            PlayerControlTextButton(
                label = "字幕",
                text = if (subtitlesEnabled) "开" else "关",
                onClick = { onShowOption(PlayerDialog.Subtitle) }
            )
            if ((state.playbackSource?.audios?.size ?: 0) > 1) {
                PlayerControlTextButton(
                    label = "音频",
                    text = state.currentAudio?.let { getAudioName(it.id, short = true) } ?: "音频",
                    onClick = { onShowOption(PlayerDialog.Audio) }
                )
            }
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
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var time by remember { mutableStateOf<String?>(null) }
    var battery by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(context, lifecycle, prefs.showTime, prefs.showBattery) {
        time = null
        battery = null
        if (!prefs.showTime && !prefs.showBattery) return@LaunchedEffect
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

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 20.dp)
            .padding(start = 32.dp, end = 28.dp)
    ) {
        time?.let { time ->
            Text(
                text = time,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.align(Alignment.Center)
            )
        }
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (prefs.showNetworkSpeed) {
                val speed by viewModel.downloadSpeedBytesPerSecond.collectAsStateWithLifecycle()
                Text(
                    text = formatPlaybackDownloadSpeed(speed),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.9f)
                )
            }
            battery?.let { batteryPercent ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$batteryPercent%",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                    BatteryLevelIcon(batteryPercent = batteryPercent)
                }
            }
        }
    }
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
