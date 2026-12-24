package com.dhs0319.bills.core.designsystem.component

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveMediaGridTest {
    @Test
    fun shortTabletPageLoadsMoreOnlyAfterMeasurement() {
        assertFalse(shouldPrefetchRows(0, 9, null, false, false, 4, 1))
        assertFalse(shouldPrefetchRows(10, 9, 9, false, false, 4, 1))
        assertTrue(shouldPrefetchRows(9, 9, 8, false, false, 4, 1))
        assertFalse(shouldPrefetchRows(9, 18, 8, false, false, 4, 1))
    }

    @Test
    fun visibleLastCardFillsPartialRowBeforeAnyScroll() {
        assertTrue(shouldPrefetchRows(10, 10, 9, true, false, 3, 1))
        assertTrue(shouldPrefetchRows(11, 11, 10, true, false, 3, 1))
        assertFalse(shouldPrefetchRows(10, 20, 9, true, false, 3, 1))
        assertFalse(shouldPrefetchRows(20, 20, 11, true, false, 3, 1))
    }

    @Test
    fun oneRowBufferStartsOnlyAfterScrolling() {
        assertFalse(shouldPrefetchRows(18, 18, 15, true, false, 4, 1))
        assertFalse(shouldPrefetchRows(9, 9, 7, true, false, 2, 1))
        assertFalse(shouldPrefetchRows(24, 24, 18, true, true, 4, 1))
        assertTrue(shouldPrefetchRows(24, 24, 19, true, true, 4, 1))
        assertTrue(shouldPrefetchRows(24, 24, 23, false, true, 4, 1))
    }
}
