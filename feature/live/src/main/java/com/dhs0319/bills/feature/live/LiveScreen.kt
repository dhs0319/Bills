package com.dhs0319.bills.feature.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dhs0319.bills.core.designsystem.component.PlayerFullscreenSystemBarsEffect
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.model.PlayerSettingsState
import com.dhs0319.bills.feature.live.component.LivePlaybackBody

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveScreen(
    onBack: () -> Unit,
    viewModel: LiveViewModel = hiltViewModel(),
    hostExpanded: Boolean = true
) {
    val route by viewModel.route.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val settingsState by viewModel.settingsState.collectAsStateWithLifecycle(initialValue = remember { PlayerSettingsState() })
    val owner = LocalLifecycleOwner.current
    val isExpandedWidth = LocalConfiguration.current.screenWidthDp >= 840
    var isFull by rememberSaveable { mutableStateOf(false) }
    val fullOn = hostExpanded && isFull
    val isExpanded = hostExpanded && isExpandedWidth && !fullOn

    val toggleFull = { isFull = !isFull }
    val handleBack = {
        if (fullOn) {
            isFull = false
        } else {
            onBack()
        }
    }

    if (hostExpanded) {
        BackHandler(onBack = handleBack)
    }

    LaunchedEffect(hostExpanded) {
        if (!hostExpanded) {
            isFull = false
        }
    }

    DisposableEffect(owner, viewModel) {
        val lifecycle = owner.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                viewModel.ensureStarted()
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            viewModel.ensureStarted()
        }
        onDispose {
            lifecycle.removeObserver(observer)
        }
    }

    if (fullOn) PlayerFullscreenSystemBarsEffect()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (!fullOn) {
            TopAppBar(
                title = {
                    val popularCount by viewModel.popularCount.collectAsStateWithLifecycle()
                    val roomPanel by viewModel.roomPanel.collectAsStateWithLifecycle()
                    TopBarPanel(
                        popularCount = popularCount,
                        watchedText = roomPanel.watchedText,
                        onlineRankText = roomPanel.onlineRankText,
                        rankChangedText = roomPanel.rankChangedText
                    )
                },
                navigationIcon = {
                    IconButton(onClick = handleBack) {
                        Icon(
                            imageVector = MirroredSymbols.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                }
            )
        }

        LivePlaybackBody(
            route = route,
            playbackState = playbackState,
            roomSessionState = viewModel.roomSession,
            player = player,
            isExpanded = isExpanded,
            isFull = fullOn,
            onToggleFull = toggleFull,
            onTogglePlay = viewModel::togglePlayPause,
            onToggleDanmaku = viewModel::setDanmakuEnabled,
            onRetry = viewModel::retry,
            onSwitchQuality = viewModel::switchQuality,
            onSendDanmaku = viewModel::sendDanmaku,
            settingsState = settingsState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

@Composable
private fun TopBarPanel(
    popularCount: Long,
    watchedText: String?,
    onlineRankText: String?,
    rankChangedText: String?
) {
    val parts = listOfNotNull(
        popularCount.takeIf { it > 0L }?.let { "人气 $it" },
        watchedText?.takeIf(String::isNotBlank),
        onlineRankText?.takeIf(String::isNotBlank),
        rankChangedText?.takeIf(String::isNotBlank)
    )
    if (parts.isEmpty()) return
    Text(
        text = parts.joinToString(" · "),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}


