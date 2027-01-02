package com.dhs0319.bills.feature.favorite.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.auth.accountScope
import com.dhs0319.bills.core.favorite.FavoriteRepository
import com.dhs0319.bills.core.favorite.FavoriteSearchPage
import com.dhs0319.bills.core.favorite.FavoriteSearchTarget
import com.dhs0319.bills.core.model.FavoriteContentItem
import com.dhs0319.bills.core.model.FavoriteFolder
import com.dhs0319.bills.feature.favorite.FavoritePages
import com.dhs0319.bills.feature.favorite.FavoriteTab
import com.dhs0319.bills.feature.favorite.navigation.FAVORITE_FOLDER_FID_ARG
import com.dhs0319.bills.feature.favorite.navigation.FAVORITE_SEARCH_TAB
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal data class FavoriteSearchState(
    val input: String = "",
    val query: String = "",
    val items: List<FavoriteContentItem> = emptyList(),
    val folders: List<FavoriteFolder> = emptyList(),
    val loading: Boolean = false,
    val hasMore: Boolean = false,
    val error: String? = null,
    val invalidated: Boolean = false
)

@HiltViewModel
internal class FavoriteSearchViewModel internal constructor(
    savedStateHandle: SavedStateHandle,
    sessions: Flow<Long>,
    mid: Long,
    private val search: suspend (FavoriteSearchTarget, String, Int) -> FavoriteSearchPage
) : ViewModel() {
    @Inject constructor(
        savedStateHandle: SavedStateHandle,
        auth: AuthRepository,
        repo: FavoriteRepository
    ) : this(savedStateHandle, auth.sessionMids, auth.currentMidFlow.value, repo::searchFavorites)

    val tab = FavoriteTab.entries.firstOrNull {
        it.name == savedStateHandle.get<String>(FAVORITE_SEARCH_TAB)
    } ?: FavoriteTab.CONTENT
    private val folderTarget = savedStateHandle.get<Long>(FAVORITE_FOLDER_FID_ARG)
        ?.takeIf { it > 0L }?.let { FavoriteSearchTarget(it, allFolders = false) }
    val inFolder = folderTarget != null
    private val state = MutableStateFlow(FavoriteSearchState())
    val uiState = state.asStateFlow()

    private var target = folderTarget
    private var folders: List<FavoriteFolder>? = null
    private val results = FavoritePages()
    private var nextPage = 1
    private var job: Job? = null
    private val owner = savedStateHandle.get<Long>("ownerMid")
        ?: mid.also { savedStateHandle["ownerMid"] = it }
    private val work = viewModelScope.accountScope(sessions, owner) {
        folders = null
        reset(FavoriteSearchState(invalidated = true))
    }

    fun updateInput(value: String) {
        if (!work.isActive) return
        val current = state.value
        if (current.query.isNotEmpty() && value.trim() != current.query) {
            reset(FavoriteSearchState(input = value))
        } else {
            state.value = current.copy(input = value)
        }
    }

    fun submit(foldersForSearch: suspend () -> List<FavoriteFolder>) {
        val current = state.value
        val query = current.input.trim()
        if (!work.isActive || query.isEmpty() || current.loading && query == current.query) return
        reset(FavoriteSearchState(input = current.input, query = query))
        load {
            if (target == null) {
                val latest = foldersForSearch()
                currentCoroutineContext().ensureActive()
                if (tab == FavoriteTab.FOLDER) {
                    folders = latest
                    state.update { it.copy(folders = latest.matching(query), loading = false) }
                    return@load
                }
                val id = latest.firstOrNull { it.fid > 0L }?.fid
                if (id == null) {
                    state.update { it.copy(loading = false) }
                    return@load
                }
                target = FavoriteSearchTarget(id, allFolders = true)
            }
            loadPage()
        }
    }

    fun syncFolders(latest: List<FavoriteFolder>) {
        if (!work.isActive || tab != FavoriteTab.FOLDER || folders === latest) return
        folders = latest
        val current = state.value
        if (current.query.isNotEmpty() && !current.loading) {
            state.value = current.copy(folders = latest.matching(current.query), error = null)
        }
    }

    private fun List<FavoriteFolder>.matching(query: String) =
        filter { it.title.contains(query, ignoreCase = true) }

    fun loadMore() {
        val current = state.value
        if (work.isActive && !current.loading && current.hasMore) load { loadPage() }
    }

    private fun reset(value: FavoriteSearchState) {
        job?.cancel()
        target = folderTarget
        nextPage = 1
        results.clear()
        state.value = value
    }

    private suspend fun loadPage() {
        val page = search(checkNotNull(target), state.value.query, nextPage)
        currentCoroutineContext().ensureActive()
        val added = results.accept(page.items)
        nextPage++
        state.update {
            it.copy(items = results.snapshot, loading = false, hasMore = page.hasMore && added)
        }
    }

    private fun load(request: suspend () -> Unit) {
        state.update { it.copy(loading = true, error = null) }
        job = work.launch {
            try {
                request()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                state.update {
                    it.copy(loading = false, error = e.message?.takeIf(String::isNotBlank) ?: "搜索收藏失败")
                }
            }
        }
    }
}
