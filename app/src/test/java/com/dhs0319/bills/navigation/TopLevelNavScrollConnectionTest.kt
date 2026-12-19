package com.dhs0319.bills.navigation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopLevelNavScrollConnectionTest {
    private val nav = TopLevelNavScrollConnection(thresholdPx = 72f)

    private fun scroll(y: Float, x: Float = 0f, source: NestedScrollSource = NestedScrollSource.UserInput) {
        assertEquals(Offset.Zero, nav.onPreScroll(Offset(x, y), source))
    }

    @Test fun onlyVerticalUserInputCountsTowardsVisibility() {
        scroll(-50f)
        scroll(-80f, x = 120f)
        scroll(-80f, source = NestedScrollSource.SideEffect)
        assertFalse(nav.hidden)
        scroll(-22f)
        assertTrue(nav.hidden)
        scroll(72f)
        assertFalse(nav.hidden)
    }

    @Test fun returningRestoresVisibilityWithoutContinuingAPartialScroll() {
        scroll(-72f)
        scroll(50f)
        val restored = TopLevelNavScrollConnection(72f, initiallyHidden = nav.hidden)
        restored.onPreScroll(Offset(0f, 22f), NestedScrollSource.UserInput)
        assertTrue(restored.hidden)
        restored.onPreScroll(Offset(0f, 50f), NestedScrollSource.UserInput)
        assertFalse(restored.hidden)
    }

    @Test fun reversingDirectionRestartsTheThreshold() {
        scroll(-71f)
        scroll(1f)
        scroll(-1f)
        assertFalse(nav.hidden)
        scroll(-71f)
        assertTrue(nav.hidden)
        scroll(71f)
        scroll(-1f)
        scroll(1f)
        assertTrue(nav.hidden)
        scroll(71f)
        assertFalse(nav.hidden)
    }
}
