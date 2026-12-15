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
    val opuses: SpaceFeed<SpaceOpus>? = null,
    val videos: SpaceFeed<SpaceVideo> = SpaceFeed(),
    // Keep the initial selection when submissions are sorted or replaced by another page.
    val homeVideos: List<SpaceVideo> = videos.items.take(4),
    val dynamics: SpaceFeed<DynamicItem>? = null,
    val actionMessage: String? = null
) {
    val showingDynamics: Boolean get() = selectedSection == SpaceSection.DYNAMIC

    internal fun openSubmissions(target: SpaceCategory): SpaceUiState =
        copy(
            selectedSection = SpaceSection.SUBMISSIONS,
            category = target,
            collectionVideos = if (category == target) collectionVideos else SpaceFeed()
        )

    val activeVideos: SpaceFeed<SpaceVideo>
        get() = if (category is SpaceCategory.Collection) collectionVideos else videos
    val activeFeed: SpaceFeed<*>?
        get() = when {
            selectedSection == SpaceSection.HOME -> null
            showingDynamics -> dynamics
            category == SpaceCategory.Opuses -> opuses
            else -> activeVideos
        }

    val feedLabel: String
        get() = when {
            showingDynamics -> "动态"
            category == SpaceCategory.Opuses -> "图文"
            else -> "视频"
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
    val error: String? = null
) {
    val canAutoLoad: Boolean get() = hasMore && !loading && error == null
}

// toList() exposes an immutable snapshot while appends share the unchanged pages.
internal class SpacePages<T, K>(private val key: (T) -> K) {
    private val seen = HashSet<K>()
    private val items = mutableStateListOf<T>()

    fun reset() {
        seen.clear()
        items.clear()
    }

    fun accept(page: List<T>, hasMore: Boolean): SpaceFeed<T> {
        val fresh = page.filter { seen.add(key(it)) }
        if (fresh.isNotEmpty()) items.addAll(fresh)
        return SpaceFeed(items = items.toList(), hasMore = hasMore && fresh.isNotEmpty())
    }
}
