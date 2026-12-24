package com.dhs0319.bills.feature.video.detail

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private const val PLAYER_ASPECT = 16f / 9f

private enum class DetailSlot { Summary, Tabs }

@Composable
internal fun isPhoneLandscape(): Boolean {
    val configuration = LocalConfiguration.current
    return configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
        configuration.smallestScreenWidthDp < 600
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VideoDetailLayout(
    isLandscape: Boolean,
    isExpandedWidth: Boolean,
    playerOnly: Boolean,
    audioOnly: Boolean,
    exiting: Boolean,
    animated: Boolean,
    player: @Composable (Modifier) -> Unit,
    detail: @Composable (summaryModifier: Modifier, tabsModifier: Modifier) -> Unit
) {
    val widePortrait = isExpandedWidth && !isLandscape
    val phoneLandscape = !playerOnly && isLandscape && isPhoneLandscape()
    val windowInsets = when {
        playerOnly -> WindowInsets()
        // Reserve the space for system bars while they slide back in after fullscreen playback.
        isLandscape -> WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout).union(WindowInsets.ime)
        widePortrait -> WindowInsets.statusBars
        else -> WindowInsets()
    }
    val playerFrame = when {
        playerOnly -> Modifier
        isLandscape -> Modifier.background(Color.Black)
        widePortrait -> Modifier.clip(MaterialTheme.shapes.extraLarge)
        audioOnly -> Modifier
        else -> Modifier.background(Color.Black)
    }
    // 全屏切换时保留同一个布局节点，避免原生视频层沿用上一帧的状态栏偏移。
    val playerInsets = if (!playerOnly && !isLandscape && !widePortrait && !audioOnly) {
        WindowInsets.statusBars
    } else WindowInsets()
    val playerSize = if (playerOnly || widePortrait || audioOnly) Modifier.fillMaxSize() else Modifier.aspectRatio(PLAYER_ASPECT)

    // Replay the last placed layers on pop. The outgoing pager and lists leave hit testing
    // immediately, while the video SurfaceView keeps its own visibility and binding lifecycle.
    val cacheContent = animated && !playerOnly
    val tabsLayer = if (cacheContent) rememberGraphicsLayer() else null
    val summaryLayer = if (cacheContent && isLandscape) rememberGraphicsLayer() else null
    val audioLayer = if (cacheContent && audioOnly) rememberGraphicsLayer() else null
    val exitDrawing = if (!exiting) Modifier else Modifier.drawWithContent {
        drawContent()
        audioLayer?.let { drawLayer(it) }
        summaryLayer?.let { drawLayer(it) }
        tabsLayer?.let { drawLayer(it) }
    }

    Layout(
        modifier = Modifier.fillMaxSize()
            .background(if (playerOnly) Color.Black else MaterialTheme.colorScheme.background)
            .windowInsetsPadding(windowInsets)
            .padding(if (widePortrait && !playerOnly) 16.dp else 0.dp)
            .then(exitDrawing),
        content = {
            // Keep the AndroidView attached when only the player's bounds change.
            if (!exiting || !audioOnly) {
                Box(playerFrame.windowInsetsPadding(playerInsets), contentAlignment = Alignment.Center) {
                    player(playerSize)
                }
            }
            if (!playerOnly && !exiting) {
                detail(Modifier.layoutId(DetailSlot.Summary), Modifier.layoutId(DetailSlot.Tabs))
            }
        }
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        if (exiting && audioOnly) return@Layout layout(width, height) {}
        val playerMeasurable = measurables.first()
        if (playerOnly) {
            val frame = playerMeasurable.measure(constraints)
            return@Layout layout(width, height) { frame.placeRelative(0, 0) }
        }

        fun Placeable.PlacementScope.placePane(pane: Placeable?, x: Int, y: Int, layer: GraphicsLayer?) {
            if (layer == null) pane?.placeRelative(x, y)
            else pane?.placeRelativeWithLayer(x, y, layer)
        }

        val tabsMeasurable = if (exiting) null else measurables.first { it.layoutId == DetailSlot.Tabs }
        when {
            isLandscape -> {
                val gap = 8.dp.roundToPx().coerceAtMost(width)
                val columnWidth = ((width - gap) * if (phoneLandscape) 0.60f else 0.68f).roundToInt()
                val summaryHeight = if (phoneLandscape) height * 0.26f
                    else maxOf(height * 0.34f, minOf(164.dp.toPx(), height * 0.5f))
                val availableHeight = (height - summaryHeight).roundToInt()
                val playerHeight = if (audioOnly) {
                    // Keep the cover visible in short landscape windows.
                    (availableHeight * 0.92f).roundToInt().coerceAtLeast(minOf(208.dp.roundToPx(), availableHeight))
                } else availableHeight
                val frame = playerMeasurable.measure(
                    Constraints(
                        minWidth = if (phoneLandscape) 0 else columnWidth,
                        maxWidth = columnWidth,
                        maxHeight = playerHeight
                    )
                )
                val summary = if (exiting) null else measurables.first { it.layoutId == DetailSlot.Summary }
                    .measure(Constraints.fixed(frame.width, height - frame.height))
                val tabs = tabsMeasurable?.measure(Constraints.fixed(width - frame.width - gap, height))
                layout(width, height) {
                    placePane(frame, 0, 0, audioLayer)
                    placePane(summary, 0, frame.height, summaryLayer)
                    placePane(tabs, frame.width + gap, 0, tabsLayer)
                }
            }

            widePortrait -> {
                val gap = 16.dp.roundToPx().coerceAtMost(width)
                val playerWidth = ((width - gap) * 0.54f).roundToInt()
                val frame = playerMeasurable.measure(Constraints.fixed(playerWidth, height))
                val tabs = tabsMeasurable?.measure(Constraints.fixed(width - playerWidth - gap, height))
                layout(width, height) {
                    placePane(frame, 0, 0, audioLayer)
                    placePane(tabs, playerWidth + gap, 0, tabsLayer)
                }
            }

            else -> {
                // Leave the tabs and part of their content visible even in a short window.
                val maxPlayerHeight = if (audioOnly) {
                    minOf(width * 0.90f, height * 0.50f).roundToInt()
                } else height
                val frame = playerMeasurable.measure(constraints.copy(minHeight = 0, maxHeight = maxPlayerHeight))
                val tabs = tabsMeasurable?.measure(Constraints.fixed(width, height - frame.height))
                layout(width, height) {
                    placePane(frame, 0, 0, audioLayer)
                    placePane(tabs, 0, frame.height, tabsLayer)
                }
            }
        }
    }
}
