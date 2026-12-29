package com.dhs0319.bills.core.history

import com.dhs0319.bills.core.model.WatchLaterPage

// 仅复用默认排序的「未看完」首屏，不保留追加页或跨账号共享数据。
internal class WatchLaterFirstPageCache(private val nowMillis: () -> Long) {
    private var version = 0L
    private var entry: Entry? = null

    private data class Entry(val mid: Long, val sessionKey: Any, val time: Long, val page: WatchLaterPage)

    @Synchronized
    fun get(mid: Long, sessionKey: Any): WatchLaterPage? {
        val cached = entry ?: return null
        if (cached.mid == mid && cached.sessionKey === sessionKey && nowMillis() - cached.time < 15_000L) return cached.page
        entry = null
        return null
    }

    // 刷新和增删都会使正在返回的旧请求失去写入资格。
    @Synchronized
    fun invalidate(): Long {
        entry = null
        return ++version
    }

    @Synchronized
    fun put(requestVersion: Long, mid: Long, sessionKey: Any, page: WatchLaterPage) {
        if (version == requestVersion && mid > 0L && page.items.isNotEmpty()) {
            entry = Entry(mid, sessionKey, nowMillis(), page)
        }
    }
}
