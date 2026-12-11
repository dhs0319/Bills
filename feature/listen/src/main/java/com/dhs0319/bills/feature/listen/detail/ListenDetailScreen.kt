package com.dhs0319.bills.feature.listen.detail

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Queue_music
import com.composables.icons.materialsymbols.outlined.Skip_next
import com.composables.icons.materialsymbols.outlined.Skip_previous
import com.composables.icons.materialsymbols.outlined.Timer
import com.composables.icons.materialsymbols.outlinedfilled.Play_arrow
import coil3.compose.AsyncImage
import com.dhs0319.bills.core.designsystem.component.SleepTimerSettings
import com.dhs0319.bills.core.designsystem.component.BiliImageVariant
import com.dhs0319.bills.core.designsystem.component.AnimatedLiveBadge
import com.dhs0319.bills.core.designsystem.component.UploaderBadge
import com.dhs0319.bills.core.designsystem.component.rememberBiliImageRequest
import com.dhs0319.bills.core.designsystem.icon.AppIcons
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.model.PlaybackProgress
import com.dhs0319.bills.core.model.VideoSleepTimerState
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

@Composable
fun ListenDetailScreen(
    oid: Long,
    itemType: Int,
    subId: Long,
    title: String,
    author: String,
    cover: String,
    onBack: () -> Unit,
    audioOnlySource: Boolean = false,
    viewModel: ListenDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sleepTimerState by viewModel.sleepTimerState.collectAsStateWithLifecycle()
    val leavePage = {
        if (audioOnlySource) viewModel.restoreVideoAudio(onBack) else onBack()
    }

    BackHandler(enabled = audioOnlySource, onBack = leavePage)

    LaunchedEffect(oid, itemType, subId, title, author, cover, audioOnlySource) {
        if (audioOnlySource) {
            viewModel.loadCurrentAudio()
        } else {
            viewModel.load(oid, itemType, subId, title, author, cover)
        }
    }

    ListenDetailPage(
        title = title,
        author = author,
        cover = cover,
        state = state,
        sleepTimerState = sleepTimerState,
        progressFlow = viewModel.playbackProgress,
        onBack = leavePage,
        onSeek = viewModel::seekTo,
        onTogglePlayPause = viewModel::togglePlayPause,
        onSetSleepTimer = viewModel::setSleepTimer
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListenDetailPage(
    title: String,
    author: String,
    cover: String,
    state: ListenDetailUiState,
    sleepTimerState: VideoSleepTimerState,
    progressFlow: Flow<PlaybackProgress>,
    onBack: () -> Unit,
    onSeek: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSetSleepTimer: (Int, Boolean) -> Unit
) {
    var showPlaylist by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    val playlist = remember(title, author, cover) {
        listOf(ListenPlaylistItem(title = title, author = author, cover = cover))
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("听视频") },
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(MirroredSymbols.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { showSleepTimer = true }) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Timer,
                            contentDescription = "定时播放",
                            tint = if (sleepTimerState.durationMinutes > 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .consumeWindowInsets(innerPadding)
        val errorMsg = state.errorMessage
        if (state.isLoading) {
            Box(modifier = contentModifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (errorMsg != null) {
            Box(
                modifier = contentModifier.padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = errorMsg,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 520.dp).verticalScroll(rememberScrollState())
                )
            }
        } else {
            ListenPlayerContent(
                title = title,
                author = author,
                cover = cover,
                state = state,
                progressFlow = progressFlow,
                onSeek = onSeek,
                onTogglePlayPause = onTogglePlayPause,
                playlistSize = playlist.size,
                onOpenPlaylist = { showPlaylist = true },
                modifier = contentModifier
            )
        }
    }

    if (showPlaylist) {
        ListenPlaylistSheet(
            playlistItems = playlist,
            onDismiss = { showPlaylist = false }
        )
    }

    if (showSleepTimer) {
        ListenSleepTimerSheet(
            state = sleepTimerState,
            onSetSleepTimer = onSetSleepTimer,
            onDismiss = { showSleepTimer = false }
        )
    }
}

@Composable
private fun ListenPlayerContent(
    title: String,
    author: String,
    cover: String,
    state: ListenDetailUiState,
    progressFlow: Flow<PlaybackProgress>,
    onSeek: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    playlistSize: Int,
    onOpenPlaylist: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier.padding(horizontal = 24.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        val availableHeight = maxHeight
        val compact = availableHeight < 360.dp
        val gap = if (compact) 12.dp else 24.dp
        val sideBySide = maxWidth >= 960.dp || (maxWidth >= 480.dp && maxWidth > maxHeight)
        val metadataScrollState = rememberScrollState()
        val progress: @Composable (Modifier) -> Unit = { progressModifier ->
            ListenProgress(
                progressFlow = progressFlow,
                fallbackDurationMs = state.durationMs,
                initialPositionMs = state.initialPositionMs,
                onSeek = onSeek,
                modifier = progressModifier
            )
        }
        val controls: @Composable () -> Unit = {
            if (availableHeight < 240.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    progress(Modifier)
                    ListenTransportControls(
                        state = state,
                        canSwitchTracks = playlistSize > 1,
                        compact = true,
                        onTogglePlayPause = onTogglePlayPause
                    )
                    PlaylistButton(itemCount = playlistSize, onClick = onOpenPlaylist)
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 24.dp)
                ) {
                    progress(Modifier)
                    ListenTransportControls(
                        state = state,
                        canSwitchTracks = playlistSize > 1,
                        compact = compact,
                        onTogglePlayPause = onTogglePlayPause
                    )
                    PlaylistButton(itemCount = playlistSize, onClick = onOpenPlaylist)
                }
            }
        }

        if (sideBySide) {
            Row(
                modifier = Modifier.widthIn(max = 1040.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (maxWidth >= 840.dp) 48.dp else 24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(0.44f), contentAlignment = Alignment.Center) {
                    ListenArtwork(
                        cover = cover,
                        title = title,
                        modifier = Modifier.heightIn(max = availableHeight)
                    )
                }
                Column(
                    modifier = Modifier.weight(0.56f).heightIn(max = availableHeight),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ListenMetadata(
                        title = title,
                        author = author,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(metadataScrollState)
                    )
                    Spacer(Modifier.height(gap))
                    controls()
                }
            }
        } else {
            Column(
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = availableHeight),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Measure the controls and metadata first, then give the artwork the remaining height.
                Column(
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ListenArtwork(
                        cover = cover,
                        title = title,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.height(gap))
                    ListenMetadata(
                        title = title,
                        author = author,
                        modifier = Modifier.fillMaxWidth().verticalScroll(metadataScrollState)
                    )
                }
                Spacer(Modifier.height(gap))
                controls()
            }
        }
    }
}

@Composable
private fun ListenArtwork(cover: String, title: String, modifier: Modifier = Modifier) {
    val imageRequest = rememberBiliImageRequest(cover, BiliImageVariant.PlayerCover)
    var artworkAspectRatio by remember(cover) { mutableFloatStateOf(16f / 9f) }

    AsyncImage(
        model = imageRequest,
        contentDescription = title,
        modifier = modifier
            .layout { measurable, constraints ->
                // Read the ratio during measurement so image loading and resizing don't require recomposition.
                val ratio = artworkAspectRatio
                val artworkWidth = minOf(constraints.maxWidth, (constraints.maxHeight * ratio).roundToInt())
                val artworkHeight = (artworkWidth / ratio).roundToInt().coerceAtMost(constraints.maxHeight)
                val image = measurable.measure(Constraints.fixed(artworkWidth, artworkHeight))
                val width = constraints.constrainWidth(image.width)
                val height = constraints.constrainHeight(image.height)
                layout(width, height) {
                    image.placeRelative((width - image.width) / 2, (height - image.height) / 2)
                }
            }
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentScale = ContentScale.Fit,
        onSuccess = { result ->
            val image = result.result.image
            if (image.width > 0 && image.height > 0) {
                artworkAspectRatio = image.width.toFloat() / image.height
            }
        }
    )
}

@Composable
private fun ListenMetadata(
    title: String,
    author: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title.isNotEmpty()) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (author.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UploaderBadge()
                Text(
                    text = author,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ListenTransportControls(
    state: ListenDetailUiState,
    canSwitchTracks: Boolean,
    compact: Boolean,
    onTogglePlayPause: () -> Unit
) {
    val disabledColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = {}, enabled = canSwitchTracks, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = MaterialSymbols.Outlined.Skip_previous,
                contentDescription = "上一首",
                tint = if (canSwitchTracks) MaterialTheme.colorScheme.onSurface else disabledColor
            )
        }
        FilledIconButton(
            onClick = onTogglePlayPause,
            enabled = state.audioUrl != null,
            modifier = Modifier.size(if (compact) 56.dp else 68.dp),
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledContentColor = disabledColor
            )
        ) {
            if (state.isPreparing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(if (compact) 20.dp else 24.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = if (state.playWhenReady) AppIcons.Pause else MaterialSymbols.OutlinedFilled.Play_arrow,
                    contentDescription = if (state.playWhenReady) "暂停" else "播放",
                    modifier = Modifier.size(if (compact) 24.dp else 30.dp)
                )
            }
        }
        IconButton(onClick = {}, enabled = canSwitchTracks, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = MaterialSymbols.Outlined.Skip_next,
                contentDescription = "下一首",
                tint = if (canSwitchTracks) MaterialTheme.colorScheme.onSurface else disabledColor
            )
        }
    }
}

@Composable
private fun PlaylistButton(itemCount: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(MaterialSymbols.Outlined.Queue_music, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("播放列表 · $itemCount")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListenPlaylistSheet(
    playlistItems: List<ListenPlaylistItem>,
    onDismiss: () -> Unit
) {
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.5f).dp

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("播放列表", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "${playlistItems.size} 首内容",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = maxListHeight),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(playlistItems) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .clickable(onClick = onDismiss)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = rememberBiliImageRequest(item.cover, BiliImageVariant.PlayerCover),
                            contentDescription = null,
                            modifier = Modifier.size(48.dp).clip(MaterialTheme.shapes.small),
                            contentScale = ContentScale.Crop
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = item.title.ifBlank { "视频音频" },
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.author,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        AnimatedLiveBadge(
                            modifier = Modifier.size(20.dp),
                            contentDescription = "正在播放"
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListenSleepTimerSheet(
    state: VideoSleepTimerState,
    onSetSleepTimer: (Int, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        SleepTimerSettings(
            state = state,
            onSetSleepTimer = onSetSleepTimer,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)
        )
    }
}

private data class ListenPlaylistItem(val title: String, val author: String, val cover: String)

@Composable
private fun ListenProgress(
    progressFlow: Flow<PlaybackProgress>,
    fallbackDurationMs: Long,
    initialPositionMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val initialProgress = remember(progressFlow, initialPositionMs) { PlaybackProgress(positionMs = initialPositionMs) }
    val progress by progressFlow.collectAsStateWithLifecycle(initialValue = initialProgress)
    val durationMs = progress.durationMs.takeIf { it > 0L } ?: fallbackDurationMs
    val positionMs = progress.positionMs
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val activeFraction = if (durationMs > 0) {
        dragFraction ?: (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val displayMs = if (dragFraction != null) {
        (dragFraction!! * durationMs).toLong()
    } else {
        positionMs
    }
    // Drag events can change milliseconds much faster than the displayed seconds.
    val positionText = remember(displayMs / 1_000L) { formatTime(displayMs) }
    val durationText = remember(durationMs / 1_000L) { formatTime(durationMs) }

    Column(modifier = modifier.fillMaxWidth()) {
        Slider(
            value = activeFraction,
            onValueChange = { dragFraction = it },
            onValueChangeFinished = {
                dragFraction?.let { onSeek((it * durationMs).toLong()) }
                dragFraction = null
            },
            enabled = durationMs > 0L,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = positionText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = durationText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatTime(durationMs: Long): String {
    if (durationMs <= 0L) return "0:00"
    val totalSeconds = durationMs / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}

@Preview(name = "Phone portrait", widthDp = 360, heightDp = 720, showSystemUi = true)
@Preview(name = "Phone landscape", widthDp = 720, heightDp = 360, showSystemUi = true)
@Preview(name = "Tablet portrait", widthDp = 800, heightDp = 1280, showSystemUi = true)
@Preview(name = "Tablet landscape", widthDp = 1280, heightDp = 800, showSystemUi = true)
@Preview(name = "Split screen, large text", widthDp = 320, heightDp = 480, fontScale = 1.5f, showSystemUi = true)
@Preview(name = "Dark landscape", widthDp = 720, heightDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showSystemUi = true)
@Composable
private fun ListenDetailPagePreview() {
    val progress = remember { flowOf(PlaybackProgress(positionMs = 7_000L, durationMs = 908_000L)) }
    BiliTheme {
        ListenDetailPage(
            title = "古典互联网入口之争 微软大战网景 - 网页浏览器一战始末【商战01】",
            author = "钞能力毛毛",
            cover = "",
            state = ListenDetailUiState(audioUrl = "preview", durationMs = 908_000L, playWhenReady = true),
            sleepTimerState = VideoSleepTimerState(),
            progressFlow = progress,
            onBack = {},
            onSeek = {},
            onTogglePlayPause = {},
            onSetSleepTimer = { _, _ -> }
        )
    }
}
