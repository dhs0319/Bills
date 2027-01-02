package com.dhs0319.bills.feature.video.player

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.allowHardware
import coil3.toBitmap
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Replay
import com.composables.icons.materialsymbols.outlined.Skip_next
import com.composables.icons.materialsymbols.outlined.Skip_previous
import com.composables.icons.materialsymbols.outlined.Timer
import com.composables.icons.materialsymbols.outlinedfilled.Play_arrow
import com.dhs0319.bills.core.designsystem.R as DesignSystemR
import com.dhs0319.bills.core.designsystem.component.BiliImageVariant
import com.dhs0319.bills.core.designsystem.component.PlayerControlDefaults
import com.dhs0319.bills.core.designsystem.component.PlaybackProgressBar
import com.dhs0319.bills.core.designsystem.component.PlaybackScrubState
import com.dhs0319.bills.core.designsystem.component.rememberBiliImageRequest
import com.dhs0319.bills.core.designsystem.icon.AppIcons
import com.dhs0319.bills.core.model.PlaybackError
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.model.playbackSpeedOptions
import com.dhs0319.bills.core.playback.audioTracks
import com.dhs0319.bills.feature.video.VideoViewModel
import com.dhs0319.bills.core.video.formatVideoSeconds
import com.dhs0319.bills.feature.video.formatSpeed

private const val AUDIO_SEEK_SECONDS = 15

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoAudioPane(
    modifier: Modifier,
    viewModel: VideoViewModel,
    state: VideoPlaybackState,
    isLandscape: Boolean,
    onBackClick: () -> Unit,
    onGoHome: () -> Unit,
    onReturnToVideo: () -> Unit
) {
    var showTimer by remember { mutableStateOf(false) }
    val detail = state.detail ?: state.detailPlaceholder
    val request = rememberBiliImageRequest(detail?.cover, BiliImageVariant.PlayerCover)
    val cover = rememberAsyncImagePainter(
        model = remember(request) { request?.newBuilder()?.size(960, 540)?.allowHardware(false)?.build() }
    )
    Box(modifier.background(Color(0xFF302E35))) {
        AudioBackdrop(cover)
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            AudioPanel(
                isLandscape = isLandscape,
                viewModel = viewModel,
                state = state,
                cover = cover,
                onBackClick = onBackClick,
                onGoHome = onGoHome,
                onReturnToVideo = onReturnToVideo,
                onTimer = { showTimer = true }
            )
        }
    }
    if (showTimer) {
        ModalBottomSheet(
            onDismissRequest = { showTimer = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                VideoSleepTimerCard(viewModel)
            }
        }
    }
}

@Composable
private fun AudioBackdrop(cover: AsyncImagePainter) {
    val state by cover.state.collectAsStateWithLifecycle()
    val image = (state as? AsyncImagePainter.State.Success)?.result?.image ?: return
    // Reuse the cover and progressively average its colors, including on pre-Android 12 devices.
    val backdrop = remember(image) {
        var bitmap = Bitmap.createScaledBitmap(image.toBitmap(), 96, 64, true)
        repeat(4) { bitmap = Bitmap.createScaledBitmap(bitmap, bitmap.width / 2, bitmap.height / 2, true) }
        bitmap.asImageBitmap()
    }
    val scrim = remember { Brush.verticalGradient(listOf(Color(0x88000000), Color(0xA6000000))) }
    Image(
        bitmap = backdrop,
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        filterQuality = FilterQuality.High,
        colorFilter = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.58f) }) },
        modifier = Modifier.fillMaxSize().drawWithContent {
            drawContent()
            drawRect(scrim)
        }
    )
}

@Composable
private fun AudioPanel(
    isLandscape: Boolean,
    viewModel: VideoViewModel,
    state: VideoPlaybackState,
    cover: Painter,
    onBackClick: () -> Unit,
    onGoHome: () -> Unit,
    onReturnToVideo: () -> Unit,
    onTimer: () -> Unit
) {
    // 横屏和宽屏由详情页处理系统栏，竖屏让背景延伸到状态栏下。
    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding()) {
        val compactHeight = maxHeight < 208.dp
        val compactControls = compactHeight || maxWidth < 340.dp
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(horizontal = PlayerControlDefaults.HorizontalPadding),
                contentAlignment = Alignment.Center
            ) {
                Row(Modifier.align(Alignment.CenterStart)) {
                    PlayerNavigationButtons(onBackClick, onGoHome)
                }
                Text(
                    text = "听视频",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = PlayerControlDefaults.ButtonSize * 2)
                )
                IconButton(
                    onClick = onReturnToVideo,
                    enabled = !state.isPreparing,
                    modifier = Modifier.align(Alignment.CenterEnd).size(PlayerControlDefaults.ButtonSize)
                ) {
                    Icon(
                        painter = painterResource(DesignSystemR.drawable.ic_play_video),
                        contentDescription = "切换到视频",
                        modifier = Modifier.size(PlayerControlDefaults.IconSize)
                    )
                }
            }
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(0.62f)
                    .padding(vertical = if (isLandscape) 4.dp else 8.dp)
                    .then(if (isLandscape && compactHeight) Modifier.clipToBounds() else Modifier),
                contentAlignment = Alignment.Center
            ) {
                if (isLandscape || !compactHeight) AudioCover(cover)
                SegmentSkipButton(viewModel, Modifier.align(Alignment.BottomCenter))
            }
            if (state.playerError != null || state.error != null) {
                Text(
                    (state.error as? PlaybackError.NoPlayableStream)?.message ?: "播放失败，点击播放重试",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AudioControls(viewModel, state, compactControls, onTimer)
            AudioProgress(viewModel, state.ids, state.playbackSource?.durationMs ?: 0L)
        }
    }
}

@Composable
private fun AudioCover(cover: Painter) {
    Image(
        painter = cover,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.widthIn(max = 400.dp).aspectRatio(16f / 9f)
            .clip(MaterialTheme.shapes.large).background(Color.White.copy(alpha = 0.08f))
    )
}

@Composable
private fun AudioControls(
    viewModel: VideoViewModel,
    state: VideoPlaybackState,
    compact: Boolean,
    onTimer: () -> Unit
) {
    var showSpeed by remember { mutableStateOf(false) }
    val timer by viewModel.sleepTimerState.collectAsStateWithLifecycle()
    val queue by viewModel.watchLaterQueue.collectAsStateWithLifecycle()
    val tracks = remember(state.ids, state.biz, state.detail, state.isPreparing, queue) { state.audioTracks(queue) }
    val trackColors = IconButtonDefaults.iconButtonColors(
        contentColor = Color.White,
        disabledContentColor = Color.White.copy(alpha = 0.32f)
    )
    val playing = state.playRequested
    fun skip(deltaMs: Long) {
        val progress = viewModel.playbackProgress.value
        val duration = progress.durationMs.takeIf { it > 0 } ?: state.playbackSource?.durationMs ?: return
        viewModel.seekTo((progress.positionMs + deltaMs).coerceIn(0L, duration.coerceAtLeast(0L)))
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PlayerControlDefaults.HorizontalPadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val sideButton = Modifier.weight(1f, fill = false).size(PlayerControlDefaults.ButtonSize)
        Box(Modifier.weight(1f, fill = false).width(48.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = { showSpeed = true }, modifier = Modifier.size(48.dp, PlayerControlDefaults.ButtonSize)) {
                Text(remember(state.speed) { formatSpeed(state.speed) }, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
            DropdownMenu(expanded = showSpeed, onDismissRequest = { showSpeed = false }) {
                playbackSpeedOptions.forEach { speed ->
                    DropdownMenuItem(
                        text = { Text(formatSpeed(speed)) },
                        onClick = {
                            viewModel.setSpeed(speed)
                            showSpeed = false
                        }
                    )
                }
            }
        }
        AudioSeekButton(forward = false, onSeek = ::skip, modifier = sideButton)
        IconButton(
            onClick = { tracks.previous?.let(viewModel::playAudioTrack) },
            enabled = tracks.previous != null,
            modifier = sideButton,
            colors = trackColors
        ) {
            Icon(MaterialSymbols.Outlined.Skip_previous, contentDescription = "上一首", modifier = Modifier.size(24.dp))
        }
        Box(contentAlignment = Alignment.Center) {
            val size = if (compact) 44.dp else 52.dp
            FilledIconButton(
                onClick = viewModel::togglePlayPause,
                modifier = Modifier.size(size),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.White.copy(alpha = 0.16f),
                    contentColor = Color.White
                )
            ) {
                Icon(
                    imageVector = if (playing) AppIcons.Pause else MaterialSymbols.OutlinedFilled.Play_arrow,
                    contentDescription = if (playing) "暂停" else "播放",
                    modifier = Modifier.size(30.dp)
                )
            }
            if (state.isPreparing || state.playbackState == PlaybackState.Buffering) {
                CircularProgressIndicator(modifier = Modifier.size(size), strokeWidth = 2.dp, color = Color.White)
            }
        }
        IconButton(
            onClick = { tracks.next?.let(viewModel::playAudioTrack) },
            enabled = tracks.next != null,
            modifier = sideButton,
            colors = trackColors
        ) {
            Icon(MaterialSymbols.Outlined.Skip_next, contentDescription = "下一首", modifier = Modifier.size(24.dp))
        }
        AudioSeekButton(forward = true, onSeek = ::skip, modifier = sideButton)
        IconButton(onClick = onTimer, modifier = Modifier.weight(1f, fill = false).size(48.dp, PlayerControlDefaults.ButtonSize)) {
            Icon(
                MaterialSymbols.Outlined.Timer,
                contentDescription = "定时播放",
                modifier = Modifier.size(PlayerControlDefaults.IconSize),
                tint = if (timer.durationMinutes > 0) Color(0xFFFFD580) else Color.White
            )
        }
    }
}

@Composable
private fun AudioSeekButton(forward: Boolean, onSeek: (Long) -> Unit, modifier: Modifier) {
    val seconds = if (forward) AUDIO_SEEK_SECONDS else -AUDIO_SEEK_SECONDS
    val label = if (forward) "快进 $AUDIO_SEEK_SECONDS 秒" else "后退 $AUDIO_SEEK_SECONDS 秒"
    IconButton(onClick = { onSeek(seconds * 1_000L) }, modifier = modifier) {
        Box(Modifier.size(24.dp).clearAndSetSemantics { contentDescription = label }, Alignment.Center) {
            Icon(
                MaterialSymbols.Outlined.Replay,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().scale(if (forward) -1f else 1f, 1f)
            )
            // The number is part of the icon and needs to fit inside the arrow at any font scale.
            val size = with(LocalDensity.current) { 8.dp.toSp() }
            Text(
                text = AUDIO_SEEK_SECONDS.toString(),
                fontSize = size,
                lineHeight = size,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.offset(y = 2.dp)
            )
        }
    }
}

@Composable
private fun AudioProgress(viewModel: VideoViewModel, ids: ResolvedVideoIds, fallbackDurationMs: Long) {
    val progress by viewModel.playbackProgress.collectAsStateWithLifecycle()
    val duration = progress.durationMs.takeIf { it > 0L } ?: fallbackDurationMs.coerceAtLeast(0L)
    val scrubState = remember(ids) { PlaybackScrubState() }
    val seconds = scrubState.displaySeconds(progress.positionMs)
    val label = MaterialTheme.typography.labelSmall
    val style = remember(label) { label.copy(fontFeatureSettings = "tnum") }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = PlayerControlDefaults.ButtonSize)
            .padding(horizontal = PlayerControlDefaults.HorizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(remember(seconds) { formatVideoSeconds(seconds) }, style = style)
        PlaybackProgressBar(
            positionMs = progress.positionMs,
            durationMs = duration,
            bufferedPositionMs = progress.bufferedPositionMs,
            scrubState = scrubState,
            markers = viewModel.segmentMarkers.collectAsStateWithLifecycle().value,
            onSeek = viewModel::seekTo,
            modifier = Modifier.weight(1f)
        )
        Text(remember(duration) { formatVideoSeconds(duration / 1_000L) }, style = style)
    }
}
