package com.dhs0319.bills.feature.comment.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import com.dhs0319.bills.core.designsystem.theme.LocalAnimations

@Composable
internal fun <T : Any> CommentPaneTransition(
    targetState: T?,
    contentKey: (T?) -> Any?,
    label: String,
    content: @Composable (T) -> Unit
) {
    val animations = LocalAnimations.current
    val transitionDuration = animations.long.coerceAtLeast(1)

    AnimatedContent(
        targetState = targetState,
        modifier = Modifier.fillMaxSize().clipToBounds(),
        contentKey = contentKey,
        transitionSpec = {
            (slideInHorizontally(
                initialOffsetX = { fullWidth -> fullWidth },
                animationSpec = tween(transitionDuration, easing = animations.standard)
            ).togetherWith(
                slideOutHorizontally(
                    targetOffsetX = { fullWidth -> fullWidth },
                    animationSpec = tween(transitionDuration, easing = animations.standard)
                )
            ))
                // Keep the overlay bounds fixed when transitioning to or from empty content.
                .using(null)
        },
        label = label
    ) { pane ->
        if (pane != null) {
            // AnimatedContent retains the outgoing pane until its exit animation finishes.
            content(pane)
        }
    }
}
