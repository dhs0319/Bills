package com.dhs0319.bills.core.im

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

const val UNREAD_REFRESH_INTERVAL_MILLIS = 120_000L

// 进入前台立即刷新。请求期间的多次变更只补刷一次，随后从完成时重新计时。
suspend fun StateFlow<Long>.collectUnreadRefreshes(refresh: suspend () -> Unit) {
    while (true) {
        val version = value
        refresh()
        withTimeoutOrNull(UNREAD_REFRESH_INTERVAL_MILLIS) {
            first { it != version }
        }
    }
}
