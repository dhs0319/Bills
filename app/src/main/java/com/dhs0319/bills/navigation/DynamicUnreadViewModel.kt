package com.dhs0319.bills.navigation

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.dynamic.DynamicRepository
import com.dhs0319.bills.core.model.ImUnreadBadge
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@HiltViewModel
class DynamicUnreadViewModel @Inject constructor(
    private val authRepo: AuthRepository,
    private val dynamicRepo: DynamicRepository
) : ViewModel() {
    private val isActive = MutableStateFlow(false)
    private val _badge = MutableStateFlow<ImUnreadBadge>(ImUnreadBadge.None)
    val badge = _badge.asStateFlow()
    private var latestUnread: ImUnreadBadge = ImUnreadBadge.None
    private var isBadgeDismissed = false

    init {
        viewModelScope.launch {
            authRepo.currentMidFlow.collectLatest account@{ mid ->
                latestUnread = ImUnreadBadge.None
                isBadgeDismissed = false
                _badge.value = ImUnreadBadge.None
                if (mid <= 0L) return@account

                // Keep the next eligible request time across stops and starts of the main screen.
                var nextRefreshAt = 0L
                isActive.collectLatest polling@{ active ->
                    if (!active) return@polling
                    delay((nextRefreshAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                    while (canRefresh(mid)) {
                        nextRefreshAt = SystemClock.elapsedRealtime() + MIN_REFRESH_INTERVAL_MILLIS
                        refresh(mid)
                        delay(REFRESH_INTERVAL_MILLIS)
                    }
                }
            }
        }
    }

    fun setActive(active: Boolean) {
        isActive.value = active
    }

    fun dismissBadge() {
        if (_badge.value != ImUnreadBadge.None) {
            isBadgeDismissed = true
            _badge.value = ImUnreadBadge.None
        }
    }

    private fun canRefresh(mid: Long): Boolean =
        isActive.value && authRepo.currentMidFlow.value == mid

    private suspend fun refresh(mid: Long) {
        try {
            val unread = dynamicRepo.fetchUnreadBadge()
            if (!canRefresh(mid)) return

            val previousUnread = latestUnread
            val hasNewUnread = when {
                previousUnread is ImUnreadBadge.Count && unread is ImUnreadBadge.Count ->
                    unread.count > previousUnread.count
                else -> unread != previousUnread
            }
            // The same indicator stays dismissed after the dynamic tab was opened.
            if (unread == ImUnreadBadge.None || hasNewUnread) isBadgeDismissed = false
            latestUnread = unread
            _badge.value = if (isBadgeDismissed) ImUnreadBadge.None else unread
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Logger.e("DynamicUnreadViewModel", error) { "刷新动态未读数失败" }
        }
    }

    private companion object {
        const val MIN_REFRESH_INTERVAL_MILLIS = 10_000L
        const val REFRESH_INTERVAL_MILLIS = 120_000L
    }
}
