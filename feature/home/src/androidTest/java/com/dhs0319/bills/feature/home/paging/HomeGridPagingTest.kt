package com.dhs0319.bills.feature.home.paging

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.theme.AnimationSpeed
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.designsystem.theme.ThemeConfig
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HomeGridPagingTest {
    @get:Rule val compose = createComposeRule()

    private val active = mutableStateOf(true)
    private val calls = mutableListOf<Int>()
    private lateinit var grid: LazyStaggeredGridState

    // 固定视口能看到五行。让真实分页器和网格共同判断是否需要下一页。
    private fun showGrid(columns: Int, pageSize: Int, header: Boolean = false) {
        compose.setContent {
            BiliTheme(ThemeConfig()) {
                val scope = rememberCoroutineScope()
                val pager = remember {
                    HomePager<Int, Int>(scope, { 0 }, { it }, { page ->
                        calls += page
                        HomePage(List(pageSize) { page * pageSize + it }, (page + 1).takeIf { page < 5 })
                    })
                }
                LaunchedEffect(pager) { pager.activate(0) }
                grid = rememberLazyStaggeredGridState()
                Box(Modifier.requiredSize(320.dp, 500.dp)) {
                    HomeMediaGrid(
                        paging = pager.state.collectAsState().value,
                        isActive = active.value,
                        gridState = grid,
                        columns = columns,
                        onRefresh = { pager.refresh() },
                        onLoadMore = pager::loadMore,
                        onRetryLoadMore = pager::retryLoadMore,
                        key = { _, item -> item },
                        headerContent = if (header) {
                            { Spacer(Modifier.height(100.dp)) }
                        } else null
                    ) {
                        Spacer(Modifier.height(100.dp))
                    }
                }
            }
        }
    }

    private fun assertPages(vararg pages: Int) {
        compose.runOnIdle { assertEquals(pages.toList(), calls) }
    }

    @Test fun popularOnlyFillsTheVisibleColumns() {
        showGrid(columns = 2, pageSize = 9)
        assertPages(0, 1)
        compose.runOnIdle { grid.requestScrollToItem(6) }
        assertPages(0, 1, 2)
    }

    @Test fun phoneDoesNotFetchAnExtraScreenOfPopularVideos() {
        showGrid(columns = 1, pageSize = 9)
        assertPages(0)
    }

    @Test fun fullSpanLiveHeaderConsumesARow() {
        showGrid(columns = 3, pageSize = 15, header = true)
        assertPages(0)
    }

    @Test fun inactiveGridWaitsBeforeFillingTheLastVisibleRow() {
        active.value = false
        showGrid(columns = 3, pageSize = 15)
        assertPages(0)
        compose.runOnIdle { active.value = true }
        assertPages(0, 1)
    }

    @Test fun filteredArticlePageCanStopBelowTwenty() {
        showGrid(columns = 3, pageSize = 18)
        assertPages(0)
    }

    @Test fun coversOnlyOverrideTheLoaderWhenAnimationsAreOff() {
        val speed = mutableStateOf(AnimationSpeed.OFF)
        var crossfade: Boolean? = true
        compose.setContent {
            BiliTheme(ThemeConfig(animationSpeed = speed.value)) {
                crossfade = homeCoverCrossfade()
            }
        }
        compose.runOnIdle {
            assertEquals(false, crossfade)
            speed.value = AnimationSpeed.NORMAL
        }
        compose.runOnIdle { assertEquals(null, crossfade) }
    }
}
