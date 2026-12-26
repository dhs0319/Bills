package com.dhs0319.bills.feature.im.likes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.im.ImRepository
import com.dhs0319.bills.core.model.im.ReceivedLikeItem
import com.dhs0319.bills.feature.im.feed.NotificationPages
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ReceivedLikesViewModel @Inject constructor(
    imRepo: ImRepository,
    authRepo: AuthRepository
) : ViewModel() {
    private val pages = NotificationPages(viewModelScope, authRepo.sessionMids, ReceivedLikeItem::key) { _, cursor ->
        imRepo.fetchReceivedLikes(cursor)
    }
    val uiState = pages.uiState

    fun refresh() = pages.refresh()

    fun loadMore() = pages.loadMore()
}
