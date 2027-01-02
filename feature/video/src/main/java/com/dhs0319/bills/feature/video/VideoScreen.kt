package com.dhs0319.bills.feature.video

import android.content.res.Configuration
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.media3.common.util.UnstableApi
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.model.PlayBiz
import com.dhs0319.bills.core.model.PlaybackSource
import com.dhs0319.bills.core.model.PlaybackStream
import com.dhs0319.bills.core.model.PlayerSettingsState
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoDownloadKind
import com.dhs0319.bills.core.model.VideoDownloadOption
import com.dhs0319.bills.core.model.VideoDownloadOptions
import com.dhs0319.bills.core.model.VideoDownloadRequest
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.video.WebVideoDetails
import com.dhs0319.bills.core.video.formatVideoSeconds
import com.dhs0319.bills.feature.video.action.VideoActionUiState
import com.dhs0319.bills.feature.video.detail.FavoriteFolderSelection
import com.dhs0319.bills.feature.video.detail.FavoriteFolderSheet
import com.dhs0319.bills.feature.video.detail.VideoDetailLayout
import com.dhs0319.bills.feature.video.detail.VideoDetailPage
import com.dhs0319.bills.feature.video.player.VideoAudioPane
import com.dhs0319.bills.feature.video.player.VideoPlayerPane
import com.dhs0319.bills.feature.video.player.VideoPlaybackSidebar
import com.dhs0319.bills.feature.video.player.VideoReturnCover
import com.dhs0319.bills.feature.video.player.hasLandscapeVideo
import com.dhs0319.bills.feature.video.player.playerCover
import java.util.Locale
import kotlinx.coroutines.delay

@Suppress("UnsafeOptInUsageError")
@UnstableApi
@Composable
fun VideoScreen(
    onBack: () -> Unit,
    onGoHome: () -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    onSearchTag: (String) -> Unit,
    onCreateFavoriteFolder: () -> Unit,
    onOpenDownloadCache: () -> Unit,
    onStartDownload: (VideoDownloadRequest) -> Unit,
    viewModel: VideoViewModel,
    playbackSurfaceVisible: @Composable () -> Boolean,
    ownsPlaybackSession: Boolean,
    pageActive: Boolean,
    exiting: Boolean,
    animated: Boolean,
    page: VideoPageViewModel,
    routeTarget: VideoTarget,
    expandWatchLaterOnOpen: Boolean = false,
) {
    val liveState = if (ownsPlaybackSession) {
        viewModel.videoState.collectAsStateWithLifecycle().value.takeIf { page.canShowPlayback(routeTarget, it) }
    } else null
    val canInteract = pageActive && liveState != null
    var hasShownPlayer by remember { mutableStateOf(false) }
    val viewer = remember(viewModel, pageActive) { viewModel.detailViewer() }
    // Back can close the session before the exit animation ends. Keep the waiting pane
    // mounted during that animation without retaining a playing surface.
    var waitingPreview by remember(viewer) { mutableStateOf<VideoPlaybackState?>(null) }
    val exitingPreview = if (!pageActive && liveState == null) waitingPreview else null
    val showPlayer = exitingPreview != null || liveState != null && (pageActive || hasShownPlayer)
    val retained = page.presentationFor(viewer)
    val videoState = liveState ?: exitingPreview ?: EMPTY_VIDEO_STATE
    val keptDetail = retained?.takeIf {
        liveState == null || liveState.detailLoading && liveState.target == it.target
    }?.detail
    val displayDetail = keptDetail?.detail ?: videoState.detail
    val displayIds = keptDetail?.ids ?: videoState.ids
    val actionUiState = if (showPlayer) viewModel.actionUiState.collectAsStateWithLifecycle() else null
    val displayActions = actionUiState?.value?.takeIf { it.initialized && it.aid == displayIds.aid }
        ?: page.actions.takeIf { retained != null && it.aid == displayIds.aid }
        ?: EMPTY_VIDEO_ACTIONS
    if (canInteract) {
        val versionFor = remember(viewModel) { viewModel::playbackDetailVersion }
        SideEffect {
            if (!hasShownPlayer) hasShownPlayer = true
            waitingPreview = videoState.takeIf { it.waitingForPlay && !it.isAudioOnly }
            page.bindPlayback()
            page.rememberDetail(videoState, versionFor)
            page.rememberActions(displayActions, videoState.ids.aid)
        }
    }
    // Keep the preview image mounted until this surface receives a frame.
    var returning by remember { mutableStateOf(retained != null) }
    val previousFrame = remember { if (retained != null) videoState.renderedFrameCount else 0L }
    val showReturnCover = !showPlayer || returning && !videoState.canDismissReturnCover(previousFrame)
    if (returning && !showReturnCover) SideEffect { returning = false }
    if (!returning && !showPlayer && retained != null) SideEffect { returning = true }
    val settingsState = if (showPlayer) {
        viewModel.settingsState.collectAsStateWithLifecycle(initialValue = DEFAULT_VIDEO_SETTINGS).value
    } else DEFAULT_VIDEO_SETTINGS
    val act = LocalActivity.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isExpandedWidth = LocalWindowInfo.current.containerSize.width >= with(LocalDensity.current) { 840.dp.roundToPx() }
    val insetPlayer = isLandscape || isExpandedWidth
    val themeUsesDarkSystemBarIcons = MaterialTheme.colorScheme.background.luminance() > 0.5f
    var isFull by rememberSaveable { mutableStateOf(false) }
    var downloadSheetOn by rememberSaveable { mutableStateOf(false) }
    val audioOnly = liveState?.isAudioOnly ?: page.wasAudioOnly(viewer)
    val fullOn = videoFullscreen(
        requested = isFull && !audioOnly,
        autoRotate = pageActive && !audioOnly && settingsState.playback.autoRotateFullscreen,
        state = videoState
    )
    var showPlaybackSettings by remember(fullOn, videoState.waitingForPlay) {
        mutableStateOf(false)
    }
    // Keep completed requests when fullscreen temporarily removes the detail pane.
    val extras = if (displayDetail?.needsWebExtras == true && displayIds.aid > 0) {
        remember(page, displayIds.aid, viewer) { page.extrasFor(displayIds.aid, viewer, viewModel.webDetails) }
    } else null
    val owner = displayDetail?.owner
    val ownerCounts = if (owner != null && owner.mid > 0 && displayDetail.staffs.isEmpty() &&
        (extras != null || (keptDetail?.biz ?: videoState.biz) == PlayBiz.PGC && owner.arcCountText == null)
    ) {
        val mid = owner.mid
        val counts = extras?.counts ?: remember(mid, viewer) { mutableStateOf<WebVideoDetails.OwnerCounts?>(null) }
        if (canInteract) LaunchedEffect(counts, mid) {
            if (counts.value == null) counts.value = viewModel.webDetails.ownerCounts(mid)
        }
        counts
    } else null
    val loadSeasonPublishTimes = remember(viewModel) { viewModel::loadSeasonPublishTimes }
    val loadPageCovers = remember(viewModel) { viewModel::loadPageCovers }
    val downloadClick = remember { { downloadSheetOn = true } }
    val handleBack: () -> Unit = {
        if (isFull || fullOn) isFull = false
        else if (!canInteract || !viewModel.popPage()) onBack()
    }

    // Register as soon as this route is on top, even while the playback session is opening.
    BackHandler(enabled = pageActive, onBack = handleBack)

    if (audioOnly && (isFull || showPlaybackSettings)) {
        SideEffect {
            isFull = false
            showPlaybackSettings = false
        }
    }

    if (act != null && pageActive) {
        val win = act.window
        val ctrl = remember(win) { WindowInsetsControllerCompat(win, win.decorView) }
        val restoreLightSystemBars by rememberUpdatedState(themeUsesDarkSystemBarIcons)
        val lightStatusBars = !fullOn && insetPlayer && themeUsesDarkSystemBarIcons
        val lightNavigationBars = !fullOn && themeUsesDarkSystemBarIcons

        LaunchedEffect(ctrl, lightStatusBars, lightNavigationBars) {
            ctrl.isAppearanceLightStatusBars = lightStatusBars
            ctrl.isAppearanceLightNavigationBars = lightNavigationBars
        }

        LaunchedEffect(ctrl, fullOn) {
            if (fullOn) {
                ctrl.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                ctrl.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                ctrl.show(WindowInsetsCompat.Type.systemBars())
            }
        }

        DisposableEffect(ctrl) {
            onDispose {
                ctrl.isAppearanceLightStatusBars = restoreLightSystemBars
                ctrl.isAppearanceLightNavigationBars = restoreLightSystemBars
                ctrl.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val detailStateHolder = rememberSaveableStateHolder()
    VideoDetailLayout(
        isLandscape = isLandscape,
        isExpandedWidth = isExpandedWidth,
        playerOnly = fullOn,
        audioOnly = audioOnly,
        exiting = exiting,
        animated = animated,
        player = { modifier ->
            Box(modifier) {
                if (showPlayer && audioOnly) {
                    VideoAudioPane(
                        modifier = Modifier.fillMaxSize(),
                        viewModel = viewModel,
                        state = videoState,
                        isLandscape = isLandscape,
                        onBackClick = handleBack,
                        onGoHome = onGoHome,
                        onReturnToVideo = {
                            viewModel.setAudioOnly(false) { context.showAppToast("恢复视频失败，请重试") }
                        }
                    )
                } else if (showPlayer) {
                    VideoPlayerPane(
                        playbackSurfaceVisible = playbackSurfaceVisible,
                        canInteract = canInteract,
                        modifier = Modifier.fillMaxSize(),
                        viewModel = viewModel,
                        state = videoState,
                        settingsState = settingsState,
                        returnCoverVisible = showReturnCover,
                        isFull = fullOn,
                        onToggleFull = { isFull = !isFull },
                        onBackClick = handleBack,
                        onGoHome = onGoHome,
                        onShowPlaybackSettings = { showPlaybackSettings = true },
                        onOpenAudioOnly = {
                            viewModel.setAudioOnly(true) { context.showAppToast("切换听视频失败，请重试") }
                        }
                    )
                }
                if (showReturnCover) {
                    VideoReturnCover(
                        url = keptDetail?.detail?.cover ?: videoState.playerCover,
                        title = displayDetail?.title,
                        modifier = Modifier.zIndex(if (showPlayer && videoState.waitingForPlay) -1f else 1f),
                    )
                }
            }
        }
    ) { summaryModifier, tabsModifier ->
        detailStateHolder.SaveableStateProvider("video_detail") {
            VideoDetailPage(
                summaryModifier = summaryModifier,
                tabsModifier = tabsModifier,
                isLandscape = isLandscape,
                isExpandedWidth = isExpandedWidth,
                detail = displayDetail,
                extras = extras,
                ownerCounts = ownerCounts,
                detailPlaceholder = videoState.detailPlaceholder,
                ids = displayIds,
                detailLoading = videoState.detailLoading && keptDetail == null,
                detailError = videoState.detailError,
                detailConnectionFailed = videoState.detailConnectionFailed,
                pageActive = canInteract,
                actionState = displayActions,
                commentSource = (videoState.target ?: retained?.target ?: routeTarget).src,
                onOpenVideo = viewModel::openTarget,
                onAddToWatchLater = viewModel::addToWatchLater,
                watchLaterQueue = if (showPlayer) viewModel.watchLaterQueue else null,
                expandWatchLaterOnOpen = expandWatchLaterOnOpen,
                onSelectWatchLater = viewModel::selectWatchLater,
                onLoadMoreWatchLater = viewModel::loadMoreWatchLater,
                onToggleQueueOrder = viewModel::toggleQueueOrder,
                loadSeasonPublishTimes = if (canInteract && extras == null) loadSeasonPublishTimes else null,
                loadPageCovers = if (canInteract && extras == null) loadPageCovers else null,
                onOpenSpace = onOpenSpace,
                onSearchTag = onSearchTag,
                onDownloadClick = downloadClick,
                onToggleLike = viewModel::toggleLike,
                onToggleDislike = viewModel::toggleDislike,
                onToggleFollow = viewModel::toggleFollow,
                onRetryTeam = viewModel::retryTeamFollowing,
                viewer = viewer,
                isLoggedIn = viewModel::isLoggedIn,
                onSubmitCoins = viewModel::submitCoins,
                onOpenFavoritePicker = {
                    if (canInteract) viewModel.loadFavoriteFolders { folders ->
                        page.favoritePicker = FavoriteFolderSelection(displayIds.aid, viewer, folders)
                    }
                },
                onOpenEpisode = viewModel::switchEpisode,
                onSwitchPage = viewModel::switchPage,
                onSeekTo = { positionMs ->
                    viewModel.seekToFromComment(positionMs) { locatedPositionMs ->
                        context.showAppToast("已定位至 ${formatDuration(locatedPositionMs)}")
                    }
                },
                paneOverlay = if (showPlaybackSettings) {
                    {
                        VideoPlaybackSidebar(
                            state = videoState,
                            settingsState = settingsState,
                            viewModel = viewModel,
                            onDismiss = { showPlaybackSettings = false }
                        )
                    }
                } else {
                    null
                }
            )
        }
    }

    if (canInteract) {
        page.favoritePicker?.let { picker ->
            if (picker.aid != displayIds.aid || picker.viewer != viewer) {
                SideEffect { page.favoritePicker = null }
            } else {
                FavoriteFolderSheet(
                    selection = picker,
                    loading = displayActions.favoriteLoading,
                    saving = displayActions.favoriteSaving,
                    onCreate = onCreateFavoriteFolder,
                    onSave = { original, selected, onSuccess ->
                        viewModel.saveFavoriteFolders(picker.aid, viewer, original, selected, onSuccess)
                    },
                    onDismiss = { page.favoritePicker = null }
                )
            }
        }
    }

    if (canInteract && downloadSheetOn) {
        val sheetVideoQuality = videoState.currentStream?.quality ?: 80
        val sheetAudioQuality = videoState.currentAudio?.id ?: 0
        DownloadTaskSheet(
            currentVideoQuality = sheetVideoQuality,
            currentAudioQuality = sheetAudioQuality,
            canStartDownload = viewModel.currentDownloadRequest(
                kind = VideoDownloadKind.VIDEO,
                videoQuality = sheetVideoQuality,
                audioQuality = sheetAudioQuality
            ) != null,
            onDismiss = { downloadSheetOn = false },
            onOpenCache = {
                downloadSheetOn = false
                onOpenDownloadCache()
            },
            onStart = { kind, videoQuality, audioQuality ->
                val request = viewModel.currentDownloadRequest(
                    kind = kind,
                    videoQuality = videoQuality,
                    audioQuality = audioQuality
                ) ?: error("下载参数无效")
                onStartDownload(request)
            }
        )
    }

    if (canInteract && actionUiState != null) VideoFeedback(viewModel, actionUiState)
}

private val EMPTY_VIDEO_ACTIONS = VideoActionUiState()
private val EMPTY_VIDEO_STATE = VideoPlaybackState(biz = PlayBiz.UGC, detailLoading = true)
private val DEFAULT_VIDEO_SETTINGS = PlayerSettingsState()

@Composable
internal fun videoFullscreen(requested: Boolean, autoRotate: Boolean, state: VideoPlaybackState): Boolean {
    if (!autoRotate || !state.hasLandscapeVideo) return requested
    val activity = LocalActivity.current ?: return requested
    if (activity.isInMultiWindowMode) return requested
    if (requested) {
        DisposableEffect(activity) {
            val previousOrientation = activity.requestedOrientation
            val target = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            if (previousOrientation != target) activity.requestedOrientation = target
            onDispose {
                if (previousOrientation != target && activity.requestedOrientation == target) {
                    activity.requestedOrientation = previousOrientation
                }
            }
        }
    }
    val configuration = LocalConfiguration.current
    if (configuration.smallestScreenWidthDp >= 600) return requested
    val bounds = LocalWindowInfo.current.containerSize
    return videoFullscreenReady(
        requested,
        landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
        wideWindow = bounds.width > bounds.height
    )
}

internal enum class VideoFullscreenPhase {
    Inline, Entering, Rotated, AlreadyLandscape, Exiting;

    // 配置和窗口可能分两帧到达。只有从竖屏完成了横转，退出才需要避开中间的横屏分栏。
    fun next(requested: Boolean, landscape: Boolean, wideWindow: Boolean): VideoFullscreenPhase = when {
        !requested -> if (wideWindow && (this == Rotated || this == Exiting)) Exiting else Inline
        !landscape || !wideWindow -> Entering
        this == Inline || this == AlreadyLandscape -> AlreadyLandscape
        else -> Rotated
    }
}

@Composable
internal fun videoFullscreenReady(requested: Boolean, landscape: Boolean, wideWindow: Boolean): Boolean {
    var previous by remember { mutableStateOf(VideoFullscreenPhase.Inline) }
    val phase = previous.next(requested, landscape, wideWindow)
    if (phase != previous) SideEffect { previous = phase }
    if (phase != VideoFullscreenPhase.Entering && phase != VideoFullscreenPhase.Exiting) return requested
    // 反向点击时丢弃上一次等待。系统忽略方向请求时，仍允许在当前窗口进出全屏。
    var timedOut by remember(phase) { mutableStateOf(false) }
    LaunchedEffect(phase) {
        delay(500)
        timedOut = true
        if (!requested) previous = VideoFullscreenPhase.Inline
    }
    return if (timedOut) requested else !requested
}

@Composable
private fun VideoFeedback(viewModel: VideoViewModel, actions: State<VideoActionUiState>) {
    val context = LocalContext.current
    val watchLaterMessage by viewModel.watchLaterMessage.collectAsStateWithLifecycle()
    actions.value.message?.let { message ->
        LaunchedEffect(message, context) {
            context.showAppToast(message)
            viewModel.consumeActionMessage()
        }
    }
    watchLaterMessage?.let { message ->
        LaunchedEffect(message, context) {
            context.showAppToast(message)
            viewModel.consumeWatchLaterMessage()
        }
    }
    if (actions.value.dislikeThanksVisible) {
        AlertDialog(
            onDismissRequest = viewModel::consumeDislikeThanks,
            confirmButton = {
                TextButton(onClick = viewModel::consumeDislikeThanks) {
                    Text("知道了")
                }
            },
            title = { Text("感谢反馈") },
            text = { Text("我们会减少类似内容的推荐") }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DownloadTaskSheet(
    currentVideoQuality: Int,
    currentAudioQuality: Int,
    canStartDownload: Boolean,
    onDismiss: () -> Unit,
    onOpenCache: () -> Unit,
    onStart: (VideoDownloadKind, Int, Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var kind by rememberSaveable { mutableStateOf(VideoDownloadKind.VIDEO) }
    var videoQuality by rememberSaveable {
        mutableIntStateOf(currentVideoQuality.takeIf { it > 0 } ?: 80)
    }
    var audioQuality by rememberSaveable {
        mutableIntStateOf(currentAudioQuality.takeIf { it > 0 } ?: 0)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("下载", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = kind == VideoDownloadKind.VIDEO,
                    onClick = { kind = VideoDownloadKind.VIDEO },
                    label = { Text("下载视频") }
                )
                FilterChip(
                    selected = kind == VideoDownloadKind.AUDIO,
                    onClick = { kind = VideoDownloadKind.AUDIO },
                    label = { Text("下载音频") }
                )
            }
            if (kind == VideoDownloadKind.VIDEO) {
                DownloadOptionGroup(
                    title = "画质",
                    options = VideoDownloadOptions.videoQualities,
                    selected = videoQuality,
                    onSelect = { videoQuality = it }
                )
            }
            DownloadOptionGroup(
                title = "音质",
                options = VideoDownloadOptions.audioQualities,
                selected = audioQuality,
                onSelect = { audioQuality = it }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenCache,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("查看缓存")
                }
                Button(
                    onClick = { onStart(kind, videoQuality, audioQuality) },
                    enabled = canStartDownload,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (kind == VideoDownloadKind.VIDEO) "下载视频" else "下载音频")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadOptionGroup(
    title: String,
    options: List<VideoDownloadOption>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = option.value == selected,
                    onClick = { onSelect(option.value) },
                    label = { Text(option.label) }
                )
            }
        }
    }
}

internal fun formatDuration(ms: Long): String = formatVideoSeconds(ms.coerceAtLeast(0) / 1000)

internal fun formatSpeed(speed: Float): String {
    val num = if (speed % 1f == 0f) {
        String.format(Locale.ROOT, "%.1f", speed)
    } else {
        String.format(Locale.ROOT, "%.2f", speed).trimEnd('0').trimEnd('.')
    }
    return "${num}x"
}

internal fun getCodecName(codecId: Int): String {
    return when (codecId) {
        7 -> "AVC/H.264"
        12 -> "HEVC/H.265"
        13 -> "AV1"
        else -> "未知 $codecId"
    }
}

internal fun getAudioName(audioId: Int): String {
    return when (audioId) {
        30216 -> "64K"
        30232 -> "132K"
        30280 -> "192K"
        30250 -> "杜比全景声"
        30251 -> "Hi-Res 无损"
        else -> "音频 $audioId"
    }
}

internal fun getQualityName(
    source: PlaybackSource?,
    stream: PlaybackStream?
): String {
    source ?: return "画质"
    stream ?: return "画质"
    val option = source.qualityOptions.firstOrNull { it.quality == stream.quality }
    val label = option?.displayDescription?.takeIf(String::isNotBlank)
        ?: option?.description?.takeIf(String::isNotBlank)
        ?: stream.description.takeIf(String::isNotBlank)
        ?: "画质"
    return label.substringBefore(' ').ifBlank { label }
}


