package com.dhs0319.bills.core.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class BiliAnimations(
    val short: Int,
    val medium: Int,
    val long: Int,
    val extraLong: Int,
    val standard: Easing,
    val enabled: Boolean
) {
    val shortSpec = spec<Float>(short)
    val mediumSpec = spec<Float>(medium)
    internal val colorSpec = spec<Color>(medium)

    private fun <T> spec(duration: Int): FiniteAnimationSpec<T> =
        if (enabled) tween(duration, easing = standard) else snap()
}

val LocalAnimations = compositionLocalOf { createAnimations(AnimationSpeed.NORMAL) }

private val StandardEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

fun createAnimations(speed: AnimationSpeed): BiliAnimations {
    // Duration-only callers still expect a positive duration when motion is disabled.
    val factor = speed.multiplier
    return BiliAnimations(
        short = (100 * factor).toInt().coerceAtLeast(1),
        medium = (200 * factor).toInt().coerceAtLeast(1),
        long = (300 * factor).toInt().coerceAtLeast(1),
        extraLong = (400 * factor).toInt().coerceAtLeast(1),
        standard = StandardEasing,
        enabled = speed != AnimationSpeed.OFF
    )
}

@Composable
fun ProvideAnimations(
    speed: AnimationSpeed,
    content: @Composable () -> Unit
) {
    val anim = remember(speed) { createAnimations(speed) }
    CompositionLocalProvider(
        LocalAnimations provides anim,
        content = content
    )
}
