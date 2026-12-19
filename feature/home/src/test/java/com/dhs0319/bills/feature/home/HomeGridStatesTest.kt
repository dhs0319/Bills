package com.dhs0319.bills.feature.home

import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class HomeGridStatesTest {
    private val scope = SaverScope { true }

    @Test fun repeatedReturnsPreserveUnvisitedTabsAndReuseTheActiveGrid() {
        val popular = with(LazyStaggeredGridState.Saver) { scope.save(LazyStaggeredGridState(19, 54)) }
        val grids = HomeGridStates(listOf(null, popular))
        assertSame(grids[2], grids[2])
        val saved = with(HomeGridStates.saver) { checkNotNull(scope.save(grids)) }
        assertNull(saved[0])
        assertSame(popular, saved[1])
        val restored = checkNotNull(HomeGridStates.saver.restore(saved))
        assertEquals(19, restored[1].firstVisibleItemIndex)
        assertEquals(54, restored[1].firstVisibleItemScrollOffset)
        assertEquals(0, restored[2].firstVisibleItemIndex)
    }
}
