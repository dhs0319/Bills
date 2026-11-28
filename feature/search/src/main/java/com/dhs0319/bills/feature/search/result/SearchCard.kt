package com.dhs0319.bills.feature.search.result

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Play_circle
import com.dhs0319.bills.core.common.compactCount
import com.dhs0319.bills.core.designsystem.component.BiliAsyncImage
import com.dhs0319.bills.core.designsystem.component.BiliImageVariant
import com.dhs0319.bills.core.designsystem.component.CoverArticleReadCount
import com.dhs0319.bills.core.designsystem.component.CoverImage
import com.dhs0319.bills.core.designsystem.component.CoverVideoMetadata
import com.dhs0319.bills.core.designsystem.component.HorizontalVideoCard
import com.dhs0319.bills.core.designsystem.component.SkeletonBlock
import com.dhs0319.bills.core.designsystem.component.UploaderBadge
import com.dhs0319.bills.core.designsystem.component.VideoRecommendationCard
import com.dhs0319.bills.core.designsystem.component.rememberHighlightedTitle
import com.dhs0319.bills.core.model.LiveStatus
import com.dhs0319.bills.core.model.SearchArticle
import com.dhs0319.bills.core.model.SearchAuthor
import com.dhs0319.bills.core.model.SearchLive
import com.dhs0319.bills.core.model.SearchVideo
import com.dhs0319.bills.core.model.VideoTarget

private val SearchAuthorRowVerticalPadding = 8.dp

@Composable
internal fun SearchAuthorCard(
    author: SearchAuthor,
    showPreviews: Boolean,
    onClick: () -> Unit,
    onOpenVideo: (VideoTarget) -> Unit
) {
    val hasPreviews = showPreviews && author.videos.isNotEmpty()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (showPreviews) 6.dp else 0.dp)
            .clip(MaterialTheme.shapes.large)
            .then(
                if (hasPreviews) Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow) else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(
                    horizontal = 12.dp,
                    vertical = if (showPreviews) 12.dp else SearchAuthorRowVerticalPadding
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BiliAsyncImage(
                url = author.avatar,
                contentDescription = null,
                modifier = Modifier.size(54.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                variant = BiliImageVariant.Avatar
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = author.name,
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (author.level > 0) SearchTag("Lv${author.level}")
                }
                SearchMetadata("${author.fansText}粉丝 · ${author.archivesText}个视频")
                SearchMetadata(author.verification)
            }
        }
        if (hasPreviews) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp)
            ) {
                items(author.videos, key = { "${it.target.aid}_${it.target.cid}" }) { video ->
                    Column(
                        modifier = Modifier
                            .width(152.dp)
                            .clickable { onOpenVideo(video.target) },
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        CoverImage(video.cover, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                            SearchCoverCaption(video.viewText, video.duration)
                        }
                        SearchTitle(video.title, modifier = Modifier.heightIn(min = 38.dp))
                        SearchMetadata(video.publishTimeText)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SearchAuthorCardSkeleton() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = SearchAuthorRowVerticalPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SkeletonBlock(modifier = Modifier.size(54.dp), shape = CircleShape)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val textShape = MaterialTheme.shapes.extraSmall
            SkeletonBlock(Modifier.fillMaxWidth(0.42f).height(16.dp), shape = textShape)
            SkeletonBlock(Modifier.fillMaxWidth(0.78f).height(12.dp), shape = textShape)
            SkeletonBlock(Modifier.fillMaxWidth(0.6f).height(12.dp), shape = textShape)
        }
    }
}

@Composable
internal fun SearchVideoRow(
    video: SearchVideo,
    cardWidth: Dp,
    onClick: () -> Unit,
    onAddToWatchLater: () -> Unit
) {
    VideoRecommendationCard(
        title = rememberHighlightedTitle(video.title, MaterialTheme.colorScheme.primary),
        coverUrl = video.cover,
        durationText = video.duration,
        author = video.author,
        reason = video.reason,
        viewText = video.viewText,
        danmakuText = video.danmakuText,
        onClick = onClick,
        onAddToWatchLater = onAddToWatchLater,
        cardWidth = cardWidth,
        publishTimeText = video.publishTimeText,
        showStatisticsOnCover = true
    )
}

@Composable
internal fun SearchLiveRow(live: SearchLive, cardWidth: Dp, alignWithVideo: Boolean, onClick: () -> Unit) {
    val route = live.route
    val configuration = LocalConfiguration.current
    val isTablet = configuration.smallestScreenWidthDp >= 600
    val compact = !isTablet && configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    HorizontalVideoCard(
        title = rememberHighlightedTitle(route.title.orEmpty(), MaterialTheme.colorScheme.primary),
        coverUrl = route.cover,
        durationText = null,
        onClick = onClick,
        cardWidth = cardWidth,
        isTablet = isTablet,
        compact = compact,
        alignCoverToContent = alignWithVideo,
        coverBottomContent = {
            CoverVideoMetadata(
                viewText = route.onlineText,
                danmakuText = null,
                rightLabel = null,
                modifier = Modifier.align(Alignment.BottomCenter),
                isVideo = false,
                isLive = live.status == LiveStatus.Living,
                rightBadge = "未开播".takeIf { live.status == LiveStatus.Offline },
                compact = compact && alignWithVideo
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            route.ownerName?.takeIf(String::isNotBlank)?.let { ownerName ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UploaderBadge()
                    SearchMetadata(ownerName)
                }
            }
            SearchMetadata(live.area)
        }
    }
}

@Composable
internal fun SearchArticleRow(article: SearchArticle, cardWidth: Dp, alignWithVideo: Boolean, onClick: () -> Unit) {
    val configuration = LocalConfiguration.current
    val isTablet = configuration.smallestScreenWidthDp >= 600
    HorizontalVideoCard(
        title = rememberHighlightedTitle(article.title, MaterialTheme.colorScheme.primary),
        coverUrl = article.cover,
        durationText = null,
        onClick = onClick,
        cardWidth = cardWidth,
        isTablet = isTablet,
        compact = !isTablet && configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
        alignCoverToContent = alignWithVideo,
        coverBottomContent = {
            CoverArticleReadCount(
                text = compactCount(article.viewCount.toLong()),
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (article.author.isNotBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UploaderBadge()
                    SearchMetadata(article.author)
                }
            }
            SearchMetadata(article.publishTimeText)
        }
    }
}

@Composable
private fun SearchTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        text = rememberHighlightedTitle(title, MaterialTheme.colorScheme.primary),
        modifier = modifier,
        style = MaterialTheme.typography.titleSmall,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun SearchMetadata(text: String?) {
    if (text.isNullOrBlank()) return
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun SearchTag(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun BoxScope.SearchCoverCaption(viewText: String, duration: String) {
    if (viewText.isBlank() && duration.isBlank()) return
    val labelStyle = MaterialTheme.typography.labelSmall
    Row(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.76f))))
            .padding(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (viewText.isNotBlank()) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Play_circle,
                    contentDescription = "播放",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = viewText,
                    color = Color.White,
                    style = labelStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (duration.isNotBlank()) Text(duration, color = Color.White, style = labelStyle)
    }
}
