package com.dhs0319.bills.feature.space

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Chevron_right
import com.composables.icons.materialsymbols.outlined.Description
import com.dhs0319.bills.core.common.compactCount
import com.dhs0319.bills.core.designsystem.component.CoverImage
import com.dhs0319.bills.core.designsystem.component.CoverLikeCount
import com.dhs0319.bills.core.designsystem.component.CoverVideoMetadata
import com.dhs0319.bills.core.model.SpaceCategory
import com.dhs0319.bills.core.model.SpaceOpus
import com.dhs0319.bills.core.model.SpaceProfile
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.space.archive.durationText

internal fun LazyStaggeredGridScope.homeSections(
    profile: SpaceProfile,
    videos: List<SpaceVideo>,
    opuses: SpaceFeed<SpaceOpus>?,
    columns: Int,
    onOpenVideo: (VideoTarget) -> Unit,
    onOpenOpus: (String) -> Unit,
    onLoadOpuses: (() -> Unit)?,
    onRetry: () -> Unit,
    onMore: (SpaceCategory) -> Unit
) {
    val posts = opuses?.items.orEmpty()
    val hasVideos = videos.isNotEmpty() || profile.videoCount > 0
    val hasPosts = posts.isNotEmpty() || profile.articleCount > 0
    if (hasVideos) {
        item(key = "home:videos", span = StaggeredGridItemSpan.FullLine) {
            HomeHeading(SpaceCategory.Videos, maxOf(profile.videoCount, videos.size), onMore)
        }
        previewRows("video", videos.size, columns) { index ->
            val video = videos[index]
            HomeCard(video.title, video.cover, 16f / 10f, { onOpenVideo(video.target) }) {
                CoverVideoMetadata(
                    viewText = compactCount(video.viewText),
                    danmakuText = video.danmakuText?.let(::compactCount),
                    rightLabel = durationText(video.durationSec),
                    modifier = Modifier.align(Alignment.BottomCenter),
                    compact = true
                )
            }
        }
    }
    if (hasPosts) {
        item(key = "home:opuses", span = StaggeredGridItemSpan.FullLine) {
            if (opuses == null && onLoadOpuses != null) LaunchedEffect(profile.mid) { onLoadOpuses() }
            HomeHeading(SpaceCategory.Opuses, maxOf(profile.articleCount, posts.size), onMore)
        }
        if (posts.isEmpty()) {
            item(key = "home:opusStatus", span = StaggeredGridItemSpan.FullLine) {
                FeedStatus(opuses ?: SpaceFeed<SpaceOpus>(loading = true), "图文", 0.dp, onRetry)
            }
        } else {
            previewRows("opus", minOf(columns, posts.size), columns) { index ->
                val post = posts[index]
                HomeCard(post.title, post.cover, 16f / 9f, { onOpenOpus(post.id) }) {
                    post.likes?.let { CoverLikeCount(compactCount(it), Modifier.align(Alignment.BottomCenter)) }
                }
            }
        }
    }
    if (!hasVideos && !hasPosts) {
        item(key = "home:empty", span = StaggeredGridItemSpan.FullLine) {
            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                Text("这个空间还没有投稿", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun LazyStaggeredGridScope.previewRows(
    key: String,
    count: Int,
    columns: Int,
    card: @Composable (Int) -> Unit
) {
    for (start in 0 until count step columns) {
        item(key = "home:$key:$start", span = StaggeredGridItemSpan.FullLine) {
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(columns) { column ->
                    Box(Modifier.weight(1f)) {
                        if (start + column < count) card(start + column)
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeading(category: SpaceCategory, count: Int, onMore: (SpaceCategory) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(category.label, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
        Text(count.toString(), modifier = Modifier.weight(1f).padding(start = 8.dp),
            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        TextButton(
            onClick = { onMore(category) },
            modifier = Modifier.semantics { contentDescription = "更多${category.label}" }
        ) {
            Text("更多", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Icon(MaterialSymbols.Outlined.Chevron_right, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun HomeCard(
    title: String,
    cover: String?,
    ratio: Float,
    onClick: () -> Unit,
    metadata: @Composable BoxScope.() -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        CoverImage(
            url = cover,
            shape = null,
            modifier = Modifier.fillMaxWidth().aspectRatio(ratio),
            fallbackContent = {
                Icon(MaterialSymbols.Outlined.Description, null, Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            content = metadata
        )
        Text(
            title, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
            minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
    }
}
