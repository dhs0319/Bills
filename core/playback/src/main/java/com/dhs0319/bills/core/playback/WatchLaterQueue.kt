package com.dhs0319.bills.core.playback

import androidx.compose.runtime.mutableStateListOf
import com.dhs0319.bills.core.model.SpacePlaylist
import com.dhs0319.bills.core.model.VideoQueueItem
import com.dhs0319.bills.core.model.VideoQueuePage
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.WatchLaterCursor
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class WatchLaterQueueState(
    val items: List<VideoQueueItem>,
    val index: Int,
    val hasMore: Boolean,
    val loading: Boolean = false,
    val loadFailed: Boolean = false,
    val spaceOwner: String? = null,
    val total: Int? = null,
    val collectionName: String? = null,
    val oldestFirst: Boolean = false,
    val sorting: Boolean = false,
    val hasPrevious: Boolean = false,
    val loadingPrevious: Boolean = false,
    val previousFailed: Boolean = false
) {
    val nextIndex get() = index + 1
    val previousIndex get() = index - 1
    val current get() = items[index]
    val title: String
        get() = when {
            spaceOwner == null -> "稍后再看"
            !collectionName.isNullOrBlank() -> collectionName
            spaceOwner.isNotBlank() -> "${spaceOwner}的视频"
            else -> "播放列表"
        }
}

internal class WatchLaterQueue(
    private val scope: CoroutineScope,
    private val fetch: suspend (WatchLaterTab, Boolean, WatchLaterCursor) -> WatchLaterPage
) {
    private val mutableState = MutableStateFlow<WatchLaterQueueState?>(null)
    val state = mutableState.asStateFlow()
    private var loadNext: (suspend () -> VideoQueuePage)? = null
    private var loadPrevious: (suspend () -> VideoQueuePage)? = null
    private var orderJob: Job? = null
    private var loadByTime: (suspend (Boolean, VideoQueuePage) -> VideoQueuePage)? = null
    private var previousJob: Job? = null
    private var loadJob: Job? = null
    private var seen = HashSet<Long>()
    private val earlier = mutableStateListOf<VideoQueueItem>()
    private val later = mutableStateListOf<VideoQueueItem>()

    private fun watchLaterPage(tab: WatchLaterTab, asc: Boolean, page: WatchLaterPage): VideoQueuePage {
        val visited = hashSetOf(WatchLaterCursor())
        fun convert(source: WatchLaterPage): VideoQueuePage {
            val cursor = source.cursor
            if (!source.hasMore || !visited.add(cursor)) return VideoQueuePage(source.items)
            return VideoQueuePage(source.items) { convert(fetch(tab, asc, cursor)) }
        }
        return convert(page)
    }

    fun start(tab: WatchLaterTab, asc: Boolean, page: WatchLaterPage): VideoTarget? {
        clear()
        loadByTime = { oldestFirst, _ ->
            watchLaterPage(tab, oldestFirst, fetch(tab, oldestFirst, WatchLaterCursor()))
        }
        return install(watchLaterPage(tab, asc, page), asc)
    }

    fun start(playlist: SpacePlaylist): VideoTarget? {
        clear()
        loadByTime = playlist.loadByTime
        return install(
            playlist.page, playlist.ascending, playlist.startAid,
            playlist.ownerName, playlist.total, playlist.collectionName
        )
    }

    private fun install(
        page: VideoQueuePage, oldestFirst: Boolean, startAid: Long? = null,
        owner: String? = null, total: Int? = null, collectionName: String? = null,
        sortedCollection: Boolean = false
    ): VideoTarget? {
        // The collection time loader already filters and deduplicates the full list off the main thread.
        val items = if (sortedCollection) page.items else appendPlayable(emptyList(), page.items)
        val index = startAid?.let { aid -> items.indexOfFirst { it.queueAid == aid } } ?: 0
        val target = items.getOrNull(index)?.target ?: return null
        loadNext = page.loadNext
        loadPrevious = page.loadPrevious
        if (loadNext == null && loadPrevious == null) seen = HashSet()
        mutableState.value = WatchLaterQueueState(
            items = items,
            index = index,
            hasPrevious = loadPrevious != null,
            hasMore = loadNext != null,
            spaceOwner = owner,
            total = total,
            collectionName = collectionName,
            oldestFirst = oldestFirst
        )
        prefetch()
        return target
    }

    suspend fun toggleOrder(): VideoTarget? {
        val queue = state.value ?: return null
        if (queue.sorting) return null
        val load = loadByTime ?: return null
        val job = currentCoroutineContext().job
        orderJob = job
        mutableState.value = queue.copy(sorting = true)
        try {
            val oldestFirst = !queue.oldestFirst
            // Curated collections sort the loaded snapshot plus its remaining pages.
            // Reuse a pending append before handing its cursor to the sort.
            if (queue.collectionName != null) loadJob?.join()
            job.ensureActive()
            val latest = state.value ?: return null
            var page = load(oldestFirst, VideoQueuePage(latest.items, loadPrevious, loadNext))
            while (page.items.none { it.queueAid > 0 && it.target != null }) {
                job.ensureActive()
                page = page.loadNext?.invoke() ?: error("没有可播放的视频")
            }
            job.ensureActive()
            resetPages()
            return install(
                page, oldestFirst, owner = queue.spaceOwner, total = queue.total, collectionName = queue.collectionName,
                sortedCollection = queue.collectionName != null && page.loadNext == null && page.loadPrevious == null
            )
        } finally {
            if (orderJob === job) {
                orderJob = null
                if (state.value?.sorting == true) mutableState.value = state.value?.copy(sorting = false)
            }
        }
    }

    fun select(index: Int): VideoTarget? {
        val queue = state.value ?: return null
        val target = queue.items.getOrNull(index)?.target ?: return null
        orderJob?.cancel()
        orderJob = null
        mutableState.value = queue.copy(index = index, sorting = false)
        if (index == queue.index) return null
        prefetch()
        return target
    }

    private fun accept(item: VideoQueueItem): Boolean {
        val aid = item.queueAid
        return aid > 0 && seen.add(aid)
    }

    private fun appendPlayable(
        existing: List<VideoQueueItem>,
        incoming: List<VideoQueueItem>,
        prepend: Boolean = false
    ): List<VideoQueueItem> {
        // Keep the original snapshot until a removal or an append actually changes it.
        if (existing.isEmpty()) {
            val skipped = incoming.indexOfFirst { !accept(it) }
            if (skipped < 0) return incoming
            return buildList(incoming.size) {
                for (i in 0 until skipped) add(incoming[i])
                for (i in skipped + 1 until incoming.size) if (accept(incoming[i])) add(incoming[i])
            }
        }
        val fresh = incoming.filter(::accept)
        if (fresh.isEmpty()) return existing
        val initial = (existing as? QueueSnapshot)?.initial ?: existing
        if (prepend) earlier.addAll(fresh.asReversed()) else later.addAll(fresh)
        return QueueSnapshot(earlier.toList(), initial, later.toList())
    }

    private fun prefetch() {
        val queue = state.value ?: return
        if (queue.hasPrevious && !queue.previousFailed && queue.index < 3) loadMore(previous = true)
        if (!queue.loadFailed && queue.items.size - queue.index <= 3) loadMore()
    }

    fun loadMore(previous: Boolean = false) {
        val queue = state.value ?: return
        if (queue.sorting) return
        if (previous) return prependPage(queue)
        if (queue.loading || !queue.hasMore) return
        mutableState.value = queue.copy(loading = true, loadFailed = false)
        loadJob = scope.launch {
            try {
                // An entire page may consist of dividers, unavailable videos or duplicates.
                while (true) {
                    val page = checkNotNull(loadNext).invoke()
                    ensureActive()
                    val latest = state.value ?: return@launch
                    val items = appendPlayable(latest.items, page.items)
                    // Watch later may contain divider-only pages. Space stops on a page without new videos.
                    loadNext = if (items === latest.items && latest.spaceOwner != null) null else page.loadNext
                    val hasMore = loadNext != null
                    if (items === latest.items && hasMore) continue
                    if (!hasMore && loadPrevious == null) seen = HashSet()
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

    // Only a space queue opened at a server-provided cursor can have preceding pages.
    private fun prependPage(queue: WatchLaterQueueState) {
        val fetchPage = loadPrevious ?: return
        if (queue.loadingPrevious) return
        mutableState.value = queue.copy(loadingPrevious = true, previousFailed = false)
        previousJob = scope.launch {
            try {
                val page = fetchPage()
                ensureActive()
                val latest = state.value ?: return@launch
                val items = appendPlayable(latest.items, page.items, prepend = true)
                loadPrevious = if (items === latest.items) null else page.loadPrevious
                if (loadPrevious == null && loadNext == null) seen = HashSet()
                mutableState.value = latest.copy(
                    items = items,
                    index = latest.index + (items.size - latest.items.size),
                    hasPrevious = loadPrevious != null,
                    loadingPrevious = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ensureActive()
                mutableState.value = state.value?.copy(loadingPrevious = false, previousFailed = true)
            }
        }
    }

    fun clear() {
        orderJob?.cancel()
        orderJob = null
        loadByTime = null
        resetPages()
        mutableState.value = null
    }

    private fun resetPages() {
        previousJob?.cancel()
        previousJob = null
        loadPrevious = null
        loadJob?.cancel()
        loadJob = null
        loadNext = null
        earlier.clear()
        later.clear()
        if (seen.isNotEmpty()) seen = HashSet()
    }
}

// Grow both ends by appending. The initial snapshot and all published pages stay unchanged.
private class QueueSnapshot(
    private val earlier: List<VideoQueueItem>,
    val initial: List<VideoQueueItem>,
    private val later: List<VideoQueueItem>
) : AbstractList<VideoQueueItem>(), RandomAccess {
    override val size = earlier.size + initial.size + later.size

    override fun get(index: Int): VideoQueueItem {
        val offset = index - earlier.size
        return when {
            offset < 0 -> earlier[-offset - 1]
            offset < initial.size -> initial[offset]
            else -> later[offset - initial.size]
        }
    }
}
