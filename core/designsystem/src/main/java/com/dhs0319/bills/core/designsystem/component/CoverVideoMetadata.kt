package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Menu_book
import com.composables.icons.materialsymbols.outlined.Play_circle
import com.composables.icons.materialsymbols.outlined.Subtitles
import com.composables.icons.materialsymbols.outlined.Thumb_up
import com.composables.icons.materialsymbols.outlined.Visibility

private val coverMetadataBrush = Brush.verticalGradient(
    0f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.72f)
)

@Composable
fun CoverVideoMetadata(
    viewText: String?,
    danmakuText: String?,
    rightLabel: String?,
    modifier: Modifier = Modifier,
    isVideo: Boolean = true,
    isLive: Boolean = false,
    rightBadge: String? = null,
    compact: Boolean = false
) {
    val views = viewText?.takeIf(String::isNotBlank)
    val danmaku = danmakuText?.takeIf(String::isNotBlank)
    val trailingText = rightLabel?.takeIf(String::isNotBlank)
    val badgeText = rightBadge?.takeIf(String::isNotBlank)
    val hasMetrics = views != null || danmaku != null
    if (!hasMetrics && trailingText == null && badgeText == null && !isLive) return

    val labelStyle = MaterialTheme.typography.labelSmall
    val textStyle = if (compact) {
        labelStyle.copy(fontSize = labelStyle.fontSize * (10f / 11f), letterSpacing = 0.sp)
    } else {
        labelStyle
    }
    CoverMetadataBar(modifier, compact = compact) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            views?.let {
                CoverMetric(
                    icon = if (isVideo) MaterialSymbols.Outlined.Play_circle else MaterialSymbols.Outlined.Visibility,
                    label = if (isVideo) "播放" else "观看",
                    value = it,
                    modifier = Modifier.weight(1.2f, fill = false),
                    textStyle = textStyle,
                    compact = compact
                )
            }
            danmaku?.let {
                CoverMetric(
                    icon = MaterialSymbols.Outlined.Subtitles,
                    label = "弹幕",
                    value = it,
                    modifier = Modifier.weight(1f, fill = false),
                    textStyle = textStyle,
                    compact = compact
                )
            }
        }
        if (trailingText != null || isLive) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isLive) {
                    AnimatedLiveBadge(
                        modifier = Modifier.size(13.dp),
                        tint = Color.White,
                        contentDescription = "直播中".takeIf { trailingText == null }
                    )
                }
                trailingText?.let { label ->
                    Text(
                        text = label,
                        color = Color.White,
                        style = textStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        badgeText?.let { CoverTextBadge(text = it) }
    }
}

@Composable
fun CoverLikeCount(text: String, modifier: Modifier = Modifier) {
    CoverMetadataBar(modifier) {
        CoverMetric(icon = MaterialSymbols.Outlined.Thumb_up, label = "点赞", value = text)
    }
}

@Composable
fun CoverArticleReadCount(text: String, modifier: Modifier = Modifier) {
    CoverMetadataBar(modifier) {
        CoverMetric(
            icon = MaterialSymbols.Outlined.Menu_book,
            label = "阅读量",
            value = text
        )
    }
}

@Composable
private fun CoverMetadataBar(
    modifier: Modifier,
    compact: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (compact) 32.dp else 40.dp)
            .background(coverMetadataBrush)
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = if (compact) 4.dp else 8.dp, vertical = if (compact) 4.dp else 6.dp),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

@Composable
fun CoverTextBadge(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = TextUnit.Unspecified
) {
    Text(
        text = text,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.68f), MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        color = Color.White,
        style = MaterialTheme.typography.labelSmall,
        fontSize = fontSize,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip
    )
}

@Composable
private fun CoverMetric(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.labelSmall,
    compact: Boolean = false
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(if (compact) 11.dp else 14.dp)
        )
        Text(
            text = value,
            color = Color.White,
            style = textStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
