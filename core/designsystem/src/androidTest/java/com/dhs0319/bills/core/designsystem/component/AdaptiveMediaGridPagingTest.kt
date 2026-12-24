package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AdaptiveMediaGridPagingTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun threeColumnsFillWithoutScrollingWhenOnlyTenthCardExtendsPastBottom() {
        var count by mutableIntStateOf(10)
        val requests = mutableListOf<Int>()
        lateinit var grid: LazyStaggeredGridState
        compose.setContent {
            grid = rememberLazyStaggeredGridState()
            AdaptiveMediaGrid(
                items = (0 until count).toList(),
                isRefreshing = false,
                isLoadingMore = false,
                onRefresh = {},
                onLoadMore = {
                    requests += count
                    // 模拟追加时只剩一张新卡片，下一页仍需自动触发。
                    count = if (count == 10) 11 else 20
                },
                modifier = Modifier.size(300.dp, 410.dp),
                state = grid,
                columns = 3,
                prefetchRows = 1,
                loadingContent = {}
            ) { index ->
                Box(Modifier.height(if (index == 2) 90.dp else 102.dp))
            }
        }
        compose.runOnIdle {
            assertEquals(listOf(10, 11), requests)
            assertFalse(grid.canScrollBackward)
            assertTrue(grid.canScrollForward)
            val layout = grid.layoutInfo
            val filledColumns = layout.visibleItemsInfo
                .filter { it.offset.y + it.size.height >= layout.viewportEndOffset }
                .map { it.offset.x }.distinct()
            assertEquals(3, filledColumns.size)
        }
    }
}
