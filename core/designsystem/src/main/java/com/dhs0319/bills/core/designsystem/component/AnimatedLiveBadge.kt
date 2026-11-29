package com.dhs0319.bills.core.designsystem.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** Shares one animation among composed live badges in [content] whenever [enabled] is true. */
@Composable
fun ProvideSharedLiveBadgeAnimation(
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val sharedPhase = remember { SharedLiveBadgePhase() }
    if (enabled && sharedPhase.hasBadges) {
        val phase = rememberLiveBadgePhase()
        DisposableEffect(sharedPhase, phase) {
            sharedPhase.animation = phase
            onDispose { sharedPhase.animation = null }
        }
    }

    CompositionLocalProvider(LocalSharedLiveBadgePhase provides sharedPhase, content = content)
}

/** A looping three-bar live indicator, sized to 16.dp unless overridden with [modifier]. */
@Composable
fun AnimatedLiveBadge(
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    contentDescription: String? = "直播中"
) {
    val sharedPhase = LocalSharedLiveBadgePhase.current
    val phase = if (sharedPhase == null) {
        rememberLiveBadgePhase()
    } else {
        DisposableEffect(sharedPhase) {
            sharedPhase.badgeCount++
            onDispose { sharedPhase.badgeCount-- }
        }
        sharedPhase
    }

    val descriptionModifier = if (contentDescription != null) {
        Modifier.semantics {
            this.contentDescription = contentDescription
            role = Role.Image
        }
    } else {
        Modifier
    }
    val color = tint.takeOrElse { Color.Black }
    Canvas(modifier = modifier.size(16.dp).then(descriptionModifier)) {
        // Draw Material Equalizer's original bar positions and widths directly, once per bar.
        val side = size.minDimension
        val left = (size.width - side) / 2f
        val baseline = (size.height - side) / 2f + side * 800f / 960f
        val barWidth = side * 160f / 960f
        val currentPhase = phase.value
        LiveBars.forEachIndexed { index, bar ->
            val height = side * (bar.middleHeight + bar.amplitude *
                sin(currentPhase + FullCircle * index / LiveBars.size))
            drawRect(
                color = color,
                topLeft = Offset(left + side * (160f + 240f * index) / 960f, baseline - height),
                size = Size(barWidth, height)
            )
        }
    }
}

@Composable
private fun rememberLiveBadgePhase(): State<Float> {
    val transition = rememberInfiniteTransition(label = "Live badge")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = FullCircle,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "Live bars"
    )
}

private val LocalSharedLiveBadgePhase = staticCompositionLocalOf<SharedLiveBadgePhase?> { null }

private class SharedLiveBadgePhase : State<Float> {
    var badgeCount by mutableIntStateOf(0)
    val hasBadges by derivedStateOf { badgeCount > 0 }
    var animation by mutableStateOf<State<Float>?>(null)

    override val value: Float
        get() = animation?.value ?: 0f
}

private data class LiveBar(
    val middleHeight: Float,
    val amplitude: Float
)

private val FullCircle = (2 * PI).toFloat()

private val LiveBars = listOf(
    LiveBar(middleHeight = 0.45f, amplitude = 0.22f),
    LiveBar(middleHeight = 0.55f, amplitude = 0.23f),
    LiveBar(middleHeight = 0.42f, amplitude = 0.19f)
)
