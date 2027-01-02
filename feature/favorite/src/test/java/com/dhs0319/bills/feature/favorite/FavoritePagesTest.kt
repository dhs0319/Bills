package com.dhs0319.bills.feature.favorite

import com.dhs0319.bills.core.model.FavoriteContentCursor
import com.dhs0319.bills.core.model.FavoriteContentItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritePagesTest {
    private val pages = FavoritePages()

    @Test
    fun appendOnlyAddsNewIdentitiesAndPreservesOldSnapshots() {
        val first = listOf(item(1), item(2))
        assertTrue(pages.accept(first + item(1)))
        val snapshot = pages.snapshot
        val otherType = item(2, type = 302)
        assertTrue(pages.accept(listOf(item(2), otherType, item(3))))
        assertEquals(first, snapshot)
        assertEquals(first + otherType + item(3), pages.snapshot)
        val all = pages.snapshot
        assertFalse(pages.accept(first))
        assertFalse(pages.accept(emptyList()))
        assertSame(all, pages.snapshot)
    }

    @Test
    fun filteringKeepsNewItemsOnBothSidesOfDuplicatesAndRemovals() {
        pages.accept(listOf(item(1)))
        pages.remove(item(4).key)
        assertTrue(pages.accept(listOf(item(2), item(1), item(3), item(4), item(3), item(5))))
        assertEquals(listOf(item(1), item(2), item(3), item(5)), pages.snapshot)
    }

    @Test
    fun removalSurvivesLatePagesAndRefreshInFlight() {
        val first = listOf(item(1), item(2))
        pages.accept(first)
        val old = pages.snapshot
        pages.beginRefresh()
        assertSame(old, pages.snapshot)
        assertTrue(pages.remove(item(1).key))
        assertFalse(pages.remove(item(1).key))
        assertTrue(pages.accept(first, reset = true))
        assertFalse(pages.accept(listOf(item(1))))
        assertEquals(listOf(item(2)), pages.snapshot)
        assertEquals(first, old)
        pages.beginRefresh()
        assertTrue(pages.accept(first, reset = true))
        assertEquals(first, pages.snapshot)
    }

    @Test
    fun accountResetDropsItemsAndRemovalHistory() {
        pages.accept(listOf(item(1), item(2)))
        pages.remove(item(1).key)
        pages.clear()
        assertTrue(pages.snapshot.isEmpty())
        assertFalse(pages.hasRemovals)
        assertTrue(pages.accept(listOf(item(1), item(2))))
        assertEquals(2, pages.snapshot.size)
    }

    @Test
    fun cursorChecksAllFieldsAndRejectsMissingOrRepeatedValues() {
        val cursor = FavoriteContentCursor(100, 2, 300)
        assertTrue(FavoriteContentCursor().canAdvanceTo(cursor))
        assertTrue(cursor.canAdvanceTo(cursor.copy(startOid = 101)))
        assertTrue(cursor.canAdvanceTo(cursor.copy(startOtype = 302)))
        assertTrue(cursor.canAdvanceTo(cursor.copy(startScore = 301)))
        assertFalse(cursor.canAdvanceTo(cursor))
        assertFalse(cursor.canAdvanceTo(FavoriteContentCursor()))
    }

    private fun item(id: Long, type: Int = 2) = FavoriteContentItem(
        key = "$type:$id", oid = id, otype = type, title = "内容$id", cover = null,
        ownerName = null, viewText = null, danmakuText = null, playbackDesc = null,
        typeDesc = null, isInvalid = false, target = null
    )
}
