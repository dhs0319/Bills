package com.dhs0319.bills.feature.home.listen

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.common.AuthProvider
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.listen.ListenRepository
import com.dhs0319.bills.core.model.listen.ListenItem
import com.dhs0319.bills.core.model.listen.ListenRcmdResult
import com.dhs0319.bills.feature.home.paging.HomePage
import com.dhs0319.bills.feature.home.paging.HomePager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

@HiltViewModel
class ListenHomeViewModel internal constructor(
    sessionMids: Flow<Long>,
    isHd: () -> Boolean,
    fetch: suspend (String, Boolean) -> ListenRcmdResult
) : ViewModel() {
    @Inject constructor(
        repo: ListenRepository,
        auth: AuthRepository,
        provider: AuthProvider
    ) : this(auth.sessionMids, { provider.session.isHd }, repo::fetchRcmdPlaylist)

    // batch 只区分本地无游标批次，不作为服务端分页参数。
    private data class PlaylistKey(val token: String = "", val batch: Int = 0)

    private val pager = HomePager<ListenItem, PlaylistKey>(
        scope = viewModelScope,
        initialKey = { PlaylistKey() },
        itemKey = { it.identityKey },
        loadPage = { key ->
            val first = key.token.isEmpty() && key.batch == 0
            val result = fetch(key.token, first)
            val token = result.nextPageToken
            val next = when {
                token != null -> PlaylistKey(token = token)
                key.token.isEmpty() && result.items.isNotEmpty() && isHd() -> PlaylistKey(batch = key.batch + 1)
                else -> null
            }
            Logger.d("ListenHomeVM") {
                "FM first=$first batch=${key.batch} raw=${result.items.size} cursor=${result.nextPageToken != null}"
            }
            HomePage(result.items, next)
        },
        onError = { Logger.e("ListenHomeVM", it) { "加载 FM 推荐失败" } },
        batchSize = 1
    )
    val uiState = pager.state
    var sessionGeneration by mutableIntStateOf(0)
        private set

    init {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            sessionMids.drop(1).collect {
                pager.reset()
                sessionGeneration++
            }
        }
    }

    fun activate(refreshRequest: Int): Boolean {
        val resetScroll = sessionGeneration > 0 && !uiState.value.hasLoaded
        return pager.activate(refreshRequest) || resetScroll
    }
    fun refresh() = pager.refresh()
    fun loadMore() = pager.loadMore()
    fun retryLoadMore() = pager.retryLoadMore()
}
