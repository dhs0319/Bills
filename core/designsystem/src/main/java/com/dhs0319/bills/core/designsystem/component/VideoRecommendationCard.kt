package com.dhs0319.bills.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Play_circle
import com.composables.icons.materialsymbols.outlined.Subtitles
import com.dhs0319.bills.core.common.compactCount

@Composable
fun VideoRecommendationCard(
    title: AnnotatedString,
    coverUrl: String?,
    durationText: String?,
    author: String?,
    reason: String?,
    viewText: String?,
    danmakuText: String?,
    onClick: () -> Unit,
    onAddToWatchLater: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp? = null,
    publishTimeText: String? = null,
    showStatisticsOnCover: Boolean = false
) {
    val configuration = LocalConfiguration.current
    val isTablet = configuration.smallestScreenWidthDp >= 600
    val compact = !isTablet && configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val authorText = author?.takeIf(String::isNotBlank)
    val reasonText = reason?.takeIf(String::isNotBlank)
    val views = viewText?.takeIf(String::isNotBlank)?.let(::compactCount)
    val danmaku = danmakuText?.takeIf(String::isNotBlank)?.let(::compactCount)
    HorizontalVideoCard(
        title = title,
        coverUrl = coverUrl,
        durationText = durationText.takeUnless { showStatisticsOnCover },
        onClick = onClick,
        modifier = modifier,
        cardWidth = cardWidth,
        compact = compact,
        alignCoverToContent = showStatisticsOnCover,
        isTablet = isTablet,
        coverBottomContent = if (showStatisticsOnCover) {
            {
                CoverVideoMetadata(
                    viewText = views,
                    danmakuText = danmaku,
                    rightLabel = durationText,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    compact = compact
                )
            }
        } else {
            null
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            when {
                reasonText != null && authorText != null -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        RecommendationReasonBadge(reasonText, Modifier.layout { measurable, constraints ->
                            val badgeConstraints = if (constraints.hasBoundedWidth) {
                                val maxBadgeWidth = (constraints.maxWidth * 0.4f).toInt()
                                constraints.copy(maxWidth = maxBadgeWidth.coerceAtLeast(constraints.minWidth))
                            } else {
                                constraints
                            }
                            val badge = measurable.measure(badgeConstraints)
                            layout(badge.width, badge.height) { badge.placeRelative(0, 0) }
                        })
                        RecommendationAuthor(authorText, showBadge = false, modifier = Modifier.weight(1f))
                    }
                }
                reasonText != null -> RecommendationReasonBadge(reasonText)
                authorText != null -> RecommendationAuthor(authorText, showBadge = true, modifier = Modifier.fillMaxWidth())
            }
            VideoCardStatistics(
                viewText = views.takeUnless { showStatisticsOnCover },
                danmakuText = danmaku.takeUnless { showStatisticsOnCover },
                onAddToWatchLater = onAddToWatchLater,
                publishTimeText = publishTimeText
            )
        }
    }
}

@Composable
private fun RecommendationReasonBadge(reason: String, modifier: Modifier = Modifier) {
    Text(
        text = reason,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier
            .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun RecommendationAuthor(author: String, showBadge: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (showBadge) UploaderBadge()
        Text(
            text = author,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun VideoCardStatistics(
    viewText: String?,
    danmakuText: String?,
    onAddToWatchLater: (() -> Unit)?,
    publishTimeText: String? = null
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            if (viewText != null) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Play_circle,
                    contentDescription = "播放量",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = viewText,
                    modifier = Modifier.padding(start = 3.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (danmakuText != null) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Subtitles,
                    contentDescription = "弹幕数",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(15.dp)
                )
                Text(
                    text = danmakuText,
                    modifier = Modifier.padding(start = 3.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!publishTimeText.isNullOrBlank()) {
                Text(
                    text = publishTimeText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onAddToWatchLater != null) {
            WatchLaterMoreMenu(onAddToWatchLater)
        }
    }
}
