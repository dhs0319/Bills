package com.dhs0319.bills.feature.dynamic.card

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.R as DesignSystemR
import com.dhs0319.bills.core.designsystem.component.BiliAsyncImage
import com.dhs0319.bills.core.designsystem.component.BiliImageVariant
import com.dhs0319.bills.core.designsystem.component.PreviewImage
import com.dhs0319.bills.core.designsystem.component.PreviewImageGrid
import com.dhs0319.bills.core.model.DynamicBody
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.SpaceRoute

private val coverPlaySize = 48.dp
private val coverGradient = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f)))

@Composable
internal fun PostMedia(item: DynamicItem, open: () -> Unit, onOpenSpace: (SpaceRoute) -> Unit) {
    when (val body = item.body) {
        is DynamicBody.Draw -> {
            val images = remember(body.images, item.cover) {
                body.images.map { PreviewImage(it.url, it.width.toFloat(), it.height.toFloat()) }
                    .ifEmpty { listOfNotNull(item.cover?.let { PreviewImage(it) }) }
            }
            PostImages(images)
        }
        is DynamicBody.Archive -> {
            MediaPreview(body.title, body.cover ?: item.cover, body.badge, body.coverTexts, video = true)
        }
        is DynamicBody.Article -> {
            MediaPreview(body.title, body.cover ?: item.cover, item.badge)
            body.subTitle?.takeIf { it != body.title }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        is DynamicBody.Live -> MediaPreview(
            body.title, body.cover ?: item.cover, body.badge ?: "直播", listOfNotNull(body.subTitle)
        )
        is DynamicBody.Forward -> body.origin?.let { origin ->
            Column(
                modifier = Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                origin.authorName?.trim()?.trimStart('@', '＠')?.trimStart()?.takeIf { it.isNotEmpty() }?.let { name ->
                    Text(
                        "@$name", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(onClickLabel = "打开作者空间") {
                            onOpenSpace(SpaceRoute(mid = origin.authorMid, name = name))
                        }
                    )
                }
                origin.bodyText?.takeIf { it != origin.title }?.let {
                    PostText(it, origin.emotes, origin.mentions, open, onOpenSpace)
                }
                MediaPreview(origin.title, origin.cover, origin.badge, origin.coverTexts, video = item.videoTarget != null)
            }
        }
        is DynamicBody.Text, is DynamicBody.Unknown -> {
            item.cover?.let { PostImages(listOf(PreviewImage(it))) }
        }
    }
}

@Composable
private fun PostImages(images: List<PreviewImage>) {
    val single = images.singleOrNull()
    PreviewImageGrid(
        images,
        modifier = if (single != null) Modifier.widthIn(max = 320.dp) else Modifier,
        singleImageWidthFraction = if ((single?.aspectRatio ?: 1f) <= 1f) 0.7f else 1f,
        imageShape = MaterialTheme.shapes.small,
        singleImageVariant = BiliImageVariant.PostThumb
    )
}

@Composable
private fun MediaPreview(
    title: String?,
    cover: String?,
    badge: String?,
    labels: List<String> = emptyList(),
    video: Boolean = false
) {
    if (!cover.isNullOrBlank()) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            BiliAsyncImage(cover, contentDescription = null, modifier = Modifier.fillMaxSize(),
                variant = BiliImageVariant.PlayerCover)
            if (video || labels.isNotEmpty()) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(64.dp)
                        .background(coverGradient)
                )
                if (video) {
                    Image(
                        painter = painterResource(DesignSystemR.drawable.ic_play_video),
                        contentDescription = "播放视频",
                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 8.dp)
                            .size(coverPlaySize)
                    )
                }
                if (labels.isNotEmpty()) Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .padding(start = 10.dp, end = if (video) coverPlaySize + 12.dp else 10.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    val duration = if (video) labels.firstOrNull { ':' in it } else null
                    if (duration != null) {
                        Text(duration, color = Color.White, style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.background(Color.Black.copy(alpha = 0.52f), MaterialTheme.shapes.extraSmall)
                                .padding(horizontal = 5.dp, vertical = 2.dp))
                    }
                    if (duration == null || labels.size > 1) {
                        val meta = remember(labels, duration) {
                            if (labels.size == 1) labels.first()
                            else labels.filterNot { it == duration }.joinToString("   ")
                        }
                        Text(meta, color = Color.White, style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    if (!title.isNullOrBlank()) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    if (!badge.isNullOrBlank()) {
        Text(badge, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.large)
                .padding(horizontal = 10.dp, vertical = 4.dp))
    }
}
