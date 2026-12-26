package com.dhs0319.bills.core.history

import com.dhs0319.bills.core.model.WatchLaterCursor
import com.dhs0319.bills.core.model.WatchLaterItem
import com.dhs0319.bills.core.model.WatchLaterPage
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class WatchLaterFirstPageCacheTest {
    private val session = Any()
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
        cache.put(cache.invalidate(), 1, session, page)
        now = 14_999
        assertSame(page, cache.get(1, session))
        now++
        assertNull(cache.get(1, session))
        cache.put(cache.invalidate(), 1, session, page)
        assertNull(cache.get(2, session))
        assertNull(cache.get(1, session))
    }

    @Test
    fun sameMidWithNewSessionCannotReadPreviousPage() {
        cache.put(cache.invalidate(), 1, session, page)
        assertNull(cache.get(1, Any()))
    }

    @Test
    fun invalidationRejectsLateResultsAndDoesNotCacheEmptyPages() {
        val old = cache.invalidate()
        val latest = cache.invalidate()
        cache.put(latest, 1, session, page)
        cache.put(old, 1, session, page.copy(hasMore = false))
        assertSame(page, cache.get(1, session))
        cache.invalidate()
        cache.put(latest, 1, session, page)
        assertNull(cache.get(1, session))
        cache.put(cache.invalidate(), 1, session, page.copy(items = emptyList()))
        assertNull(cache.get(1, session))
    }
}
