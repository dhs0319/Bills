package com.dhs0319.bills.infra.player

/** Counts network bytes only while a visible consumer needs the speed. */
internal class TransferSpeedMeter {
    @Volatile
    var enabled: Boolean = false
        private set
    private var bytes = 0L
    private var sampledAtMs = 0L
    private var smoothedSpeed = 0.0

    @Synchronized
    fun setEnabled(value: Boolean, nowMs: Long) {
        if (enabled == value) return
        bytes = 0L
        sampledAtMs = nowMs
        smoothedSpeed = 0.0
        enabled = value
    }

    fun addBytes(count: Int) {
        if (!enabled || count <= 0) return
        synchronized(this) {
            if (enabled) bytes += count
        }
    }

    @Synchronized
    fun sample(nowMs: Long): Long {
        if (!enabled) return 0L
        val elapsedMs = nowMs - sampledAtMs
        if (elapsedMs <= 0L) return smoothedSpeed.toLong()
        val measuredSpeed = bytes * 1_000.0 / elapsedMs
        smoothedSpeed += (measuredSpeed - smoothedSpeed) * 0.35
        bytes = 0L
        sampledAtMs = nowMs
        return smoothedSpeed.toLong()
    }
}
