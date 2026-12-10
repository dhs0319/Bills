package com.dhs0319.bills.infra.player.danmaku

import com.dhs0319.bills.core.model.DanmakuItem
import com.dhs0319.bills.core.model.DanmakuWindow
import master.flame.danmaku.controller.DrawHandler
import master.flame.danmaku.danmaku.model.BaseDanmaku
import master.flame.danmaku.danmaku.model.DanmakuTimer
import master.flame.danmaku.danmaku.model.IDanmakus
import master.flame.danmaku.danmaku.model.android.DanmakuContext
import master.flame.danmaku.danmaku.model.android.Danmakus
import master.flame.danmaku.danmaku.parser.BaseDanmakuParser

/** Owns a bounded rendering window. All engine/list mutations run on DFM's drawing thread. */
internal class DanmakuRenderSession(
    private val view: CanvasDanmakuView,
    private val context: DanmakuContext,
    private val clock: DanmakuPlayerTimeProvider
) {
    private val timer = DanmakuTimer()
    private val mapper = DefaultDanmakuItemMapper()
    private val parser = WindowParser()
    private val windows = linkedMapOf<Long, RenderedWindow>()
    private var preparing = false
    private var prepared = false
    private var visible = false
    private var playing = false
    private var pendingWindows: Pair<List<DanmakuWindow>, Boolean>? = null

    init {
        context.setDanmakuSync(object : master.flame.danmaku.api.PlayerDanmakuSync(clock) {
            // Playback commands below own START/PAUSE. Keep DFM reading the
            // external clock (frozen when paused) until its PAUSE is processed;
            // HALT would make that last frame use DFM's old wall-clock base.
            override fun getSyncState() = SYNC_STATE_PLAYING
            override fun isSyncPlayingState() = false
        })
    }

    fun prepare() {
        if (preparing) return
        preparing = true
        view.setCallback(object : DrawHandler.Callback {
            override fun prepared() {
                view.dispatch {
                    prepared = true
                    pendingWindows?.let { (retained, reset) -> applyWindows(retained, reset) }
                    pendingWindows = null
                    updateRendering()
                }
            }
            override fun updateTimer(timer: DanmakuTimer) = Unit
            override fun danmakuShown(danmaku: BaseDanmaku) = Unit
            override fun drawingFinished() = Unit
        })
        parser.setTimer(timer)
        view.prepare(parser, context)
    }

    fun updateWindows(retained: List<DanmakuWindow>, reset: Boolean) = view.dispatch {
        if (!prepared) {
            pendingWindows = retained to reset
        } else {
            applyWindows(retained, reset)
        }
    }

    private fun applyWindows(retained: List<DanmakuWindow>, reset: Boolean) {
        if (reset) {
            view.resetItems()
            windows.clear()
        }
        val retainedById = retained.associateBy { it.id }
        val iterator = windows.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value.source != retainedById[entry.key]) {
                parser.remove(entry.value.items)
                iterator.remove()
            }
        }
        for (window in retained) {
            if (windows.containsKey(window.id)) continue
            val mapped = window.items.mapNotNull { mapper.map(it, context) }
            windows[window.id] = RenderedWindow(window, mapped)
            for (item in mapped) view.addDanmaku(item)
        }
        view.itemsChanged()
    }

    fun updatePlayback(visible: Boolean, playing: Boolean) = view.dispatch {
        this.visible = visible
        this.playing = playing
        updateRendering()
    }

    private fun updateRendering() {
        if (prepared) view.updateRendering(visible, playing, clock.getCurrentTimeMs(), timer)
    }

    fun appendLive(item: DanmakuItem) = view.dispatch {
        if (!visible || !prepared) return@dispatch
        val danmaku = mapper.map(item, context) ?: return@dispatch
        danmaku.time = clock.getCurrentTimeMs() + LIVE_DANMAKU_LEAD_MS
        danmaku.priority = 1
        danmaku.isLive = true
        view.addDanmaku(danmaku)
    }

    fun clear() = view.dispatch {
        pendingWindows = null
        windows.clear()
        view.resetItems()
        view.itemsChanged()
        view.clear()
    }

    fun release() = view.release()

    private data class RenderedWindow(val source: DanmakuWindow, val items: List<BaseDanmaku>)

    private class WindowParser : BaseDanmakuParser() {
        private lateinit var items: Danmakus

        override fun parse(): IDanmakus = Danmakus(
            IDanmakus.ST_BY_TIME, mContext.isDuplicateMergingEnabled, mContext.baseComparator
        ).also { items = it }

        fun remove(obsolete: List<BaseDanmaku>) {
            if (!::items.isInitialized) return
            for (item in obsolete) items.removeItem(item)
        }
    }
}

private const val LIVE_DANMAKU_LEAD_MS = 1_200L
