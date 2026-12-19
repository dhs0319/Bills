package com.dhs0319.bills.core.designsystem.theme

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideIn
import androidx.compose.animation.slideOut
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

// Android-style fastOutExtraSlowIn reaches 40% after the first sixth of the duration.
private val Launch = CubicBezierEasing(0.05f, 0f, 0.133333f, 0.06f)
private val Settle = CubicBezierEasing(0.208333f, 0.82f, 0.25f, 1f)
private val PageMotion = Easing { fraction ->
    val progress = fraction * 6f
    if (progress < 1f) 0.4f * Launch.transform(progress)
    else 0.4f + 0.6f * Settle.transform((progress - 1f) / 5f)
}

// NavHost puts the newer entry on top. Keep the page underneath stationary in both directions.
class NavTransitions internal constructor(
    val enter: EnterTransition,
    val popExit: ExitTransition,
    val exitFade: FiniteAnimationSpec<Float>
) {
    fun exit(scope: AnimatedContentTransitionScope<*>): ExitTransition =
        if (enter == EnterTransition.None) ExitTransition.None
        else with(scope) { ExitTransition.KeepUntilTransitionsFinished }
}

private val NoTransitions = NavTransitions(EnterTransition.None, ExitTransition.None, snap())

fun buildNavTransitions(style: TransitionStyle, motion: BiliAnimations): NavTransitions {
    if (!motion.enabled || style == TransitionStyle.NONE) return NoTransitions

    val enterMs = motion.long
    val exitMs = (motion.medium + motion.long) / 2
    if (style == TransitionStyle.FADE_THROUGH) {
        val fade = tween<Float>(exitMs, easing = motion.standard)
        return NavTransitions(fadeIn(tween(enterMs, easing = motion.standard)), fadeOut(fade), fade)
    }

    // Let the page start moving before revealing it. It is opaque by the first quarter.
    val delay = enterMs / 8
    val appear = fadeIn(tween(enterMs / 4 - delay, delayMillis = delay, easing = LinearEasing))
    // End the transition when it becomes transparent. Sample the original curve up to
    // that point so the visible movement keeps its speed and navigation can settle sooner.
    val visibleMs = (exitMs / 2).coerceAtLeast(1)
    val fraction = visibleMs.toFloat() / exitMs
    val distance = PageMotion.transform(fraction)
    val exitMotion = Easing { PageMotion.transform(it * fraction) / distance }
    val exitFade = tween<Float>(visibleMs, easing = LinearEasing)
    val disappear = fadeOut(exitFade)
    if (style == TransitionStyle.SHARED_AXIS_Z) {
        return NavTransitions(
            enter = appear + scaleIn(tween(enterMs, easing = PageMotion), initialScale = 0.85f),
            popExit = disappear + scaleOut(
                tween(visibleMs, easing = exitMotion),
                targetScale = 1f - 0.10f * distance
            ),
            exitFade = exitFade
        )
    }

    val offset: (IntSize) -> IntOffset = if (style == TransitionStyle.SHARED_AXIS_X) {
        { IntOffset(it.width / 10, 0) }
    } else {
        { IntOffset(0, it.height / 16) }
    }
    return NavTransitions(
        enter = appear + slideIn(tween(enterMs, easing = PageMotion), offset),
        popExit = disappear + slideOut(tween(visibleMs, easing = exitMotion)) { offset(it) * distance },
        exitFade = exitFade
    )
}
