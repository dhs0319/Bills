package com.dhs0319.bills.infra.player

import java.util.concurrent.atomic.AtomicLong

internal data class PlaybackDiagnostics(
    val sourceBuildMs: Long? = null,
    val requestToReadyMs: Long? = null,
    val requestToFirstFrameMs: Long? = null,
    val seekCount: Int = 0,
    val lastSeekToReadyMs: Long? = null,
    val rebufferCount: Int = 0,
    val rebufferDurationMs: Long = 0,
    val networkRequests: Long = 0,
    val networkBytes: Long = 0,
    val diskCacheBytes: Long = 0,
    val indexCacheHits: Long = 0,
    val cdnFallbackCount: Long = 0
)

/** No timer or per-byte UI updates. Each source owns its counters, including canceled I/O. */
internal class PlaybackMetricsRecorder(private val nowMs: () -> Long, private val startedAtMs: Long = nowMs()) {
    private val requests = AtomicLong()
    private val bytes = AtomicLong()
    private val cacheBytes = AtomicLong()
    private val indexHits = AtomicLong()
    private val fallbacks = AtomicLong()
    private var sourceBuildMs: Long? = null
    private var readyMs: Long? = null
    private var frameMs: Long? = null
    private var seekStartedMs: Long? = null
    private var awaitingFrameAfterSeek = false
    private var seekCount = 0
    private var seekReadyMs: Long? = null
    private var hasPlayed = false
    private var inBuffering = false
    private var countedRebuffer = false
    private var rebufferStartedMs: Long? = null
    private var rebufferCount = 0
    private var rebufferDurationMs = 0L

    fun onNetworkRequest() { requests.incrementAndGet() }
    fun onNetworkBytes(count: Int) { if (count > 0) bytes.addAndGet(count.toLong()) }
    fun onDiskCacheRead(count: Long) { if (count > 0) cacheBytes.addAndGet(count) }
    fun onIndexCacheHit() { indexHits.incrementAndGet() }
    fun onCdnFallback() { fallbacks.incrementAndGet() }

    @Synchronized
    fun onSourceBuilt(buildStartedAtMs: Long) { sourceBuildMs = (nowMs() - buildStartedAtMs).coerceAtLeast(0) }

    @Synchronized
    fun onFirstFrame() {
        if (frameMs == null) frameMs = (nowMs() - startedAtMs).coerceAtLeast(0)
        if (awaitingFrameAfterSeek) {
            seekStartedMs?.let { seekReadyMs = (nowMs() - it).coerceAtLeast(0) }
            seekStartedMs = null
            awaitingFrameAfterSeek = false
        }
    }

    @Synchronized
    fun onSeek(ready: Boolean) {
        finishRebuffer()
        seekCount++
        seekStartedMs = nowMs()
        awaitingFrameAfterSeek = ready
    }

    @Synchronized
    fun onState(ready: Boolean, buffering: Boolean, isPlaying: Boolean, playRequested: Boolean) {
        if (ready) {
            if (readyMs == null) readyMs = (nowMs() - startedAtMs).coerceAtLeast(0)
            if (!awaitingFrameAfterSeek) {
                seekStartedMs?.let { seekReadyMs = (nowMs() - it).coerceAtLeast(0); seekStartedMs = null }
            }
        }
        if (buffering && !inBuffering) countedRebuffer = false
        if (buffering && hasPlayed && seekStartedMs == null && playRequested) {
            if (!countedRebuffer) { rebufferCount++; countedRebuffer = true }
            if (rebufferStartedMs == null) rebufferStartedMs = nowMs()
        } else finishRebuffer()
        inBuffering = buffering
        if (isPlaying) hasPlayed = true
    }

    @Synchronized
    fun finish() { finishRebuffer() }

    @Synchronized
    fun snapshot(): PlaybackDiagnostics = PlaybackDiagnostics(
        sourceBuildMs, readyMs, frameMs, seekCount, seekReadyMs, rebufferCount,
        rebufferDurationMs + (rebufferStartedMs?.let { (nowMs() - it).coerceAtLeast(0) } ?: 0),
        requests.get(), bytes.get(), cacheBytes.get(), indexHits.get(), fallbacks.get()
    )

    private fun finishRebuffer() {
        rebufferStartedMs?.let { rebufferDurationMs += (nowMs() - it).coerceAtLeast(0) }
        rebufferStartedMs = null
    }
}
