package com.dhs0319.bills.feature.space.archive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Play_circle
import com.composables.icons.materialsymbols.outlined.Subtitles
import com.composables.icons.materialsymbols.outlined.Thumb_up
import com.dhs0319.bills.core.common.compactCount
import com.dhs0319.bills.core.designsystem.component.HorizontalVideoCard
import com.dhs0319.bills.core.model.SpaceOpus
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoTarget

@Composable
internal fun SpaceVideoCard(
    video: SpaceVideo,
    cardWidth: Dp,
    isTablet: Boolean,
    onOpenVideo: (VideoTarget) -> Unit
) {
    val duration = remember(video.durationSec) { durationText(video.durationSec) }
    val info = remember(video) { listOfNotNull(video.categoryName, video.publishTimeText).joinToString(" · ") }
    HorizontalVideoCard(
        title = video.title,
        coverUrl = video.cover,
        durationText = duration,
        cardWidth = cardWidth,
        isTablet = isTablet,
        onClick = { onOpenVideo(video.target) }
    ) {
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        val style = MaterialTheme.typography.bodySmall
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(info.ifBlank { video.author.orEmpty() }, color = color, style = style,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(MaterialSymbols.Outlined.Play_circle, "播放量", Modifier.size(15.dp), tint = color)
                Text(compactCount(video.viewText), color = color, style = style, maxLines = 1)
                video.danmakuText?.let {
                    Icon(MaterialSymbols.Outlined.Subtitles, "弹幕", Modifier.size(15.dp), tint = color)
                    Text(compactCount(it), color = color, style = style, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun SpaceOpusCard(
    opus: SpaceOpus,
    cardWidth: Dp,
    isTablet: Boolean,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val open = { onOpen(opus.id) }
    if (opus.cover != null) {
        HorizontalVideoCard(
            title = opus.title, coverUrl = opus.cover, durationText = null,
            cardWidth = cardWidth, isTablet = isTablet, onClick = open, modifier = modifier
        ) { OpusMetadata(opus) }
    } else {
        Card(
            onClick = open, modifier = modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(opus.title, style = MaterialTheme.typography.bodyLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
                OpusMetadata(opus)
            }
        }
    }
}

@Composable
private fun OpusMetadata(opus: SpaceOpus) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodySmall
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        opus.published?.let { Text(it, color = color, style = style, maxLines = 1) }
        opus.likes?.let {
            Icon(MaterialSymbols.Outlined.Thumb_up, "点赞", Modifier.size(15.dp), tint = color)
            Text(compactCount(it), color = color, style = style, maxLines = 1)
        }
    }
}

internal fun durationText(seconds: Long): String? {
    if (seconds <= 0) return null
    val hours = seconds / 3600
    val minutes = (seconds / 60 % 60).toString()
    val prefix = if (hours > 0) "$hours:${minutes.padStart(2, '0')}" else minutes
    return "$prefix:${(seconds % 60).toString().padStart(2, '0')}"
}
