package com.dhs0319.bills.feature.dynamic.card

import android.content.res.Configuration
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.theme.LocalAppFontScale
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoTarget

@Immutable
data class DynamicGridLayout(
    val columns: Int, val wide: Boolean, val tablet: Boolean,
    val side: Dp, val edge: Dp, val cardWidth: Dp
) {
    val postInset: Dp get() = if (columns == 1) side else edge

    fun rows(size: Int) = (size + columns - 1) / columns
}

@Composable
fun dynamicGridLayout(width: Dp, side: Dp = 0.dp): DynamicGridLayout {
    val configuration = LocalConfiguration.current
    val fontScale = LocalAppFontScale.current
    val smallestWidth = configuration.smallestScreenWidthDp
    val orientation = configuration.orientation
    return remember(width, side, fontScale, smallestWidth, orientation) {
        val usable = width - side * 2
        val wide = usable >= 720.dp * fontScale.coerceAtLeast(1f)
        val tabletOrLandscape = smallestWidth >= 600 ||
            orientation == Configuration.ORIENTATION_LANDSCAPE
        val columns = if (usable >= 640.dp && tabletOrLandscape) 2 else 1
        val edge = side + if (wide) 24.dp else 12.dp
        val cardWidth = (width - edge * 2 - 12.dp * (columns - 1)) / columns
        DynamicGridLayout(columns, wide, smallestWidth >= 600, side, edge, cardWidth)
    }
}

fun LazyStaggeredGridScope.dynamicCards(
    posts: List<DynamicItem>,
    layout: DynamicGridLayout,
    host: SpaceRoute? = null,
    hostAvatar: String? = null,
    onOpenDynamic: (String) -> Unit,
    onOpenLive: (LiveRoute) -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    extraMenuItems: (@Composable (item: DynamicItem, dismiss: () -> Unit) -> Unit)? = null
) {
    val wide = layout.columns > 1
    items(posts, key = { "d:${it.id}" }, contentType = { it.body::class }) { item ->
        DynamicPostCard(
            item, onOpenDynamic, onOpenLive, onOpenVideo, onOpenSpace,
            modifier = if (wide) Modifier.padding(top = 10.dp) else Modifier.padding(vertical = 4.dp),
            wide = wide, host = host, hostAvatar = hostAvatar,
            extraMenuItems = if (extraMenuItems == null) null else { dismiss -> extraMenuItems(item, dismiss) }
        )
    }
}
