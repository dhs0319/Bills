package com.dhs0319.bills.core.model

import androidx.compose.runtime.Immutable

@Immutable
data class VideoSleepTimerState(
    val durationMinutes: Int = 0,
    val deadlineElapsedRealtimeMs: Long = 0L,
    val isCustom: Boolean = false,
    val hasExpired: Boolean = false
) {
    fun remainingSeconds(nowElapsedRealtimeMs: Long): Long {
        val remainingMs = (deadlineElapsedRealtimeMs - nowElapsedRealtimeMs).coerceAtLeast(0L)
        return (remainingMs + 999L) / 1_000L
    }
}
