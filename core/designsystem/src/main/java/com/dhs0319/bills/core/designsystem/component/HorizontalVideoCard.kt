package com.dhs0319.bills.core.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset

private val HorizontalVideoCardPadding = 8.dp

@Composable
fun rememberHorizontalVideoCardColumnCount(): Int {
    val configuration = LocalConfiguration.current
    val isTablet = configuration.smallestScreenWidthDp >= 600
    return if (isTablet || configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 2 else 1
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HorizontalVideoCard(
    title: String,
    coverUrl: String?,
    durationText: String?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isTablet: Boolean = false,
    cardWidth: Dp? = null,
    coverSize: DpSize? = null,
    coverPlaceholder: (@Composable BoxScope.() -> Unit)? = null,
    coverOverlay: (@Composable BoxScope.(coverWidth: Dp) -> Unit)? = null,
    coverBottomContent: (@Composable BoxScope.() -> Unit)? = null,
    titleInlineContent: Map<String, InlineTextContent> = emptyMap(),
    compact: Boolean = false,
    coverCrossfade: Boolean? = null,
    metadata: @Composable (cardWidth: Dp) -> Unit
) {
    val annotatedTitle = remember(title) { AnnotatedString(title) }
    HorizontalVideoCard(
        title = annotatedTitle,
        coverUrl = coverUrl,
        durationText = durationText,
        onClick = onClick,
        modifier = modifier,
        isTablet = isTablet,
        cardWidth = cardWidth,
        coverSize = coverSize,
        coverPlaceholder = coverPlaceholder,
        coverOverlay = coverOverlay,
        coverBottomContent = coverBottomContent,
        titleInlineContent = titleInlineContent,
        compact = compact,
        coverCrossfade = coverCrossfade,
        metadata = metadata
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HorizontalVideoCard(
    title: AnnotatedString,
    coverUrl: String?,
    durationText: String?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isTablet: Boolean = false,
    cardWidth: Dp? = null,
    coverSize: DpSize? = null,
    coverPlaceholder: (@Composable BoxScope.() -> Unit)? = null,
    coverOverlay: (@Composable BoxScope.(coverWidth: Dp) -> Unit)? = null,
    coverBottomContent: (@Composable BoxScope.() -> Unit)? = null,
    titleInlineContent: Map<String, InlineTextContent> = emptyMap(),
    compact: Boolean = false,
    alignCoverToContent: Boolean = false,
    coverCrossfade: Boolean? = null,
    metadata: @Composable (cardWidth: Dp) -> Unit
) {
    val cardContent: @Composable () -> Unit = {
        if (cardWidth != null) {
            HorizontalVideoCardContent(
                title = title,
                coverUrl = coverUrl,
                durationText = durationText,
                cardWidth = cardWidth,
                isTablet = isTablet,
                coverSize = coverSize,
                coverPlaceholder = coverPlaceholder,
                coverOverlay = coverOverlay,
                coverBottomContent = coverBottomContent,
                titleInlineContent = titleInlineContent,
                compact = compact,
                alignCoverToContent = alignCoverToContent,
                coverCrossfade = coverCrossfade,
                metadata = metadata
            )
        } else {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                HorizontalVideoCardContent(
                    title = title,
                    coverUrl = coverUrl,
                    durationText = durationText,
                    cardWidth = maxWidth,
                    isTablet = isTablet,
                    coverSize = coverSize,
                    coverPlaceholder = coverPlaceholder,
                    coverOverlay = coverOverlay,
                    coverBottomContent = coverBottomContent,
                    titleInlineContent = titleInlineContent,
                    compact = compact,
                    alignCoverToContent = alignCoverToContent,
                    coverCrossfade = coverCrossfade,
                    metadata = metadata
                )
            }
        }
    }

    val cardModifier = modifier.fillMaxWidth()
    val cardShape = MaterialTheme.shapes.medium
    val cardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    )
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = cardModifier,
            shape = cardShape,
            colors = cardColors,
            content = { cardContent() }
        )
    } else {
        Card(
            modifier = cardModifier,
            shape = cardShape,
            colors = cardColors,
            content = { cardContent() }
        )
    }
}

@Composable
private fun HorizontalVideoCardContent(
    title: AnnotatedString,
    coverUrl: String?,
    durationText: String?,
    cardWidth: Dp,
    isTablet: Boolean,
    coverSize: DpSize?,
    coverPlaceholder: (@Composable BoxScope.() -> Unit)?,
    coverOverlay: (@Composable BoxScope.(coverWidth: Dp) -> Unit)?,
    coverBottomContent: (@Composable BoxScope.() -> Unit)?,
    titleInlineContent: Map<String, InlineTextContent>,
    compact: Boolean,
    alignCoverToContent: Boolean,
    coverCrossfade: Boolean?,
    metadata: @Composable (cardWidth: Dp) -> Unit
) {
    val alignCover = compact && alignCoverToContent && coverSize == null
    val smallTitle = MaterialTheme.typography.titleSmall
    val titleStyle = when {
        alignCover -> smallTitle.copy(
            fontSize = smallTitle.fontSize * (13f / 14f),
            lineHeight = smallTitle.lineHeight * 0.9f
        )
        isTablet || compact -> smallTitle
        else -> MaterialTheme.typography.titleMedium
    }
    val coverWidth = coverSize?.width ?: horizontalVideoCoverWidth(cardWidth, isTablet, compact, alignCover)
    val coverHeight = coverSize?.height ?: coverWidth / horizontalVideoCoverAspectRatio(isTablet, compact, alignCover)
    val rowModifier = Modifier.fillMaxWidth().padding(HorizontalVideoCardPadding)
    val cover: @Composable (Modifier) -> Unit = { modifier ->
        CoverImage(
            url = coverUrl,
            contentDescription = title.text,
            modifier = modifier,
            shape = MaterialTheme.shapes.small,
            placeholderContent = coverPlaceholder,
            crossfade = coverCrossfade
        ) {
            durationText?.takeIf(String::isNotBlank)?.let { duration ->
                Text(
                    text = duration,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall
                )
            }
            coverOverlay?.invoke(this, coverWidth)
            coverBottomContent?.invoke(this)
        }
    }
    val details: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier = modifier, verticalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = title,
                inlineContent = titleInlineContent,
                style = titleStyle,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            metadata(cardWidth)
        }
    }
    if (alignCover) {
        Layout(
            modifier = rowModifier,
            content = {
                cover(Modifier)
                details(Modifier)
            }
        ) { measurables, constraints ->
            val coverWidthPx = coverWidth.roundToPx().coerceIn(0, constraints.maxWidth)
            val spacing = 8.dp.roundToPx().coerceAtMost(constraints.maxWidth - coverWidthPx)
            val detailsStart = coverWidthPx + spacing
            val detailsConstraints = constraints.offset(horizontal = -detailsStart).copy(
                minHeight = constraints.constrainHeight(coverHeight.roundToPx())
            )
            val detailsPlaceable = measurables[1].measure(detailsConstraints)
            val coverPlaceable = measurables[0].measure(Constraints.fixed(coverWidthPx, detailsPlaceable.height))
            layout(detailsStart + detailsPlaceable.width, detailsPlaceable.height) {
                coverPlaceable.placeRelative(0, 0)
                detailsPlaceable.placeRelative(detailsStart, 0)
            }
        }
    } else {
        Row(
            modifier = rowModifier,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            cover(Modifier.width(coverWidth).height(coverHeight))
            details(Modifier.weight(1f).heightIn(min = coverHeight))
        }
    }
}

/** Estimates the card height for loading lists that size their placeholders to the viewport. */
fun horizontalVideoCardSkeletonHeight(
    cardWidth: Dp,
    isTablet: Boolean = false,
    compact: Boolean = false
): Dp {
    val coverHeight = horizontalVideoCoverWidth(cardWidth, isTablet, compact) /
        horizontalVideoCoverAspectRatio(isTablet, compact)
    return videoListCardSkeletonHeight(coverHeight, HorizontalVideoCardPadding)
}

@Composable
fun HorizontalVideoCardSkeleton(
    modifier: Modifier = Modifier,
    isTablet: Boolean = false,
    cardWidth: Dp? = null,
    compact: Boolean = false,
    alignCoverToContent: Boolean = false
) {
    val alignCover = compact && alignCoverToContent
    val aspectRatio = horizontalVideoCoverAspectRatio(isTablet, compact, alignCover)
    if (cardWidth != null) {
        VideoListCardSkeleton(
            modifier = modifier,
            coverWidth = horizontalVideoCoverWidth(cardWidth, isTablet, compact, alignCover),
            coverAspectRatio = aspectRatio,
            contentPadding = HorizontalVideoCardPadding,
            cardShape = MaterialTheme.shapes.medium,
            coverShape = MaterialTheme.shapes.small
        )
    } else {
        BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
            VideoListCardSkeleton(
                coverWidth = horizontalVideoCoverWidth(maxWidth, isTablet, compact, alignCover),
                coverAspectRatio = aspectRatio,
                contentPadding = HorizontalVideoCardPadding,
                cardShape = MaterialTheme.shapes.medium,
                coverShape = MaterialTheme.shapes.small
            )
        }
    }
}

private fun horizontalVideoCoverWidth(
    cardWidth: Dp,
    isTablet: Boolean,
    compact: Boolean,
    alignCover: Boolean = false
): Dp {
    val available = (cardWidth - HorizontalVideoCardPadding * 2).coerceAtLeast(0.dp)
    return when {
        alignCover -> (available * 0.44f).coerceAtMost(144.dp)
        compact -> (available * 0.4f).coerceAtMost(144.dp)
        isTablet -> available * 0.49f
        else -> available * 0.43f
    }
}

private fun horizontalVideoCoverAspectRatio(isTablet: Boolean, compact: Boolean, alignCover: Boolean = false): Float {
    return if (alignCover || (isTablet && !compact)) 16f / 10f else 16f / 9f
}
