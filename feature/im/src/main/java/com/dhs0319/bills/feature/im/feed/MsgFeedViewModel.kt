package com.dhs0319.bills.feature.im.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.im.ImRepository
import com.dhs0319.bills.core.model.MsgFeedFilter
import com.dhs0319.bills.core.model.im.MsgFeedItem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class MsgFeedViewModel @Inject constructor(
    imRepo: ImRepository,
    authRepo: AuthRepository
) : ViewModel() {
    private val pages = NotificationPages(viewModelScope, authRepo.sessionMids, MsgFeedItem::key) { filter, cursor ->
        imRepo.fetchMsgFeedList(filter, cursor)
    }
    val uiState = pages.uiState

    fun changeFilter(filter: MsgFeedFilter) = pages.changeFilter(filter)

    fun refresh() = pages.refresh()

    fun loadMore() = pages.loadMore()
}
