package com.dhs0319.bills.feature.video.player

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Chevron_right
import com.dhs0319.bills.core.designsystem.component.DanmakuSettingsSection
import com.dhs0319.bills.core.designsystem.component.PlaybackSettingsPanel
import com.dhs0319.bills.core.designsystem.component.PlayerSettingGroup
import com.dhs0319.bills.core.designsystem.component.PlayerSettingHeader
import com.dhs0319.bills.core.designsystem.component.PlayerSettingOptions
import com.dhs0319.bills.core.designsystem.component.PlayerSettingSlider
import com.dhs0319.bills.core.designsystem.component.SlidingTabLayout
import com.dhs0319.bills.core.designsystem.component.SlidingTabRow
import com.dhs0319.bills.core.model.PlaybackError
import com.dhs0319.bills.core.model.PlayerBufferProfile
import com.dhs0319.bills.core.model.PlayerSettingsState
import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.model.playbackSpeedOptions
import com.dhs0319.bills.feature.video.VideoViewModel
import com.dhs0319.bills.feature.video.detail.DetailSelectionPanel
import com.dhs0319.bills.feature.video.formatDuration
import com.dhs0319.bills.feature.video.formatSpeed
import com.dhs0319.bills.feature.video.getAudioName
import com.dhs0319.bills.feature.video.getCodecName
import com.dhs0319.bills.feature.video.getQualityName
import kotlin.math.roundToInt

private enum class PlaybackSheetSection(
    val title: String
) {
    Info("信息"),
    Playback("播放"),
    Danmaku("弹幕")
}

private val playbackSheetTitles = PlaybackSheetSection.entries.map { it.title }
private val bufferProfileOptions = PlayerBufferProfile.entries.map(::bufferProfileText)
private val playbackSpeedLabels = playbackSpeedOptions.map(::formatSpeed)

@Composable
internal fun VideoPlaybackSidebar(
    state: VideoPlaybackState,
    settingsState: PlayerSettingsState,
    viewModel: VideoViewModel,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    embedded: Boolean = false
) {
    var section by rememberSaveable { mutableStateOf(PlaybackSheetSection.Playback) }
    var showCdnDialog by rememberSaveable { mutableStateOf(false) }

    val panelContent: @Composable () -> Unit = {
        VideoPlaybackPanelContent(
            state = state,
            ids = state.ids,
            settingsState = settingsState,
            viewModel = viewModel,
            section = section,
            onSectionChange = { section = it },
            onCdnDialogRequest = { showCdnDialog = true },
            modifier = Modifier.fillMaxWidth()
        )
        if (showCdnDialog) {
            VideoCdnModeDialog(
                currentMode = settingsState.playback.videoCdnMode,
                onDismiss = { showCdnDialog = false },
                onSelect = {
                    showCdnDialog = false
                    viewModel.updateVideoCdnMode(it)
                }
            )
        }
    }
    if (embedded) {
        PlaybackSettingsPanel(
            title = "更多设置",
            onDismiss = onDismiss,
            modifier = modifier,
            embedded = true,
            compactHeader = true,
            adaptiveLayout = true
        ) {
            panelContent()
        }
    } else {
        DetailSelectionPanel(
            title = "更多设置",
            onDismiss = onDismiss,
            modifier = modifier,
            showTitle = true
        ) {
            Box(
                Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 12.dp)
            ) {
                panelContent()
            }
        }
    }
}

@Composable
private fun VideoPlaybackPanelContent(
    state: VideoPlaybackState,
    ids: ResolvedVideoIds,
    settingsState: PlayerSettingsState,
    viewModel: VideoViewModel,
    section: PlaybackSheetSection,
    onSectionChange: (PlaybackSheetSection) -> Unit,
    onCdnDialogRequest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollbarTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    val scrollbarThumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
    Column(modifier) {
        SlidingTabRow(
            tabs = playbackSheetTitles,
            selectedIndex = section.ordinal,
            onSelect = { onSectionChange(PlaybackSheetSection.entries[it]) },
            tabTextStyle = MaterialTheme.typography.titleSmall,
            layout = SlidingTabLayout.Content
        )
        key(section) {
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .playbackSettingsScrollbar(scrollState, scrollbarTrackColor, scrollbarThumbColor)
                    .padding(end = 8.dp)
                    .verticalScroll(scrollState)
                    .padding(top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (section) {
                    PlaybackSheetSection.Info -> PlayerInfoSection(state, ids)
                    PlaybackSheetSection.Playback -> PlaybackSettingsSection(
                        settingsState = settingsState,
                        viewModel = viewModel,
                        onCdnDialogRequest = onCdnDialogRequest
                    )

                    PlaybackSheetSection.Danmaku -> DanmakuSettingsSection(
                        config = settingsState.danmaku,
                        onConfigChange = viewModel::updateDanmaku,
                        showTitle = false
                    )
                }
            }
        }
    }
}

/** Read scroll position during drawing so the indicator does not recompose the panel. */
private fun Modifier.playbackSettingsScrollbar(
    state: ScrollState,
    trackColor: Color,
    thumbColor: Color
): Modifier = drawWithContent {
    drawContent()
    val maxScroll = state.maxValue
    if (maxScroll <= 0 || maxScroll == Int.MAX_VALUE || size.height <= 0f || size.width <= 0f) {
        return@drawWithContent
    }

    val inset = 4.dp.toPx().coerceAtMost(size.height / 2f)
    val trackHeight = size.height - inset * 2f
    if (trackHeight <= 0f) return@drawWithContent

    val thumbHeight = (trackHeight * size.height / (size.height + maxScroll.toFloat()))
        .coerceIn(32.dp.toPx().coerceAtMost(trackHeight), trackHeight)
    val progress = (state.value.toFloat() / maxScroll).coerceIn(0f, 1f)
    val width = 3.dp.toPx().coerceAtMost(size.width)
    // Use part of the panel's outer padding so the content keeps its current width.
    val x = size.width - width + 4.dp.toPx()
    val cornerRadius = CornerRadius(width / 2f)
    drawRoundRect(trackColor, Offset(x, inset), Size(width, trackHeight), cornerRadius)
    drawRoundRect(
        thumbColor,
        Offset(x, inset + (trackHeight - thumbHeight) * progress),
        Size(width, thumbHeight),
        cornerRadius
    )
}

@Composable
private fun PlaybackSettingsSection(
    settingsState: PlayerSettingsState,
    viewModel: VideoViewModel,
    onCdnDialogRequest: () -> Unit
) {
    PlayerSettingGroup(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClickLabel = "切换 CDN", onClick = onCdnDialogRequest)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerSettingHeader(
                title = "CDN 偏好",
                description = "播放卡顿时可切换线路",
                modifier = Modifier.weight(1f)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = settingsState.playback.videoCdnMode.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = MaterialSymbols.Outlined.Chevron_right,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    VideoSleepTimerCard(viewModel = viewModel)

    PlayerSettingGroup {
        PlayerSettingHeader(
            title = "缓冲策略",
            description = when (settingsState.buffer.profile) {
                PlayerBufferProfile.FastStart -> "减少等待，适合网络稳定时使用"
                PlayerBufferProfile.Balanced -> "兼顾起播速度与播放稳定性"
                PlayerBufferProfile.Stable -> "预留更多缓冲，适合弱网或倍速播放"
            }
        )
        PlayerSettingOptions(
            options = bufferProfileOptions,
            selectedIndex = settingsState.buffer.profile.ordinal,
            onSelect = { viewModel.updateBufferProfile(PlayerBufferProfile.entries[it]) }
        )
    }

    GestureSpeedSetting(
        currentValue = settingsState.playback.gestureSpeed,
        onSelect = viewModel::updateGestureSpeed
    )
}

@Composable
private fun PlayerInfoSection(
    state: VideoPlaybackState,
    ids: ResolvedVideoIds
) {
    state.error?.let { err ->
        SheetInfoGroup(
            title = "请求错误",
            rows = listOf("错误" to playbackErrorText(err))
        )
    }

    state.playerError?.let { msg ->
        SheetInfoGroup(
            title = "播放器错误",
            rows = listOf("错误" to msg)
        )
    }

    val src = state.playbackSource
    if (src == null) {
        PlayerSettingGroup {
            Text(
                text = if (state.isPreparing) "正在加载播放信息" else "暂无播放信息",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val stream = state.currentStream
    val audio = state.currentAudio
    SheetInfoGroup(
        title = "视频",
        rows = buildList {
            ids.aid.takeIf { it > 0L }?.let { add("AV号" to "av$it") }
            ids.cid.takeIf { it > 0L }?.let { add("CID" to it.toString()) }
            ids.epId.takeIf { it > 0L }?.let { add("EPID" to it.toString()) }
            ids.seasonId.takeIf { it > 0L }?.let { add("SSID" to it.toString()) }
            ids.bvid?.takeIf(String::isNotBlank)?.let { add("BVID" to it) }
            add("时长" to formatDuration(src.durationMs))
            stream?.let {
                add(
                    "分辨率" to listOfNotNull(it.width, it.height)
                        .joinToString("x")
                        .ifBlank { "未知" }
                )
                add("画质" to getQualityName(src, it))
                if (it is com.dhs0319.bills.core.model.PlaybackStream.Dash) {
                    add("帧率" to (it.frameRate ?: "未知"))
                    add("编码" to getCodecName(it.codecId))
                    add("带宽" to "${it.bandwidth / 1000} kbps")
                }
            }
        }
    )

    audio?.let {
        SheetInfoGroup(
            title = "音频",
            rows = listOf(
                "音频ID" to it.id.toString(),
                "音频名称" to getAudioName(it.id),
                "音频带宽" to "${it.bandwidth / 1000} kbps"
            )
        )
    }

    SheetInfoGroup(
        title = "解码器",
        rows = listOf(
            "视频解码器" to (state.videoDecoderName ?: "未知"),
            "音频解码器" to (state.audioDecoderName ?: "未知")
        )
    )
}

@Composable
private fun GestureSpeedSetting(
    currentValue: Float,
    onSelect: (Float) -> Unit
) {
    val options = playbackSpeedOptions
    val idx = options.indexOfFirst { it == currentValue }.coerceAtLeast(0)
    var dragIdx by remember(currentValue) { mutableStateOf<Int?>(null) }
    val displayIdx = dragIdx ?: idx
    PlayerSettingGroup(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        PlayerSettingHeader(
            title = "长按倍速",
            description = "长按临时加速，松手恢复",
            value = playbackSpeedLabels[displayIdx]
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = playbackSpeedLabels.first(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PlayerSettingSlider(
                value = displayIdx.toFloat(),
                onValueChange = { raw ->
                    dragIdx = raw.roundToInt().coerceIn(0, options.lastIndex)
                },
                onValueChangeFinished = {
                    dragIdx?.let { onSelect(options[it]) }
                    dragIdx = null
                },
                valueRange = 0f..options.lastIndex.toFloat(),
                steps = (options.size - 2).coerceAtLeast(0),
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = "长按倍速"
                        stateDescription = playbackSpeedLabels[displayIdx]
                    }
            )
            Text(
                text = playbackSpeedLabels.last(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SheetInfoGroup(
    title: String,
    rows: List<Pair<String, String>>
) {
    PlayerSettingGroup {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
        rows.forEach { (label, value) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(0.3f)
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(0.7f)
                )
            }
        }
    }
}

private fun bufferProfileText(value: PlayerBufferProfile): String {
    return when (value) {
        PlayerBufferProfile.FastStart -> "快速起播"
        PlayerBufferProfile.Balanced -> "均衡模式"
        PlayerBufferProfile.Stable -> "稳定优先"
    }
}

internal fun videoResizeModeText(value: PlayerVideoResizeMode): String {
    return when (value) {
        PlayerVideoResizeMode.Fit -> "适应"
        PlayerVideoResizeMode.Zoom -> "裁剪铺满"
        PlayerVideoResizeMode.Fill -> "拉伸铺满"
    }
}

private fun playbackErrorText(err: PlaybackError): String {
    return when (err) {
        is PlaybackError.NoPlayableStream -> err.message
        is PlaybackError.RequestFailed -> err.message
    }
}

