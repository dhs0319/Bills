package com.dhs0319.bills.core.history

import com.dhs0319.bills.core.model.WatchLaterCursor
import com.dhs0319.bills.core.model.WatchLaterItem
import com.dhs0319.bills.core.model.WatchLaterPage
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class WatchLaterFirstPageCacheTest {
    private var now = 0L
    private val cache = WatchLaterFirstPageCache { now }
    private val item = WatchLaterItem(
        key = "1", aid = 1L, cardType = WatchLaterItem.CARD_TYPE_VIDEO, title = "视频",
        cover = null, ownerName = null, viewText = null, danmakuText = null, durationSec = 60,
        progressSec = 0, addedAtSec = 1, badge = null, target = null
    )
    private val page = WatchLaterPage(listOf(item), WatchLaterCursor("next"), true)

    @Test
    fun readsDoNotExtendExpiryAndAccountChangesDropThePage() {
        cache.put(cache.invalidate(), 1, page)
        now = 14_999
        assertSame(page, cache.get(1))
        now++
        assertNull(cache.get(1))
        cache.put(cache.invalidate(), 1, page)
        assertNull(cache.get(2))
        assertNull(cache.get(1))
    }

    @Test
    fun invalidationRejectsLateResultsAndDoesNotCacheEmptyPages() {
        val old = cache.invalidate()
        val latest = cache.invalidate()
        cache.put(latest, 1, page)
        cache.put(old, 1, page.copy(hasMore = false))
        assertSame(page, cache.get(1))
        cache.invalidate()
        cache.put(latest, 1, page)
        assertNull(cache.get(1))
        cache.put(cache.invalidate(), 1, page.copy(items = emptyList()))
        assertNull(cache.get(1))
    }
}
