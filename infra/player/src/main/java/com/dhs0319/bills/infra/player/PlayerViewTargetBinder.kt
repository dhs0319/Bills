package com.dhs0319.bills.infra.player

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.IdentityHashMap

@UnstableApi
@Composable
fun BindPlayerView(view: PlayerView, player: Player?) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, view, player) {
        val lifecycle = owner.lifecycle
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            PlayerViewTargetBinder.bind(view, player)
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> PlayerViewTargetBinder.bind(view, player)
                Lifecycle.Event.ON_STOP -> PlayerViewTargetBinder.unbind(view)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            PlayerViewTargetBinder.unbind(view)
        }
    }
}

@UnstableApi
object PlayerViewTargetBinder {

    private val boundViews = IdentityHashMap<Player, PlayerView>()

    fun bind(
        view: PlayerView,
        player: Player?
    ) {
        player ?: return unbind(view)
        removeViewEntry(view, keepPlayer = player)
        val oldView = boundViews[player]
        if (oldView === view) {
            if (view.player !== player) {
                view.player = player
            }
            return
        }
        PlayerView.switchTargetView(player, oldView, view)
        boundViews[player] = view
    }

    fun unbind(view: PlayerView) {
        val player = view.player
        if (player != null && boundViews[player] === view) {
            boundViews.remove(player)
            PlayerView.switchTargetView(player, view, null)
            return
        }
        removeViewEntry(view, keepPlayer = null)
        view.player = null
    }

    private fun removeViewEntry(
        view: PlayerView,
        keepPlayer: Player?
    ) {
        boundViews.entries.removeAll { it.value === view && it.key !== keepPlayer }
    }
}
