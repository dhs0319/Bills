package com.dhs0319.bills.feature.comment.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.component.BiliAsyncImage
import com.dhs0319.bills.core.designsystem.component.BiliImageVariant
import com.dhs0319.bills.core.designsystem.component.PreviewImage
import com.dhs0319.bills.core.designsystem.component.PreviewImageDialog

@Composable
internal fun CommentImageGrid(images: List<PreviewImage>, modifier: Modifier = Modifier) {
    if (images.isEmpty()) return
    var previewIndex by remember(images) { mutableIntStateOf(-1) }

    if (images.size == 1) {
        val image = images.single()
        val ratio = commentThumbnailRatio(image)
        // Fit within both bounds while retaining the ratio, without subcomposing each list item.
        CommentImageThumbnail(
            image = image,
            single = true,
            onClick = { previewIndex = 0 },
            modifier = modifier
                .widthIn(max = 280.dp)
                .heightIn(max = 240.dp)
                .aspectRatio(ratio)
        )
    } else {
        val columns = if (images.size == 2 || images.size == 4) 2 else 3
        val widthFraction = if (images.size == 4) 0.6f else 1f
        Column(
            modifier = modifier.fillMaxWidth(widthFraction),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            for (rowStart in images.indices step columns) {
                val rowEnd = minOf(rowStart + columns, images.size)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (index in rowStart until rowEnd) {
                        CommentImageThumbnail(
                            image = images[index],
                            single = false,
                            onClick = { previewIndex = index },
                            modifier = Modifier.weight(1f).aspectRatio(1f)
                        )
                    }
                    repeat(columns - (rowEnd - rowStart)) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    if (previewIndex in images.indices) {
        PreviewImageDialog(
            images = images,
            startIdx = previewIndex,
            onDismiss = { previewIndex = -1 }
        )
    }
}

@Composable
private fun CommentImageThumbnail(
    image: PreviewImage,
    single: Boolean,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val badge = when {
        image.isLongImage -> "长图"
        image.isWideImage -> "宽图"
        else -> null
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(role = Role.Button, onClickLabel = "查看完整${badge ?: "图片"}", onClick = onClick)
    ) {
        BiliAsyncImage(
            url = image.url,
            contentDescription = badge ?: "评论图片",
            modifier = Modifier.fillMaxSize(),
            contentScale = if (single && !image.isLongImage) ContentScale.Fit else ContentScale.Crop,
            alignment = when {
                image.isLongImage -> Alignment.TopCenter
                image.isWideImage -> Alignment.CenterStart
                else -> Alignment.Center
            },
            variant = BiliImageVariant.PreviewThumb
        )
        if (badge != null) {
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(3.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
    }
}

private fun commentThumbnailRatio(image: PreviewImage): Float = when {
    image.isLongImage -> 3f / 4f
    image.isWideImage -> 3f
    else -> image.aspectRatio ?: (4f / 3f)
}
