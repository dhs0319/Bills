package com.dhs0319.bills.feature.dynamic.feed

import android.content.res.Configuration
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.model.DynamicBody
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.DynamicUpItem
import com.dhs0319.bills.core.model.DynamicUpList
import com.dhs0319.bills.feature.dynamic.DynamicUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DynamicFeedTest {
    @get:Rule val compose = createComposeRule()

    private val grid = LazyStaggeredGridState()
    private val width = mutableStateOf(800.dp)
    private val posts = List(4) { i ->
        DynamicItem(
            id = "$i", type = "text", author = null, publishedText = "时间$i",
            body = DynamicBody.Text(if (i == 1) "一\n二\n三\n四" else "短动态$i"),
            stats = null, desc = null, title = null, cover = null, badge = null,
            videoTarget = null, liveRoute = null, spaceRoute = null,
            trackId = null, reportFlowData = null, canOpen = false
        )
    }

    private val feed = mutableStateOf(
        DynamicUiState(
            currentMid = 1,
            upList = DynamicUpList("最常访问", listOf(DynamicUpItem(2, "作者", null, false, null))),
            items = posts, hasMore = true, loadMoreError = "加载失败"
        )
    )

    private fun show(tablet: Boolean = true, retry: () -> Unit = {}) {
        compose.setContent {
            val config = Configuration(LocalConfiguration.current).apply {
                smallestScreenWidthDp = if (tablet) 720 else 400
                orientation = if (tablet) Configuration.ORIENTATION_PORTRAIT else Configuration.ORIENTATION_LANDSCAPE
            }
            val size = LocalWindowInfo.current.containerSize
            // 让 640dp 正好对应整数像素，避免不同模拟器的取整误差影响临界宽度。
            val density = minOf(size.width / 900f, size.height / 820f)
            CompositionLocalProvider(
                LocalConfiguration provides config,
                LocalDensity provides Density((density * 16).toInt().coerceAtLeast(1) / 16f)
            ) {
                BiliTheme {
                    DynamicFeed(
                        state = feed.value, gridState = grid,
                        onRetryRefresh = {}, onLoadMore = retry,
                        onOpenVideo = {}, onOpenSpace = {}, onVisitUp = {}, onOpenLive = {},
                        onOpenDynamic = {}, onAddToWatchLater = {}, onUnfollow = {},
                        modifier = Modifier.width(width.value)
                    )
                }
            }
        }
    }

    @Test fun tabletUsesShorterColumnAndSpansHeaderAndRetry() {
        var retries = 0
        show { retries++ }
        compose.runOnIdle {
            val items = grid.layoutInfo.visibleItemsInfo
            val first = items[1]
            val second = items[2]
            assertEquals(first.offset.y, second.offset.y)
            assertTrue(first.offset.x + first.size.width < second.offset.x)
            assertEquals(first.offset.x, items[3].offset.x)
            assertTrue(items[3].offset.y < items[4].offset.y)
            assertEquals(second.offset.x + second.size.width - first.offset.x, items.first().size.width)
            assertEquals(items.first().size.width, items.last().size.width)
        }
        compose.onNodeWithText("点击重试加载更多").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test fun shortPagesPrefetchOnceAndStopOnErrorOrEnd() {
        var requests = 0
        feed.value = feed.value.copy(items = posts.take(1), loadMoreError = null)
        show { requests++ }
        compose.runOnIdle {
            assertEquals(1, requests)
            feed.value = feed.value.copy(items = posts.take(2))
        }
        compose.runOnIdle {
            assertEquals(2, requests)
            feed.value = feed.value.copy(loadMoreError = "加载失败")
        }
        compose.runOnIdle {
            assertEquals(2, requests)
            feed.value = feed.value.copy(hasMore = false, loadMoreError = null)
        }
        compose.runOnIdle { assertEquals(2, requests) }
    }

    @Test fun landscapeSwitchesColumnsAtAvailableWidth() {
        width.value = 640.dp
        show(tablet = false)
        compose.runOnIdle {
            val items = grid.layoutInfo.visibleItemsInfo
            assertEquals(items[1].offset.y, items[2].offset.y)
            width.value = 480.dp
        }
        compose.runOnIdle {
            val items = grid.layoutInfo.visibleItemsInfo
            assertEquals(items[1].offset.x, items[2].offset.x)
            assertTrue(items[1].offset.y < items[2].offset.y)
        }
    }
}
