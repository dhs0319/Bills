package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.PlaybackMarker
import com.dhs0319.bills.core.model.SegmentCategory
import com.dhs0319.bills.core.model.SkipMode
import com.dhs0319.bills.core.model.SponsorBlockServer
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.settings.SponsorBlockConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SegmentPrompt(
    val segment: SponsorSegment,
    val color: Int,
    val resumePositionMs: Long? = null
) {
    val isUndo: Boolean get() = resumePositionMs != null
}

internal class SponsorBlockSession(
    private val settings: Flow<SponsorBlockConfig>,
    private val fetch: suspend (SponsorBlockServer, String, Long) -> List<SponsorSegment>,
    private val positionMs: () -> Long,
    private val seekTo: (Long) -> Unit
) {
    private val _markers = MutableStateFlow<List<PlaybackMarker>>(emptyList())
    private val _prompt = MutableStateFlow<SegmentPrompt?>(null)
    private var manualSegment: SponsorSegment? = null
    private var undoTimeout: Job? = null
    private var undoSeekEvent = 0L
    private var replay: LongRange? = null
    val markers = _markers.asStateFlow()
    val prompt = _prompt.asStateFlow()

    fun clear() {
        _markers.value = emptyList()
        resetPrompts()
    }

    private fun resetPrompts() {
        undoTimeout?.cancel()
        undoTimeout = null
        manualSegment = null
        replay = null
        _prompt.value = null
    }

    fun dismiss(prompt: SegmentPrompt) {
        // 保留当前手动片段，直到离开它，避免暂停或变速时重复提示。
        if (!prompt.isUndo && _prompt.value === prompt) _prompt.value = null
    }

    fun activate(prompt: SegmentPrompt) {
        if (_prompt.value !== prompt) return
        val segment = prompt.segment
        val resume = prompt.resumePositionMs
        if (resume == null && positionMs() !in segment.startMs until segment.endMs) return
        undoTimeout?.cancel()
        manualSegment = null
        _prompt.value = null
        // 撤销后允许看完这次合并跳过的整个区间，包括“自动跳过”的片段。
        if (resume != null) replay = segment.startMs until segment.endMs
        seekTo(resume ?: segment.endMs)
    }

    // 随单个视频的加载作用域取消。切换清晰度、倍速和规则时复用已查询的片段。
    fun start(scope: CoroutineScope, video: StateFlow<VideoPlaybackState>) {
        scope.launch {
            val config = settings.stateIn(this)
            config.map { prefs ->
                prefs.server.takeIf { prefs.enabled && SegmentCategory.entries.any { prefs.rule(it).mode != SkipMode.Off } }
            }.distinctUntilChanged().collectLatest { server ->
                if (server != null) observeSource(video, config, server) else clear()
            }
        }
    }

    private suspend fun observeSource(
        video: StateFlow<VideoPlaybackState>,
        config: StateFlow<SponsorBlockConfig>,
        server: SponsorBlockServer
    ) {
        video.map { state ->
            // 自动播放或用户点播放后即可并行查询，仅浏览详情时不发请求。
            state.ids.takeIf {
                !state.waitingForPlay && (state.isPreparing || state.playbackSource != null) &&
                    it.cid > 0 && !it.bvid.isNullOrBlank()
            }
        }.distinctUntilChanged { old, new ->
            old?.cid == new?.cid && old?.bvid == new?.bvid
        }.collectLatest { source ->
            clear()
            val bvid = source?.bvid ?: return@collectLatest
            val segments = fetch(server, bvid, source.cid)
            if (segments.isEmpty()) return@collectLatest
            // 缓存或网络可能先于取流返回，等同一分 P 设置好起播位置后再处理片段。
            video.first {
                !it.isPreparing && !it.waitingForPlay && it.playbackSource != null &&
                    it.ids.bvid == bvid && it.ids.cid == source.cid
            }
            applyRules(video, config, segments)
        }
    }

    private suspend fun applyRules(
        video: StateFlow<VideoPlaybackState>,
        config: StateFlow<SponsorBlockConfig>,
        segments: List<SponsorSegment>
    ) {
        val duration = video.value.playbackSource?.durationMs?.takeIf { it > 0 } ?: Long.MAX_VALUE
        val timeline = segments.mapNotNull {
            when {
                it.startMs >= duration -> null
                it.endMs > duration -> it.copy(endMs = duration)
                else -> it
            }
        }
        if (timeline.isEmpty()) return
        // 绘制顺序按长度固定，长片段先画，让重叠的短片段和精彩时刻保持可见。
        val drawOrder = timeline.sortedByDescending { it.endMs - it.startMs }
        val skipped = mutableSetOf<SponsorSegment>()
        config.onEach { prefs ->
            _markers.value = drawOrder.mapNotNull { segment ->
                val rule = prefs.rule(segment.category)
                if (rule.mode == SkipMode.Off) null else PlaybackMarker(segment.startMs, segment.endMs, rule.color)
            }
            _prompt.value?.let { prompt ->
                val color = prefs.rule(prompt.segment.category).color
                if (color != prompt.color) _prompt.value = SegmentPrompt(prompt.segment, color, prompt.resumePositionMs)
            }
        }.distinctUntilChanged { old, new ->
            // 改色不重启播放监听，也不重置取消、撤销期限和回看区间。
            timeline.all { old.rule(it.category).mode == new.rule(it.category).mode }
        }.collectLatest { prefs ->
            resetPrompts()
            val actions = timeline.filter {
                val mode = prefs.rule(it.category).mode
                it.startMs < it.endMs && !it.category.markerOnly && mode != SkipMode.Off && mode != SkipMode.Mark
            }
            if (actions.isEmpty()) return@collectLatest
            coroutineScope {
                video.distinctUntilChanged { old, new ->
                    old.isPlaying == new.isPlaying && old.speed == new.speed && old.seekEventId == new.seekEventId
                }.collectLatest { state ->
                    if (_prompt.value?.isUndo == true && state.seekEventId > undoSeekEvent) resetPrompts()
                    followPlayback(state, actions, config, skipped, this)
                }
            }
        }
    }

    private fun manualPrompt(config: SponsorBlockConfig) = manualSegment?.let {
        SegmentPrompt(it, config.rule(it.category).color)
    }

    private suspend fun followPlayback(
        state: VideoPlaybackState,
        actions: List<SponsorSegment>,
        config: StateFlow<SponsorBlockConfig>,
        skipped: MutableSet<SponsorSegment>,
        ruleScope: CoroutineScope
    ) {
        while (true) {
            val prefs = config.value
            if (!prefs.enabled) return
            val now = positionMs()
            var target = now
            var automatic: SponsorSegment? = null
            var manual: SponsorSegment? = null
            replay = replay?.takeIf { now in it }
            val replayEnd = replay?.let { it.last + 1 } ?: 0L
            var next = if (replayEnd > now) replayEnd else Long.MAX_VALUE
            // 已按起点排序，连续或重叠的自动跳过区间只提交一次跳转。
            for (segment in actions) {
                if (segment.endMs <= now) continue
                val mode = prefs.rule(segment.category).mode
                if (mode == SkipMode.Off || mode == SkipMode.Mark) continue
                if (mode == SkipMode.Once && segment in skipped) continue
                if (mode == SkipMode.Always && segment.startMs < replayEnd) continue
                if (segment.startMs > target) {
                    next = minOf(next, segment.startMs)
                    break
                }
                if (mode == SkipMode.Manual) {
                    if (manual == null || manual.endMs < segment.endMs) manual = segment
                    next = minOf(next, segment.endMs)
                } else if (state.isPlaying) {
                    if (automatic == null) automatic = segment
                    if (mode == SkipMode.Once) skipped.add(segment)
                    target = maxOf(target, segment.endMs)
                }
            }
            if (automatic != null) {
                manualSegment = null
                val undo = SegmentPrompt(automatic.copy(endMs = target), prefs.rule(automatic.category).color, now)
                _prompt.value = undo
                undoSeekEvent = state.seekEventId + 1
                // 计时跟随当前视频和规则，暂停、变速和本次跳转都不会重置三秒期限。
                undoTimeout?.cancel()
                undoTimeout = ruleScope.launch {
                    delay(3_000L)
                    if (_prompt.value?.segment === undo.segment) _prompt.value = manualPrompt(config.value)
                }
                seekTo(target)
                return
            }
            if (manualSegment != manual) {
                manualSegment = manual
                if (_prompt.value?.isUndo != true) _prompt.value = manualPrompt(prefs)
            }
            if (!state.isPlaying || next == Long.MAX_VALUE) return
            // 只在下一处边界唤醒，暂停、变速和跳转由播放器事件取消并重新调度。
            delay(((next - now) / state.speed.coerceAtLeast(0.1f)).toLong().coerceAtLeast(16L))
        }
    }
}
