package com.dhs0319.bills.feature.video.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dhs0319.bills.core.designsystem.component.SleepTimerSettings
import com.dhs0319.bills.feature.video.VideoViewModel

@Composable
internal fun VideoSleepTimerCard(viewModel: VideoViewModel) {
    val state by viewModel.sleepTimerState.collectAsStateWithLifecycle()
    SleepTimerSettings(
        state = state,
        onSetSleepTimer = viewModel::setSleepTimer
    )
}
