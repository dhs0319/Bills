package com.dhs0319.bills.feature.home.video

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.designsystem.theme.ThemeConfig
import com.dhs0319.bills.core.designsystem.theme.ThemeMode
import com.dhs0319.bills.core.model.FeedDislikeContext
import com.dhs0319.bills.core.model.FeedItem
import com.dhs0319.bills.core.model.ThreePointItem
import com.dhs0319.bills.core.model.ThreePointReason
import com.dhs0319.bills.core.model.ThreePointReasonKind
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.home.paging.HomePagingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FeedActionDialogTest {
    @get:Rule val compose = createComposeRule()

    private val reasons = listOf("UP主:盗月社研究所", "此类内容过多", "推荐过", "这个内容").mapIndexed { i, name ->
        ThreePointReason(i + 1, name, "", null, ThreePointReasonKind.DISLIKE)
    }
    private val video = FeedItem(
        "av", "av", "42", "去海边赶集，尝一尝当地人最爱的早餐", "", null, null, null, 1,
        VideoTarget.Ugc(42, 0), null, "作者", "纪录片热门榜NO.1", listOf(ThreePointItem("我不想看", reasons)),
        FeedDislikeContext("42", "av", null, null, null, null, null)
    )

    private val singleVideo = HomePagingState(items = listOf(video), hasLoaded = true, hasMore = false)

    @Composable
    private fun TestFeed(
        dislikedReasons: Map<String, String>,
        generation: Int = 0,
        onAdd: (Long) -> Unit = {},
        paging: HomePagingState<FeedItem> = singleVideo,
        gridState: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
        refreshRequest: Int = 0,
        onActivate: (Int) -> Unit = {},
        onRefresh: () -> Unit = {},
        onRetryLoadMore: () -> Unit = {},
        onDislike: (FeedItem, ThreePointReason?) -> Unit
    ) {
        Box(Modifier.systemBarsPadding()) {
            HomeVideoPage(
                paging = paging, feedGeneration = generation, isActive = true, onActivate = onActivate,
                onRetryLoadMore = onRetryLoadMore, toastMessage = "", dislikedReasons = dislikedReasons,
                refreshRequest = refreshRequest, onRefresh = onRefresh, onLoadMore = {}, onOpenVideo = { error("不应打开视频") },
                onOpenLive = {}, onOpenDynamic = {}, onToastShown = {},
                onAddToWatchLater = onAdd, onDislike = onDislike, gridState = gridState
            )
        }
    }

    @Test fun largeFontKeepsTwoTitleLinesAndTruncatesLongCoverLabel() {
        val title = video.title.repeat(4)
        val reason = "纪录片热门榜".repeat(6)
        val paging = singleVideo.copy(items = listOf(video.copy(title = title, recommendationReason = reason)))
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = ThemeMode.DARK, fontScale = 1.6f)) {
                TestFeed(emptyMap(), paging = paging) { _, _ -> }
            }
        }
        fun layout(text: String): TextLayoutResult {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(text, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            return layouts.single()
        }
        assertEquals(2, layout(title).lineCount)
        val label = layout(reason)
        assertEquals(1, label.lineCount)
        assertTrue(label.isLineEllipsized(0))
    }

    @Test fun recommendationLabelsAndStatusCardsKeepRowsAligned() {
        val short = video.copy(param = "1", title = "短标题", ownerName = "短标题作者", recommendationReason = null)
        val long = video.copy(title = video.title.repeat(3), recommendationReason = "已关注")
        val dynamic = video.copy(
            param = "2", cardGoto = "dynamic", goto = "dynamic", target = null,
            ownerName = null, feedbackGroups = emptyList(), recommendationReason = "竖屏"
        )
        val grid = LazyStaggeredGridState()
        val hidden = mutableStateOf(false)
        val paging = singleVideo.copy(items = listOf(short, long, dynamic), refreshBoundaryIndex = 2)
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = ThemeMode.LIGHT)) {
                TestFeed(
                    dislikedReasons = if (hidden.value) mapOf(short.actionKey to "原因".repeat(20)) else emptyMap(),
                    paging = paging,
                    gridState = grid
                ) { _, _ -> }
            }
        }
        fun top(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(top("已关注") < top(long.title))
        assertEquals(top(short.title), top(long.title))
        assertEquals(top("短标题作者"), top("作者"))
        fun positions() = compose.runOnIdle {
            val cards = grid.layoutInfo.visibleItemsInfo.filter { it.index < 4 }
            assertEquals(4, cards.size)
            assertEquals(1, cards.map { it.size.height }.distinct().size)
            cards.map { it.offset }
        }
        val before = positions()
        compose.runOnIdle { hidden.value = true }
        compose.onNodeWithText("撤回").assertIsDisplayed()
        assertEquals(before, positions())
    }

    @Test fun prependShowsNewFirstCardOnFirstLayout() = checkPrepend(0)

    @Test fun prependWhileFirstRowIsPartiallyVisibleResetsOffset() = checkPrepend(75)

    private fun checkPrepend(offset: Int) {
        val grid = LazyStaggeredGridState(0, offset)
        val old = List(40) { video.copy(param = it.toString()) }
        val added = List(20) { video.copy(param = "new$it") }
        val paging = mutableStateOf(singleVideo.copy(items = old, hasMore = true))
        val layouts = mutableListOf<Pair<Any, Int>>()
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = ThemeMode.LIGHT)) {
                // 模拟分页容器在测量阶段组合页面，直接检查新数据的首次布局。
                SubcomposeLayout { constraints ->
                    val current = paging.value
                    val child = subcompose(Unit) {
                        TestFeed(emptyMap(), paging = current, gridState = grid) { _, _ -> }
                    }.single().measure(constraints)
                    layout(child.width, child.height) {
                        child.place(0, 0)
                        val info = grid.layoutInfo
                        if (info.totalItemsCount == old.size + added.size + 1) {
                            val first = info.visibleItemsInfo.first()
                            layouts += first.key to first.offset.y
                        }
                    }
                }
            }
        }
        compose.runOnIdle {
            assertEquals(offset, grid.firstVisibleItemScrollOffset)
            paging.value = paging.value.copy(isRefreshing = true)
        }
        compose.runOnIdle {
            paging.value = paging.value.copy(
                items = added + old, isRefreshing = false, refreshBoundaryIndex = added.size
            )
        }
        compose.runOnIdle {
            assertEquals(listOf(added.first().identityKey to 0), layouts.distinct())
            assertEquals(0, grid.firstVisibleItemIndex)
            assertEquals(0, grid.firstVisibleItemScrollOffset)
            grid.requestScrollToItem(added.size)
        }
        compose.onNodeWithText("上次看到这里").assertIsDisplayed()
    }

    @Test fun recyclingOldPagesKeepsTheVisibleCardAndOffsetWithOrWithoutBoundary() {
        val grid = LazyStaggeredGridState(340, 51)
        val cards = List(600) { video.copy(param = it.toString()) }
        val state = mutableStateOf(singleVideo.copy(items = cards.take(400), refreshBoundaryIndex = 20))
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = ThemeMode.LIGHT)) {
                TestFeed(emptyMap(), paging = state.value, gridState = grid) { _, _ -> }
            }
        }
        fun anchor() = compose.runOnIdle {
            val first = grid.layoutInfo.visibleItemsInfo.first()
            first.key to first.offset.y
        }
        val initial = anchor()
        compose.runOnIdle {
            state.value = state.value.copy(
                items = cards.take(20) + cards.subList(120, 420), removedOnAppend = 100
            )
        }
        assertEquals(initial, anchor())
        compose.runOnIdle {
            state.value = state.value.copy(
                items = cards.subList(219, 440), removedOnAppend = 219, refreshBoundaryIndex = null
            )
        }
        assertEquals(initial, anchor())
        compose.runOnIdle {
            state.value = state.value.copy(items = cards.subList(319, 500), removedOnAppend = 319)
        }
        assertEquals(initial, anchor())
        // 奇数张回收后同一张卡可能换列，纵向位置仍应保持。
        compose.runOnIdle {
            state.value = state.value.copy(items = cards.subList(330, 540), removedOnAppend = 330)
        }
        compose.runOnIdle {
            val retained = grid.layoutInfo.visibleItemsInfo.single { it.key == initial.first }
            assertEquals(initial.second, retained.offset.y)
        }
    }

    @Test fun refreshRequestWithoutNewItemsKeepsCurrentCardAndOffset() {
        val grid = LazyStaggeredGridState(18, 75)
        val original = singleVideo.copy(items = List(50) { video.copy(param = it.toString()) })
        val state = mutableStateOf(original)
        val request = mutableStateOf(0)
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = ThemeMode.LIGHT)) {
                TestFeed(
                    dislikedReasons = emptyMap(),
                    paging = state.value,
                    gridState = grid,
                    refreshRequest = request.value,
                    onActivate = { if (it > 0) state.value = original.copy(isRefreshing = true) }
                ) { _, _ -> }
            }
        }
        fun position() = compose.runOnIdle { grid.firstVisibleItemIndex to grid.firstVisibleItemScrollOffset }
        val start = position()
        assertTrue(start.first > 0)
        compose.runOnIdle { request.value++ }
        assertEquals(start, position())
        compose.runOnIdle {
            assertTrue(state.value.isRefreshing)
            state.value = original
        }
        assertEquals(start, position())
    }

    @Test fun offlineRefreshRetriesTheOldCursorOrRefreshesAtEnd() {
        val state = mutableStateOf(singleVideo.copy(
            connectionFailed = true, errorMessage = "offline", hasMore = true
        ))
        var refreshes = 0
        var retries = 0
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = ThemeMode.LIGHT)) {
                TestFeed(
                    dislikedReasons = emptyMap(),
                    paging = state.value,
                    onRefresh = { refreshes++ },
                    onRetryLoadMore = { retries++ }
                ) { _, _ -> }
            }
        }
        compose.onNodeWithText(video.title).assertIsDisplayed()
        compose.onNodeWithText("刷新失败，可继续加载原列表").assertExists()
        compose.onNodeWithText("重试").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, retries)
            assertEquals(0, refreshes)
            state.value = state.value.copy(hasMore = false)
        }
        compose.onNodeWithText("刷新失败，请重试").assertExists()
        compose.onNodeWithText("重试").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, retries)
            assertEquals(1, refreshes)
        }
    }

    @Test fun lastSeenCardKeepsPositionUntilRefreshAddsItems() {
        val boundary = 20
        val grid = LazyStaggeredGridState(boundary, 0)
        val paging = singleVideo.copy(
            items = List(40) { video.copy(param = it.toString()) },
            refreshBoundaryIndex = boundary
        )
        val state = mutableStateOf(paging)
        var requests = 0
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = ThemeMode.DARK, fontScale = 1.6f)) {
                TestFeed(
                    dislikedReasons = emptyMap(),
                    paging = state.value,
                    gridState = grid,
                    onRefresh = {
                        requests++
                        state.value = state.value.copy(isRefreshing = true)
                    }
                ) { _, _ -> error("不应触发反馈") }
            }
        }
        compose.onNodeWithText("上次看到这里").assertIsDisplayed().assertHasClickAction()
        val start = compose.runOnIdle { grid.firstVisibleItemIndex }
        assertTrue(start > 0)
        compose.onNodeWithText("刷新推荐").performClick()
        compose.onNodeWithText("刷新中…").assertIsDisplayed().assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(start, grid.firstVisibleItemIndex)
            state.value = paging.copy(connectionFailed = true, errorMessage = "网络连接失败")
        }
        compose.runOnIdle {
            assertEquals(start, grid.firstVisibleItemIndex)
            state.value = paging.copy(items = paging.items + video)
        }
        compose.runOnIdle { assertEquals(start, grid.firstVisibleItemIndex) }
        compose.onNodeWithText("刷新推荐").performClick()
        compose.runOnIdle {
            assertEquals(2, requests)
            val added = List(20) { video.copy(param = "new$it") }
            state.value = paging.copy(items = added + state.value.items, refreshBoundaryIndex = added.size)
        }
        compose.runOnIdle {
            assertEquals(0, grid.firstVisibleItemIndex)
            assertEquals(0, grid.firstVisibleItemScrollOffset)
        }
    }

    @Test fun cardOpensDialogClosesAddsVideoAndUndoesFeedback() {
        val added = mutableListOf<Long>()
        val submissions = mutableListOf<ThreePointReason?>()
        val generation = mutableStateOf(0)
        val disliked = mutableStateOf(emptyMap<String, String>())
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = ThemeMode.LIGHT)) {
                TestFeed(disliked.value, generation.value, onAdd = { added += it }) { item, reason ->
                    submissions += reason
                    disliked.value = if (reason == null) emptyMap() else mapOf(item.actionKey to reason.name)
                }
            }
        }
        val more = compose.onNodeWithContentDescription("更多操作")
        val later = compose.onNodeWithText("添加至稍后再看")
        more.performClick()
        compose.onNode(isDialog()).assertIsDisplayed()
        compose.onNodeWithText("我不想看").assertHasNoClickAction()
        compose.onNodeWithContentDescription("关闭").performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        later.assertDoesNotExist()
        more.performClick()
        later.assertIsDisplayed()
        compose.runOnIdle { generation.value++ }
        later.assertDoesNotExist()
        assertTrue(added.isEmpty() && submissions.isEmpty())
        more.performClick()
        later.performScrollTo().performClick()
        later.assertDoesNotExist()
        assertEquals(listOf(42L), added)
        more.performClick()
        compose.onNodeWithText(reasons.last().name).performScrollTo().performClick()
        more.assertDoesNotExist()
        compose.onNodeWithText("已隐藏此推荐").assertIsDisplayed().assertHasNoClickAction()
        compose.onNodeWithText("反馈原因：这个内容").assertIsDisplayed()
        compose.onNodeWithText(video.title).assertDoesNotExist()
        compose.onNodeWithText("作者").assertDoesNotExist()
        compose.onNodeWithText("纪录片热门榜NO.1").assertDoesNotExist()
        compose.onNodeWithText("撤回").performClick()
        more.assertIsDisplayed()
        compose.onNodeWithText("已隐藏此推荐").assertDoesNotExist()
        compose.onNodeWithText(video.title).assertIsDisplayed()
        compose.onNodeWithText("纪录片热门榜NO.1").assertIsDisplayed()
        assertEquals(listOf(reasons.last(), null), submissions)
    }

    @Test fun longReasonKeepsUndoAvailableAtLargeFontSize() {
        val reason = "UP主：这是一个很长的作者名称"
        var undone = false
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = ThemeMode.DARK, fontScale = 1.6f)) {
                TestFeed(mapOf(video.actionKey to reason)) { item, option ->
                    undone = item == video && option == null
                }
            }
        }
        compose.onNodeWithText("反馈原因：$reason").assertIsDisplayed()
        compose.onNodeWithText("撤回").assertIsDisplayed().performClick()
        assertTrue(undone)
    }

    @Test fun largeFontFeedbackOnlyDialogSupportsLongLabelsAndScrolling() {
        val options = reasons + List(9) { reasons.first().copy(id = 10 + it, name = "名称较长的反馈选项 $it") }
        val item = video.copy(
            target = null, cardGoto = "dynamic", goto = "dynamic",
            feedbackGroups = listOf(ThreePointItem("我不想看", options))
        )
        val selection = mutableStateOf<FeedItem?>(item)
        var submitted: ThreePointReason? = null
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = ThemeMode.DARK, fontScale = 1.6f)) {
                FeedActionDialog(
                    selection = selection,
                    onDismiss = { selection.value = null },
                    onAddToWatchLater = { error("非视频不应提供稍后再看") },
                    onDislike = { _, reason -> submitted = reason }
                )
            }
        }
        compose.onNodeWithText("添加至稍后再看").assertDoesNotExist()
        compose.onNodeWithText(options.last().name).performScrollTo().assertIsDisplayed().performClick()
        assertEquals(options.last(), submitted)
        compose.onNodeWithText("我不想看").assertDoesNotExist()
    }
}
