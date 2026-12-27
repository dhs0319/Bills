package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import coil3.ComponentRegistry
import coil3.compose.AsyncImage
import coil3.map.Mapper
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.pxOrElse
import com.dhs0319.bills.core.common.media.BILI_IMAGE_DEFAULT_Q
import com.dhs0319.bills.core.common.media.avatarThumbnailUrl
import com.dhs0319.bills.core.common.media.coverThumbnailUrl
import com.dhs0319.bills.core.common.media.gridThumbnailUrl
import com.dhs0319.bills.core.common.media.originImageUrl
import com.dhs0319.bills.core.common.media.playerCoverUrl
import com.dhs0319.bills.core.common.media.thumbnailUrl
import com.dhs0319.bills.core.designsystem.R

enum class BiliImageVariant(
    val q: Int = BILI_IMAGE_DEFAULT_Q,
    val original: Boolean = false
) {
    Avatar,
    CardCover,
    PlayerCover,
    PreviewThumb,
    GridThumb,
    PostThumb,
    Banner,
    Original(original = true)
}

private data class PlayerCoverImage(val url: String)

// Re-resolve the cover when the window width changes during rotation or resizing.
private data class CardCoverImage(val url: String, val windowWidthDp: Int, val variant: BiliImageVariant)

fun ComponentRegistry.Builder.addPlayerCoverMapper() {
    add(Mapper<PlayerCoverImage, String> { cover, options ->
        playerCoverUrl(cover.url, options.size.width.pxOrElse { Int.MAX_VALUE })
    })
}

fun ComponentRegistry.Builder.addCardCoverMapper() {
    add(Mapper<CardCoverImage, String> { cover, options ->
        val width = options.size.width.pxOrElse { 0 }
        when (cover.variant) {
            BiliImageVariant.GridThumb -> gridThumbnailUrl(cover.url, width)
            BiliImageVariant.PostThumb -> gridThumbnailUrl(cover.url, width, square = false)
            else -> coverThumbnailUrl(cover.url, width, options.size.height.pxOrElse { 0 })
        }
    })
}

@Composable
fun rememberBiliImageRequest(
    url: String?,
    variant: BiliImageVariant = BiliImageVariant.CardCover,
    crossfade: Boolean? = null
): ImageRequest? {
    if (url.isNullOrBlank()) return null
    val context = LocalContext.current
    val sized = variant == BiliImageVariant.CardCover || variant == BiliImageVariant.GridThumb ||
        variant == BiliImageVariant.PostThumb
    val windowWidthDp = if (sized) LocalConfiguration.current.screenWidthDp else 0
    return remember(context, url, variant, windowWidthDp, crossfade) {
        val data = when {
            variant.original -> originImageUrl(url)
            variant == BiliImageVariant.Avatar -> avatarThumbnailUrl(url)
            sized -> CardCoverImage(url, windowWidthDp, variant)
            variant == BiliImageVariant.PlayerCover -> PlayerCoverImage(url)
            else -> thumbnailUrl(url, variant.q)
        }
        ImageRequest.Builder(context).data(data).apply {
            if (crossfade != null) crossfade(crossfade)
        }.build()
    }
}

@Composable
fun BiliAsyncImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    variant: BiliImageVariant = BiliImageVariant.CardCover,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    crossfade: Boolean? = null
) {
    val request = rememberBiliImageRequest(url = url, variant = variant, crossfade = crossfade)
    val avatarPlaceholder = if (variant == BiliImageVariant.Avatar) {
        painterResource(R.drawable.noface)
    } else {
        null
    }
    if (request == null && avatarPlaceholder != null) {
        Image(
            painter = avatarPlaceholder,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
            alignment = alignment
        )
        return
    }
    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        alignment = alignment,
        placeholder = avatarPlaceholder,
        error = avatarPlaceholder,
        fallback = avatarPlaceholder
    )
}
