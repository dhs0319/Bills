package com.dhs0319.bills.feature.space.header

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.dhs0319.bills.core.designsystem.component.BiliImageVariant
import com.dhs0319.bills.core.designsystem.component.rememberBiliImageRequest
import kotlin.math.roundToInt

internal val AvatarOverlap = 24.dp
internal val ProfileCorner = 20.dp

@Stable
internal class SpaceBannerScroll(
    private val grid: LazyStaggeredGridState,
    gap: Float,
    private val hiddenAt: Float,
    private val rangePx: () -> Float
) : NestedScrollConnection {
    // Keep the gesture intact when the image's actual aspect ratio becomes available.
    var progress by mutableFloatStateOf(0f)
        private set
    val range get() = rangePx()
    val extra get() = range * progress

    private val profileVisible by derivedStateOf(structuralEqualityPolicy()) { grid.firstVisibleItemIndex == 0 }
    // Stop invalidating the banner once the profile corners are behind the opaque toolbar.
    private val scrollOffset by derivedStateOf(structuralEqualityPolicy()) {
        if (profileVisible) grid.firstVisibleItemScrollOffset.toFloat().coerceAtMost(hiddenAt) else hiddenAt
    }
    val collapse by derivedStateOf(structuralEqualityPolicy()) { (scrollOffset / gap).coerceAtMost(1f) }

    fun visibleProfileHeight(height: Int): Int =
        if (profileVisible) (height - grid.firstVisibleItemScrollOffset).coerceAtLeast(0) else 0

    fun visibleBottom(height: Float): Float =
        if (scrollOffset >= hiddenAt) 0f else height - range + extra - scrollOffset

    private fun drag(distance: Float): Offset {
        val limit = range
        if (limit <= 0f) return Offset.Zero
        val previous = extra
        val delta = distance.coerceIn(-previous, limit - previous)
        progress = ((previous + delta) / limit).coerceIn(0f, 1f)
        return Offset(0f, delta)
    }

    // Only consume the expanded part before scrolling the list.
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        return if (available.y < 0 && progress > 0f) drag(available.y) else Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0 || grid.canScrollBackward) {
            return Offset.Zero
        }
        return drag(available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (progress <= 0f) return Velocity.Zero
        animate(progress, 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ ->
            progress = value.coerceIn(0f, 1f)
        }
        return Velocity(0f, available.y)
    }
}

@Composable
internal fun rememberBannerScroll(grid: LazyStaggeredGridState, gap: Dp, range: Dp): SpaceBannerScroll {
    val density = LocalDensity.current
    val rangePx by rememberUpdatedState(with(density) { range.toPx() })
    return remember(grid, density, gap) {
        with(density) {
            SpaceBannerScroll(grid, gap.toPx().coerceAtLeast(1f), (gap + AvatarOverlap + ProfileCorner).toPx()) { rangePx }
        }
    }
}

@Composable
internal fun BannerGap(height: Dp, scroll: SpaceBannerScroll) {
    Spacer(Modifier.fillMaxWidth().layout { _, constraints ->
        layout(constraints.maxWidth, height.roundToPx() + scroll.extra.roundToInt()) {}
    })
}

@Composable
internal fun SpaceBanner(
    url: String?,
    expandedHeight: Dp,
    scroll: SpaceBannerScroll,
    aspectRatio: Float,
    dimDayImage: Boolean,
    onLoadError: () -> Unit,
    onAspectRatio: (Float) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var failed by remember(url) { mutableStateOf(false) }
    // Keep the page background until Coil fades in the banner, avoiding a flash of the fallback.
    val fallback = if (url.isNullOrBlank() || failed) {
        Modifier.background(Brush.linearGradient(listOf(colors.primary, colors.tertiaryContainer)))
    } else Modifier
    Box(
        Modifier.fillMaxWidth().height(expandedHeight)
            .drawWithContent {
                val bottom = scroll.visibleBottom(size.height + ProfileCorner.toPx())
                if (bottom > 0f) clipRect(bottom = bottom) { this@drawWithContent.drawContent() }
            }
            .then(fallback)
    ) {
        if (!url.isNullOrBlank()) {
            // Decode once at the expanded size. Reveal the center crop without stretching the image.
            AsyncImage(
                model = rememberBiliImageRequest(url, BiliImageVariant.Original),
                contentDescription = null,
                contentScale = ContentScale.FillHeight,
                onError = {
                    failed = true
                    onLoadError()
                },
                onSuccess = {
                    val image = it.result.image
                    if (image.height > 0) onAspectRatio(image.width.toFloat() / image.height)
                },
                modifier = Modifier.fillMaxSize().drawWithContent {
                    val visible = size.height - scroll.range + scroll.extra
                    val aspect = size.width / size.height
                    val crop = if (aspectRatio > 0) (aspect / aspectRatio).coerceAtLeast(1f) else 1f
                    translate(top = (visible - size.height) / 2f) {
                        scale(1f + (crop - 1f) * (1f - scroll.progress)) {
                            this@drawWithContent.drawContent()
                        }
                    }
                    if (dimDayImage && aspectRatio > 0f) drawRect(Color.Black, alpha = 0.48f)
                }
            )
        }
        SpaceBannerScrim()
    }
}

@Composable
internal fun SpaceBannerScrim() {
    Spacer(
        Modifier.fillMaxWidth().height(160.dp).background(
            Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.52f), Color.Transparent))
        )
    )
}
