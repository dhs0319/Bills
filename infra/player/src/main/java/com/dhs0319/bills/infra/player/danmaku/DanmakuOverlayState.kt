package com.dhs0319.bills.infra.player.danmaku

import com.dhs0319.bills.core.model.DanmakuConfig
import com.dhs0319.bills.core.model.DanmakuItem
import com.dhs0319.bills.core.model.DanmakuSessionState
import com.dhs0319.bills.core.model.DanmakuWindow
import com.dhs0319.bills.core.model.toDanmakuWindowId
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import master.flame.danmaku.danmaku.model.android.DanmakuContext

class DanmakuOverlayState internal constructor(
    internal val danmakuView: CanvasDanmakuView,
    private val danmakuContext: DanmakuContext,
    private val timeProvider: DanmakuPlayerTimeProvider,
    private val session: DanmakuRenderSession,
    initialConfig: DanmakuConfig? = null
) {
    private val released = AtomicBoolean(false)
    private var prepared = false
    private var sourceKey: String? = null
    // The production context already has this config before engine preparation.
    private var lastConfig: DanmakuConfig? = initialConfig
    private var lastPlayback: RenderPlayback? = null
    private val windowState = DanmakuWindowState()
    private var lastSeekEventId = 0L

    private fun prepare() {
        if (prepared) return
        prepared = true
        session.prepare()
        lastPlayback = null
    }

    fun sync(
        danmakuState: DanmakuSessionState,
        config: DanmakuConfig,
        positionMs: Long,
        isPlaying: Boolean,
        speed: Float,
        seekEventId: Long,
        hasSource: Boolean,
        foreground: Boolean = true
    ) {
        if (released.get()) return
        val changedSource = sourceKey != danmakuState.sourceKey
        val seek = seekEventId != 0L && seekEventId != lastSeekEventId
        val changedFilter = lastConfig?.let { it.weightFilterLevel != config.weightFilterLevel } == true
        sourceKey = danmakuState.sourceKey
        val reset = changedSource || seek || changedFilter
        if (reset) windowState.clear()
        lastSeekEventId = seekEventId
        val visible = config.enabled && hasSource && foreground
        syncClock(positionMs.coerceAtLeast(0L), isPlaying && hasSource, speed,
            changedSource || seek ||
                (lastPlayback?.visible != visible && isPlaying && hasSource))
        val update = if (visible) {
            prepare()
            applyConfig(config)
            windowState.update(danmakuState, positionMs.toDanmakuWindowId(), seek)
        } else null
        if (update != null) {
            // A ready replacement resets the engine itself. Avoid clearing its
            // tracks/cache twice and submitting an intermediate empty Surface.
            session.updateWindows(update.windows, update.reset)
        } else if (reset && prepared) {
            session.clear()
        }
        syncPlayback(visible, isPlaying && hasSource, changedSource || seek)
    }

    fun syncLive(
        config: DanmakuConfig,
        isPlaying: Boolean,
        speed: Float,
        hasSource: Boolean,
        foreground: Boolean = true
    ) {
        if (released.get()) return
        val visible = config.enabled && hasSource && foreground
        syncClock(timeProvider.getCurrentTimeMs(), isPlaying && hasSource, speed, false)
        if (visible) {
            prepare()
            applyConfig(config)
        }
        syncPlayback(visible, isPlaying && hasSource)
    }

    private fun syncClock(position: Long, playing: Boolean, speed: Float, anchor: Boolean) {
        val clampedSpeed = speed.coerceIn(0.25f, 3f)
        appliedSpeed = clampedSpeed
        if (anchor) {
            timeProvider.overrideState(position, playing, clampedSpeed)
        } else if (timeProvider.isPlaying() != playing) {
            timeProvider.transitionPlayback(position, playing, clampedSpeed)
        } else if (lastPlayback?.speed != clampedSpeed) {
            timeProvider.overrideState(timeProvider.getCurrentTimeMs(), playing, clampedSpeed)
        }
    }

    private fun syncPlayback(visible: Boolean, playing: Boolean, force: Boolean = false) {
        val next = RenderPlayback(visible, playing, appliedSpeed)
        if (!force && lastPlayback == next) return
        lastPlayback = next
        if (prepared) session.updatePlayback(visible, playing)
    }

    private var appliedSpeed = 1f

    private fun applyConfig(config: DanmakuConfig) {
        if (lastConfig == config) return
        val previous = lastConfig
        lastConfig = config
        danmakuView.dispatch {
            danmakuContext.applyConfig(config, danmakuView.context, previous)
            if (previous != null && previous.fontWeight != config.fontWeight) {
                danmakuView.textStyleChanged()
            }
        }
    }

    fun clearLiveDanmakus() {
        if (released.get()) return
        windowState.clear()
        if (prepared) session.clear()
    }

    fun appendDanmaku(item: DanmakuItem) {
        if (!released.get() && prepared && lastPlayback?.visible == true) session.appendLive(item)
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        danmakuView.setHardwareFailureListener(null)
        if (!prepared) return
        // DFM release joins worker threads. Keep that wait off the main thread.
        thread(isDaemon = true, name = "DanmakuRelease") { session.release() }
    }
}

private data class RenderPlayback(val visible: Boolean, val playing: Boolean, val speed: Float)

/** Keeps adjacent windows only; equality is checked on window changes, never per frame. */
internal class DanmakuWindowState {
    private var current: DanmakuWindow? = null
    private var previous: DanmakuWindow? = null
    private var next: DanmakuWindow? = null

    fun update(state: DanmakuSessionState, id: Long, discontinuity: Boolean): WindowUpdate? {
        val ready = state.windowAt(id) ?: return null
        val existing = current
        val continuous = !discontinuity && existing != null && id in existing.id..existing.id + 1L
        val reset = !continuous || (existing?.id == id && existing != ready)
        val oldWindows = listOfNotNull(previous, existing, next)
        previous = if (reset) null else if (existing?.id == id) previous else existing
        current = ready
        next = state.windowAt(id + 1L)
        val retained = listOfNotNull(previous, current, next)
        return if (!reset && oldWindows == retained) null else WindowUpdate(retained, reset)
    }

    fun clear() {
        current = null
        previous = null
        next = null
    }
}

internal data class WindowUpdate(val windows: List<DanmakuWindow>, val reset: Boolean)
