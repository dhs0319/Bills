package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.WatchLaterCursor
import com.dhs0319.bills.core.model.WatchLaterItem
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class WatchLaterQueueState(
    val items: List<WatchLaterItem>,
    val index: Int,
    val hasMore: Boolean,
    val loading: Boolean = false,
    val loadFailed: Boolean = false
) {
    val current get() = items[index]
}

internal class WatchLaterQueue(
    private val scope: CoroutineScope,
    private val fetch: suspend (WatchLaterTab, Boolean, WatchLaterCursor) -> WatchLaterPage
) {
    private val mutableState = MutableStateFlow<WatchLaterQueueState?>(null)
    val state = mutableState.asStateFlow()
    private var tab = WatchLaterTab.UNFINISHED
    private var asc = false
    private var cursor = WatchLaterCursor()
    private var loadJob: Job? = null
    private val visited = HashSet<WatchLaterCursor>()
    private var seen = HashSet<Long>()

    fun start(tab: WatchLaterTab, asc: Boolean, page: WatchLaterPage): VideoTarget? {
        clear()
        val items = appendPlayable(emptyList(), page.items)
        if (!page.hasMore) seen = HashSet()
        val target = items.firstOrNull()?.target ?: return null
        this.tab = tab
        this.asc = asc
        cursor = page.cursor
        mutableState.value = WatchLaterQueueState(items, 0, page.hasMore)
        prefetch()
        return target
    }

    fun select(index: Int): VideoTarget? {
        val queue = state.value ?: return null
        if (index == queue.index) return null
        val target = queue.items.getOrNull(index)?.target ?: return null
        mutableState.value = queue.copy(index = index)
        prefetch()
        return target
    }

    private fun accept(item: WatchLaterItem): Boolean {
        val target = item.target as? VideoTarget.Ugc ?: return false
        return target.aid > 0 && seen.add(target.aid)
    }

    private fun appendPlayable(
        existing: List<WatchLaterItem>,
        incoming: List<WatchLaterItem>
    ): List<WatchLaterItem> {
        // Keep the original snapshot until a removal or an append actually changes it.
        if (existing.isEmpty()) {
            val skipped = incoming.indexOfFirst { !accept(it) }
            if (skipped < 0) return incoming
            return buildList(incoming.size) {
                for (i in 0 until skipped) add(incoming[i])
                for (i in skipped + 1 until incoming.size) if (accept(incoming[i])) add(incoming[i])
            }
        }
        val first = incoming.indexOfFirst(::accept)
        if (first < 0) return existing
        return buildList(existing.size + incoming.size - first) {
            addAll(existing)
            add(incoming[first])
            for (i in first + 1 until incoming.size) if (accept(incoming[i])) add(incoming[i])
        }
    }

    private fun prefetch() {
        val queue = state.value ?: return
        if (!queue.loadFailed && queue.items.size - queue.index <= 3) loadMore()
    }

    fun loadMore() {
        val queue = state.value ?: return
        if (queue.loading || !queue.hasMore) return
        mutableState.value = queue.copy(loading = true, loadFailed = false)
        loadJob = scope.launch {
            try {
                // An entire page may consist of dividers, unavailable videos or duplicates.
                while (true) {
                    val page = fetch(tab, asc, cursor)
                    ensureActive()
                    visited.add(cursor)
                    cursor = page.cursor
                    val hasMore = page.hasMore && cursor !in visited
                    val latest = state.value ?: return@launch
                    val items = appendPlayable(latest.items, page.items)
                    if (items === latest.items && hasMore) continue
                    if (!hasMore) seen = HashSet()
                    mutableState.value = latest.copy(items = items, hasMore = hasMore, loading = false)
                    break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ensureActive()
                mutableState.value = state.value?.copy(loading = false, loadFailed = true)
            }
        }
    }

    fun clear() {
        loadJob?.cancel()
        loadJob = null
        visited.clear()
        if (seen.isNotEmpty()) seen = HashSet()
        mutableState.value = null
    }
}
