package com.dhs0319.bills.feature.space

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateListOf
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.SpaceCategory
import com.dhs0319.bills.core.model.SpaceOpus
import com.dhs0319.bills.core.model.SpaceOrderOption
import com.dhs0319.bills.core.model.SpaceProfile
import com.dhs0319.bills.core.model.SpaceVideo

enum class SpaceSection(val label: String) {
    HOME("主页"), DYNAMIC("动态"), SUBMISSIONS("投稿")
}

@Immutable
data class SpaceUiState(
    val header: SpaceHeaderUiState? = null,
    val homeError: String? = null,
    val selectedSection: SpaceSection = SpaceSection.SUBMISSIONS,
    val orders: List<SpaceOrderOption> = emptyList(),
    val selectedOrder: String = "",
    val category: SpaceCategory = SpaceCategory.Videos,
    val collections: SpaceFeed<SpaceCategory.Collection> = SpaceFeed(),
    val collectionVideos: SpaceFeed<SpaceVideo> = SpaceFeed(),
    val collectionAscending: Boolean = false,
    private val correctedTotals: Map<String, Int> = emptyMap(),
    val opuses: SpaceFeed<SpaceOpus>? = null,
    val resumeAid: Long? = null,
    val preparingPlaylist: Boolean = false,
    val videos: SpaceFeed<SpaceVideo> = SpaceFeed(),
    // Keep the initial selection when submissions are sorted or replaced by another page.
    val homeVideos: List<SpaceVideo> = videos.items.take(4),
    val dynamics: SpaceFeed<DynamicItem>? = null,
    val actionMessage: String? = null
) {
    val showingDynamics: Boolean get() = selectedSection == SpaceSection.DYNAMIC

    val canResume: Boolean get() = selectedSection == SpaceSection.SUBMISSIONS && canResumeVideo

    internal val canResumeVideo: Boolean get() = category == SpaceCategory.Videos && resumeAid != null

    internal fun openSubmissions(target: SpaceCategory): SpaceUiState =
        copy(
            selectedSection = SpaceSection.SUBMISSIONS,
            category = target,
            collectionVideos = if (category == target) collectionVideos else SpaceFeed()
        )

    internal fun toggleCollectionOrder(): SpaceUiState {
        if (category !is SpaceCategory.Collection) return this
        val feed = collectionVideos
        // Only a complete snapshot can be reversed without fetching the other end of the list.
        val complete = !feed.hasMore && !feed.loading && feed.error == null && feed.items.size == videoCount
        return copy(
            collectionAscending = !collectionAscending,
            collectionVideos = if (complete) feed.copy(items = feed.items.reverseOrder()) else SpaceFeed(total = feed.total)
        )
    }

    // Only keep corrections for categories in this space. Switching tabs still releases the video list.
    internal fun withCollectionVideos(feed: SpaceFeed<SpaceVideo>): SpaceUiState {
        val collection = category as? SpaceCategory.Collection ?: return this
        val total = feed.total
        val updates = when {
            total == null || total == (correctedTotals[collection.key] ?: collection.total) -> correctedTotals
            total == collection.total -> correctedTotals - collection.key
            else -> correctedTotals + (collection.key to total)
        }
        return copy(collectionVideos = feed, correctedTotals = updates)
    }

    val activeVideos: SpaceFeed<SpaceVideo>
        get() = if (category is SpaceCategory.Collection) collectionVideos else videos

    val videoCount: Int? get() = if (selectedSection == SpaceSection.SUBMISSIONS) submissionVideoCount else null

    internal val submissionVideoCount: Int?
        get() {
            if (category == SpaceCategory.Opuses) return null
            val feed = activeVideos
            val total = if (category is SpaceCategory.Collection) {
                feed.total ?: correctedTotals[category.key] ?: category.total
            } else header?.profile?.videoCount
            return when {
                total != null -> maxOf(total, feed.items.size)
                category is SpaceCategory.Collection && feed.items.isEmpty() -> null
                feed.hasMore || feed.loading || feed.error != null -> null
                else -> feed.items.size
            }
        }

    val activeFeed: SpaceFeed<*>? get() = feedFor(selectedSection)

    internal fun feedFor(section: SpaceSection): SpaceFeed<*>? = when (section) {
        SpaceSection.HOME -> null
        SpaceSection.DYNAMIC -> dynamics
        SpaceSection.SUBMISSIONS -> if (category == SpaceCategory.Opuses) opuses else activeVideos
    }
}

@Immutable
data class SpaceHeaderUiState(
    val profile: SpaceProfile,
    val bannerUrl: String?,
    val isLogin: Boolean,
    val isSelf: Boolean,
    val nightBannerUrl: String? = null,
    val updatingRelation: Boolean = false
) {
    val canModify: Boolean get() = isLogin && !isSelf && profile.mid > 0 && !updatingRelation
}

@Immutable
data class SpaceFeed<T>(
    val items: List<T> = emptyList(),
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val total: Int? = null
) {
    val canAutoLoad: Boolean get() = hasMore && !loading && error == null
}

// Unwrap on the second toggle instead of copying every video or chaining reversed views.
private class ReversedVideos(val original: List<SpaceVideo>) : AbstractList<SpaceVideo>(), RandomAccess {
    override val size get() = original.size
    override fun get(index: Int) = original[lastIndex - index]
}

private fun List<SpaceVideo>.reverseOrder() = if (this is ReversedVideos) original else ReversedVideos(this)

// Home tabs define display order. The Web API may repeat the entire first page before adding tabs.
internal class SpaceCollectionPages {
    private val indices = mutableMapOf<String, Int>()
    private val webKeys = mutableSetOf<String>()
    private val items = mutableStateListOf<SpaceCategory.Collection>()

    fun reset() {
        indices.clear()
        webKeys.clear()
        items.clear()
    }

    fun seed(tabs: List<SpaceCategory.Collection>, profile: SpaceProfile): SpaceFeed<SpaceCategory.Collection> {
        tabs.forEachIndexed { index, tab -> indices[tab.key] = index }
        items.addAll(tabs)
        val incomplete = tabs.size < profile.seasonCount + profile.seriesCount || tabs.any { it.total == null }
        return SpaceFeed(items.toList(), hasMore = profile.mid > 0 && incomplete)
    }

    fun accept(page: List<SpaceCategory.Collection>, hasMore: Boolean): SpaceFeed<SpaceCategory.Collection> {
        var advanced = false
        for (tab in page) {
            if (!webKeys.add(tab.key)) continue
            advanced = true
            val index = indices[tab.key]
            if (index == null) {
                indices[tab.key] = items.size
                items.add(tab)
            } else if (items[index].total == null && tab.total != null) {
                items[index] = items[index].copy(total = tab.total)
            }
        }
        return SpaceFeed(items.toList(), hasMore = hasMore && advanced)
    }

    fun resolve(category: SpaceCategory): SpaceCategory = indices[category.key]?.let { items[it] } ?: category
}

// toList() exposes an immutable snapshot while appends share the unchanged pages.
internal class SpacePages<T, K>(private val key: (T) -> K) {
    private val seen = HashSet<K>()
    private val items = mutableStateListOf<T>()

    fun reset() {
        seen.clear()
        items.clear()
    }

    fun accept(page: List<T>, hasMore: Boolean, continueOnEmpty: Boolean = false): SpaceFeed<T> {
        val fresh = page.filterTo(ArrayList(page.size)) { seen.add(key(it)) }
        if (fresh.isNotEmpty()) items.addAll(fresh)
        return SpaceFeed(items = items.toList(), hasMore = hasMore && (fresh.isNotEmpty() || continueOnEmpty))
    }

    // 只在游标可推进时跨过空页或全重复页，连续三页无新增则交给用户手动继续。
    inline fun loadNext(fetch: () -> SpaceFeed<T>): SpaceFeed<T> {
        val start = items.size
        var attempts = 0
        while (true) {
            val result = fetch()
            if (!result.hasMore || result.items.size > start) return result
            if (++attempts == 3) return result.copy(error = "连续多页没有新动态，请重试")
        }
    }
}
