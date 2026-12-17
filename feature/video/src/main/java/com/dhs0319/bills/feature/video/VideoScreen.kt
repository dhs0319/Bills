package com.dhs0319.bills.feature.video

import android.content.res.Configuration
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.unit.dp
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
import com.dhs0319.bills.core.model.PlaybackSource
import com.dhs0319.bills.core.model.PlaybackStream
import com.dhs0319.bills.core.model.PlayerSettingsState
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoDownloadKind
import com.dhs0319.bills.core.model.VideoDownloadOption
import com.dhs0319.bills.core.model.VideoDownloadOptions
import com.dhs0319.bills.core.model.VideoDownloadRequest
import com.dhs0319.bills.core.video.formatVideoSeconds
import com.dhs0319.bills.feature.video.action.VideoActionUiState
import com.dhs0319.bills.feature.video.detail.VideoDetailLayout
import com.dhs0319.bills.feature.video.detail.VideoDetailPage
import com.dhs0319.bills.feature.video.detail.VideoExtras
import com.dhs0319.bills.feature.video.player.VideoAudioPane
import com.dhs0319.bills.feature.video.player.VideoPlayerPane
import com.dhs0319.bills.feature.video.player.VideoPlaybackSidebar
import java.util.Locale

@Suppress("UnsafeOptInUsageError")
@UnstableApi
@Composable
fun VideoScreen(
    onBack: () -> Unit,
    onGoHome: () -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenDownloadCache: () -> Unit,
    onStartDownload: (VideoDownloadRequest) -> Unit,
    viewModel: VideoViewModel,
    playbackSurfaceVisible: State<Boolean>,
    expandWatchLaterOnOpen: Boolean = false,
    hostExpanded: Boolean = true
) {
    val videoState by viewModel.videoState.collectAsStateWithLifecycle()
    val actionUiState = viewModel.actionUiState.collectAsStateWithLifecycle()
    val settingsState by viewModel.settingsState.collectAsStateWithLifecycle(initialValue = PlayerSettingsState())
    val act = LocalActivity.current
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isExpandedWidth = configuration.screenWidthDp >= 840
    val insetPlayer = isLandscape || isExpandedWidth
    val themeUsesDarkSystemBarIcons = MaterialTheme.colorScheme.background.luminance() > 0.5f
    var isFull by rememberSaveable { mutableStateOf(false) }
    var downloadSheetOn by rememberSaveable { mutableStateOf(false) }
    val audioOnly = videoState.isAudioOnly
    val fullOn = hostExpanded && isFull && !audioOnly
    var showPlaybackSettings by remember(fullOn, hostExpanded, videoState.waitingForPlay) {
        mutableStateOf(false)
    }
    val isPortraitVideo = remember(videoState.currentStream) {
        val stream = videoState.currentStream ?: return@remember false
        (stream.width ?: 0) in 1..<(stream.height ?: 0)
    }
    val openTarget = remember(viewModel) {
        { target: VideoTarget -> viewModel.openTarget(target) }
    }
    val switchPage = remember(viewModel) {
        { cid: Long -> viewModel.switchPage(cid) }
    }
    val switchEpisode = remember(viewModel) {
        { target: VideoTarget -> viewModel.switchEpisode(target) }
    }
    // Keep completed requests when fullscreen temporarily removes the detail pane.
    val extras = if (videoState.detail?.needsWebExtras == true) {
        remember(videoState.ids.aid) { VideoExtras(viewModel.webDetails, videoState.ids.aid) }
    } else null
    val loadSeasonPublishTimes = remember(viewModel) { viewModel::loadSeasonPublishTimes }
    val loadPageCovers = remember(viewModel) { viewModel::loadPageCovers }
    val downloadClick = remember { { downloadSheetOn = true } }
    val handleBack = {
        if (fullOn) {
            isFull = false
        } else if (!viewModel.popPage()) {
            onBack()
        } else {
            Unit
        }
    }

    if (hostExpanded) {
        BackHandler {
            handleBack()
        }
    }

    LaunchedEffect(audioOnly) {
        if (audioOnly) {
            isFull = false
            showPlaybackSettings = false
        }
    }

    LaunchedEffect(hostExpanded) {
        if (!hostExpanded) {
            downloadSheetOn = false
        }
    }

    if (act != null) {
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

    val requestedOrientation = if (fullOn && settingsState.playback.autoRotateFullscreen && !isPortraitVideo) {
        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    } else {
        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    DisposableEffect(act, requestedOrientation) {
        act?.requestedOrientation = requestedOrientation
        onDispose { }
    }

    val detailStateHolder = rememberSaveableStateHolder()
    VideoDetailLayout(
        isLandscape = isLandscape,
        isExpandedWidth = isExpandedWidth,
        playerOnly = !hostExpanded || fullOn,
        audioOnly = audioOnly,
        player = { modifier ->
            if (audioOnly) {
                VideoAudioPane(
                    modifier = modifier,
                    viewModel = viewModel,
                    state = videoState,
                    padStatusBar = !insetPlayer,
                    onBackClick = handleBack,
                    onGoHome = onGoHome,
                    onReturnToVideo = {
                        viewModel.setAudioOnly(false) { context.showAppToast("恢复视频失败，请重试") }
                    }
                )
            } else {
                VideoPlayerPane(
                    playbackSurfaceVisible = playbackSurfaceVisible,
                    modifier = modifier,
                    viewModel = viewModel,
                    state = videoState,
                    settingsState = settingsState,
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
        }
    ) { summaryModifier, tabsModifier ->
        detailStateHolder.SaveableStateProvider("video_detail") {
            VideoDetailPage(
                summaryModifier = summaryModifier,
                tabsModifier = tabsModifier,
                isLandscape = isLandscape,
                isExpandedWidth = isExpandedWidth,
                detail = videoState.detail,
                extras = extras,
                detailPlaceholder = videoState.detailPlaceholder,
                ids = videoState.ids,
                detailLoading = videoState.detailLoading,
                detailError = videoState.detailError,
                detailConnectionFailed = videoState.detailConnectionFailed,
                actionState = actionUiState.value,
                commentSource = viewModel.commentSource,
                onOpenVideo = openTarget,
                onAddToWatchLater = viewModel::addToWatchLater,
                watchLaterQueue = viewModel.watchLaterQueue,
                expandWatchLaterOnOpen = expandWatchLaterOnOpen,
                onSelectWatchLater = viewModel::selectWatchLater,
                onLoadMoreWatchLater = viewModel::loadMoreWatchLater,
                onToggleQueueOrder = viewModel::toggleQueueOrder,
                loadSeasonPublishTimes = if (extras == null) loadSeasonPublishTimes else null,
                loadPageCovers = if (extras == null) loadPageCovers else null,
                onOpenSpace = onOpenSpace,
                onSearchTag = onSearchTag,
                onDownloadClick = downloadClick,
                onToggleLike = viewModel::toggleLike,
                onToggleDislike = viewModel::toggleDislike,
                onToggleFollow = viewModel::toggleFollow,
                isSelf = viewModel::isSelf,
                isLoggedIn = viewModel::isLoggedIn,
                onSubmitCoins = viewModel::submitCoins,
                onLoadFavoriteFolders = viewModel::loadFavoriteFolders,
                onSaveFavoriteFolders = viewModel::saveFavoriteFolders,
                onOpenEpisode = switchEpisode,
                onSwitchPage = switchPage,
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

    if (hostExpanded && downloadSheetOn) {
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

    VideoFeedback(viewModel, actionUiState)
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

internal fun formatPlaybackTime(
    posMs: Long,
    durMs: Long
): String {
    return "${formatDuration(posMs)} / ${formatDuration(durMs)}"
}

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

internal fun getAudioName(
    audioId: Int,
    short: Boolean = false
): String {
    return when (audioId) {
        30216 -> "64K"
        30232 -> "132K"
        30280 -> "192K"
        30250 -> if (short) "杜比" else "杜比全景声"
        30251 -> if (short) "无损" else "Hi-Res 无损"
        else -> if (short) "音频" else "音频 $audioId"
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


