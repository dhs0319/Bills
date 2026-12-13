package com.dhs0319.bills.playback

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition.Companion.None as EnterNone
import androidx.compose.animation.ExitTransition.Companion.None as ExitNone
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.util.UnstableApi
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.core.model.StreamPlaybackTarget
import com.dhs0319.bills.feature.listen.playback.ListenPlaybackTarget
import com.dhs0319.bills.feature.live.LiveScreen
import com.dhs0319.bills.feature.live.LiveViewModel

@OptIn(UnstableApi::class)
@Composable
fun PlaybackHost(
    mode: PlaybackHostMode,
    playbackHostViewModel: PlaybackHostViewModel,
    onDetailPage: Boolean,
    audioModifier: Modifier,
    onOpenListen: (ListenPlaybackTarget) -> Unit,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onClose: () -> Unit,
    onDismissExpanded: () -> Unit,
    liveViewModel: LiveViewModel,
    modifier: Modifier = Modifier
) {
    val procOwner = remember { ProcessLifecycleOwner.get() }
    val sessionState by playbackHostViewModel.sessionState.collectAsStateWithLifecycle()
    val target = sessionState.target
    val prefs by playbackHostViewModel.playbackPrefs.collectAsStateWithLifecycle()
    // AppInitializer already handles both audio sources, including background pause and resume.
    DisposableEffect(procOwner, target, sessionState.isAudioOnly, prefs.backgroundPlayback) {
        if (target == null || sessionState.isAudioOnly || prefs.backgroundPlayback) {
            return@DisposableEffect onDispose { }
        }
        val lifecycle = procOwner.lifecycle
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> playbackHostViewModel.onEnterBackground()
                Lifecycle.Event.ON_START -> playbackHostViewModel.onReturnForeground()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
        }
    }
    var prevMode by remember { mutableStateOf(mode) }
    LaunchedEffect(mode) { prevMode = mode }
    val skipEnter = mode == PlaybackHostMode.Expanded && prevMode == PlaybackHostMode.Mini
    val enterSpec = if (skipEnter) EnterNone else slideInHorizontally(
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
    ) { fullWidth -> fullWidth }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = target is StreamPlaybackTarget.Live && mode == PlaybackHostMode.Expanded,
            enter = enterSpec,
            exit = ExitNone
        ) {
            LiveScreen(
                onBack = onDismissExpanded,
                viewModel = liveViewModel,
                hostExpanded = true
            )
        }

        when (sessionState.miniPlayerKind(mode, prefs, onDetailPage)) {
            MiniPlayerKind.Listen -> ListenAudioHost(
                viewModel = hiltViewModel(),
                onOpenDetails = onOpenListen,
                modifier = audioModifier
            )
            MiniPlayerKind.VideoAudio -> {
                fun ifCurrent(action: () -> Unit) {
                    val active = playbackHostViewModel.sessionState.value
                    if (active.target == target && active.isAudioOnly &&
                        playbackHostViewModel.hostMode == PlaybackHostMode.Mini
                    ) {
                        action()
                    }
                }
                AudioMiniPlayer(
                    title = sessionState.title,
                    cover = sessionState.cover,
                    progress = playbackHostViewModel.playbackProgress,
                    isPlaying = sessionState.isPlaying,
                    playRequested = sessionState.playRequested,
                    buffering = sessionState.isPreparing || sessionState.playbackState == PlaybackState.Buffering,
                    onExpand = { ifCurrent(onExpand) },
                    onTogglePlay = { ifCurrent(onTogglePlay) },
                    onClose = { ifCurrent(onClose) },
                    modifier = audioModifier
                )
            }
            MiniPlayerKind.Video -> {
                val player by playbackHostViewModel.player.collectAsStateWithLifecycle()
                DraggableMiniPlayerHost(modifier = modifier) {
                    InAppMiniPlayer(
                        player = player,
                        target = checkNotNull(target),
                        sessionState = sessionState,
                        onExpand = onExpand,
                        onTogglePlay = onTogglePlay,
                        onClose = onClose
                    )
                }
            }
            null -> Unit
        }
    }
}
