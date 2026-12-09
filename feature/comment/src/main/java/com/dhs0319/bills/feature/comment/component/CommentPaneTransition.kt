package com.dhs0319.bills.feature.comment.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.theme.LocalAnimations
import kotlin.math.roundToInt

@Composable
internal fun <T : Any> CommentPaneTransition(
    targetState: T?,
    contentKey: (T?) -> Any?,
    label: String,
    content: @Composable (T) -> Unit
) {
    val animations = LocalAnimations.current
    val enterDuration = (animations.medium * 1.1f).roundToInt().coerceAtLeast(1)
    val exitDuration = (animations.medium * 0.8f).roundToInt().coerceAtLeast(1)
    val enterOffset = with(LocalDensity.current) { 32.dp.toPx() }
    val exitOffset = with(LocalDensity.current) { 24.dp.toPx() }

    AnimatedContent(
        targetState = targetState,
        modifier = Modifier.fillMaxSize().clipToBounds(),
        contentKey = contentKey,
        transitionSpec = {
            (fadeIn(tween(enterDuration, easing = animations.emphasized))
                .togetherWith(fadeOut(tween(exitDuration, easing = animations.standard))))
                // Keep the overlay bounds fixed when transitioning to or from empty content.
                .using(null)
        },
        label = label
    ) { pane ->
        if (pane != null) {
            // AnimatedContent retains the outgoing pane until its exit animation finishes.
            val translationX = transition.animateFloat(
                transitionSpec = {
                    if (this.targetState == EnterExitState.Visible) {
                        tween(enterDuration, easing = animations.emphasized)
                    } else {
                        tween(exitDuration, easing = animations.standard)
                    }
                },
                label = "${label}_translation"
            ) { state ->
                when (state) {
                    EnterExitState.PreEnter -> enterOffset
                    EnterExitState.Visible -> 0f
                    EnterExitState.PostExit -> exitOffset
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { this.translationX = translationX.value }
            ) {
                content(pane)
            }
        }
    }
}
