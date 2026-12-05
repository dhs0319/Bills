package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.VideoSleepTimerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class VideoSleepTimer(
    private val scope: CoroutineScope,
    private val elapsedRealtimeMs: () -> Long,
    private val onExpired: () -> Unit
) {
    private val mutableState = MutableStateFlow(VideoSleepTimerState())
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    fun set(minutes: Int, isCustom: Boolean = false) {
        job?.cancel()
        job = null
        if (minutes <= 0) {
            mutableState.value = VideoSleepTimerState()
            return
        }

        val deadlineMs = elapsedRealtimeMs() + minutes.toLong() * 60_000L
        mutableState.value = VideoSleepTimerState(
            durationMinutes = minutes,
            deadlineElapsedRealtimeMs = deadlineMs,
            isCustom = isCustom
        )
        job = scope.launch {
            // Recheck elapsed time after sleep without publishing a new UI state every second.
            var remainingMs = deadlineMs - elapsedRealtimeMs()
            while (remainingMs > 0L) {
                delay(minOf(remainingMs, 1_000L))
                remainingMs = deadlineMs - elapsedRealtimeMs()
            }
            job = null
            mutableState.value = VideoSleepTimerState(hasExpired = true)
            onExpired()
        }
    }
}
