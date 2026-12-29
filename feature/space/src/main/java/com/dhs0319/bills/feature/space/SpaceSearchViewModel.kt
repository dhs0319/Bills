package com.dhs0319.bills.feature.space

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.Immutable
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.auth.AuthStore
import com.dhs0319.bills.core.dynamic.DynamicRepository
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.SpaceListPage
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.space.SpaceRepository
import com.dhs0319.bills.feature.space.navigation.SPACE_MID_ARG
import com.dhs0319.bills.feature.space.navigation.SPACE_NAME_ARG
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class SpaceSearchTab(val label: String) {
    VIDEOS("投稿"), DYNAMICS("动态")
}

@Immutable
internal data class SpaceSearchState(
    val query: String = "",
    val videos: SpaceFeed<SpaceVideo>? = null,
    val dynamics: SpaceFeed<DynamicItem>? = null
) {
    fun feed(tab: SpaceSearchTab) = when (tab) {
        SpaceSearchTab.VIDEOS -> videos
        SpaceSearchTab.DYNAMICS -> dynamics
    }
}

@HiltViewModel
internal class SpaceSearchViewModel internal constructor(
    private val saved: SavedStateHandle,
    private val viewer: () -> Long,
    searchVideos: suspend (Long, String, Int) -> SpaceListPage<SpaceVideo>,
    searchDynamics: suspend (Long, String, Int) -> SpaceListPage<DynamicItem>,
    private val sessionMids: Flow<Long>? = null
) : ViewModel() {
    @Inject constructor(
        saved: SavedStateHandle,
        auth: AuthStore,
        authRepository: AuthRepository,
        space: SpaceRepository,
        dynamic: DynamicRepository
    ) : this(saved, { auth.mid }, space::searchArchive, dynamic::searchSpace, authRepository.sessionMids)

    val host = SpaceRoute(saved[SPACE_MID_ARG] ?: 0L, saved[SPACE_NAME_ARG])
    private val state = MutableStateFlow(SpaceSearchState(query = saved["query"] ?: ""))
    val uiState = state.asStateFlow()
    private var account = viewer()
    private var accountGeneration = 0L
    private val videos = Results(SpaceSearchTab.VIDEOS, SpacePages<SpaceVideo, Long> { it.aid }, searchVideos) { feed ->
        state.update { it.copy(videos = feed) }
    }
    private val dynamics = Results(SpaceSearchTab.DYNAMICS, SpacePages<DynamicItem, String> { it.id }, searchDynamics) { feed ->
        state.update { it.copy(dynamics = feed) }
    }

    init {
        sessionMids?.let { sessions ->
            viewModelScope.launch {
                var initialized = false
                sessions.collect { mid ->
                    if (!initialized) {
                        initialized = true
                        account = mid
                        return@collect
                    }
                    accountGeneration++
                    account = mid
                    videos.reset()
                    dynamics.reset()
                    state.update { SpaceSearchState(query = it.query) }
                }
            }
        }
    }

    fun submit(input: String, tab: SpaceSearchTab) {
        val query = input.trim()
        videos.reset()
        dynamics.reset()
        account = viewer()
        saved["query"] = query
        state.value = SpaceSearchState(query)
        ensureLoaded(tab)
    }

    fun ensureLoaded(tab: SpaceSearchTab) {
        if (account != viewer()) return submit(state.value.query, tab)
        if (state.value.feed(tab) == null) load(tab)
    }

    fun load(tab: SpaceSearchTab) {
        val current = state.value
        if (current.query.isBlank()) return
        if (account != viewer()) return submit(current.query, tab)
        when (tab) {
            SpaceSearchTab.VIDEOS -> videos.load(current.query, current.videos)
            SpaceSearchTab.DYNAMICS -> dynamics.load(current.query, current.dynamics)
        }
    }

    private inner class Results<T, K>(
        val tab: SpaceSearchTab,
        val pages: SpacePages<T, K>,
        val search: suspend (Long, String, Int) -> SpaceListPage<T>,
        val publish: (SpaceFeed<T>) -> Unit
    ) {
        private var nextPage = 1
        private var job: Job? = null

        fun reset() {
            job?.cancel()
            job = null
            nextPage = 1
            pages.reset()
        }

        fun load(query: String, previous: SpaceFeed<T>?) {
            if (job?.isActive == true ||
                previous?.loading == true ||
                (previous != null && !previous.canAutoLoad && previous.error == null)
            ) return
            val feed = previous ?: SpaceFeed()
            val generation = accountGeneration
            publish(feed.copy(loading = true, error = null))
            job = viewModelScope.launch {
                val result = try {
                    pages.loadNext {
                        val page = search(host.mid, query, nextPage)
                        currentCoroutineContext().ensureActive()
                        if (generation != accountGeneration || account != viewer()) return@launch
                        nextPage++
                        pages.accept(page.items, page.hasMore, continueOnEmpty = tab == SpaceSearchTab.DYNAMICS)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    if (generation == accountGeneration && account == viewer()) {
                        publish(feed.copy(error = "搜索${tab.label}失败，请重试"))
                    }
                    return@launch
                }
                if (generation != accountGeneration || account != viewer()) return@launch
                publish(result)
            }
        }
    }
}
