package com.dhs0319.bills.feature.space

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.designsystem.theme.ThemeConfig
import com.dhs0319.bills.core.designsystem.theme.ThemeMode
import com.dhs0319.bills.core.model.DynamicBody
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.SpaceCategory
import com.dhs0319.bills.core.model.SpaceOpus
import com.dhs0319.bills.core.model.SpaceOrderOption
import com.dhs0319.bills.core.model.SpaceProfile
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.SpaceVerification
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoTarget
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SpaceContentTest {
    @get:Rule val compose = createComposeRule()

    private val gridMatcher = hasScrollToIndexAction() and
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    private val categoryMatcher = hasScrollToIndexAction() and hasAnyAncestor(hasScrollToIndexAction()) and
        SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)

    private val data = mutableStateOf(
        SpaceUiState(
            header = SpaceHeaderUiState(
                SpaceProfile(123456789, "城市漫游", null, "记录每一座城市的街巷与美食。", 6, "年度大会员",
                    1011029, 7, 7559460, 640, 0, 75, 0, listOf("IP属地：重庆"), relation = 1),
                null, isLogin = true, isSelf = false
            ),
            orders = listOf(SpaceOrderOption("最新发布", "pubdate"), SpaceOrderOption("最多播放", "click")),
            selectedOrder = "pubdate",
            videos = SpaceFeed(List(30) { i ->
                val aid = i + 1L
                SpaceVideo(aid, 1, VideoTarget.Ugc(aid, 1), "第${i + 1}集 · 山城老街，藏在巷子里的小面馆",
                    "", "城市漫游", "美食侦探", 3869, "36.8万", "3991", "12月6日")
            })
        )
    )

    private fun show(
        wide: Boolean = false,
        width: Dp? = null,
        theme: () -> ThemeMode = { if (wide) ThemeMode.LIGHT else ThemeMode.DARK },
        retry: () -> Unit = {},
        block: () -> Unit = {},
        openOpus: (String) -> Unit = {},
        search: (SpaceRoute) -> Unit = {},
        playAll: () -> Unit = {},
        loadCollections: () -> Unit = {},
        previewDynamics: () -> Unit = {},
        restoration: StateRestorationTester? = null,
        load: () -> Unit = {}
    ) {
        val content: @Composable () -> Unit = {
            val config = Configuration(LocalConfiguration.current)
            val density = when {
                wide -> Density(LocalWindowInfo.current.containerSize.width / 920f)
                width != null -> Density(minOf(LocalDensity.current.density, LocalWindowInfo.current.containerSize.width / width.value))
                else -> LocalDensity.current
            }
            if (wide) {
                config.orientation = Configuration.ORIENTATION_LANDSCAPE
                config.smallestScreenWidthDp = 720
            }
            CompositionLocalProvider(
                LocalConfiguration provides config,
                LocalDensity provides density
            ) {
                BiliTheme(ThemeConfig(themeMode = theme())) {
                    val bounds = when {
                        wide -> Modifier.height(560.dp)
                        width != null -> Modifier.width(width)
                        else -> Modifier
                    }
                    Box(bounds) {
                        SpaceContent(
                            state = data.value, onBack = {}, onOpenVideo = {}, onOpenDynamic = openOpus, onOpenLive = {},
                            onSearch = search,
                            onOpenIm = { _, _, _ -> }, onOpenRelation = { _, _ -> }, onOpenSpace = {},
                            onSelectSection = {
                                val current = data.value
                                data.value = current.copy(
                                    selectedSection = it,
                                    dynamics = if (it == SpaceSection.DYNAMIC) current.dynamics ?: SpaceFeed() else current.dynamics
                                )
                            },
                            onPreviewDynamics = previewDynamics,
                            onSelectCategory = { data.value = data.value.openSubmissions(it) },
                            onPlayAll = playAll, onLoadCollections = loadCollections,
                            onSelectOrder = { data.value = data.value.copy(selectedOrder = it) },
                            onToggleCollectionOrder = { data.value = data.value.toggleCollectionOrder() },
                            onToggleFollow = {}, onToggleBlock = block, onRetry = retry, onLoadMore = load
                        )
                    }
                }
            }
        }
        if (restoration == null) compose.setContent(content) else restoration.setContent(content)
    }

    @Test fun searchOpensTheDisplayedSpaceAndRemainsAvailableWithoutChat() {
        var host: SpaceRoute? = null
        show(search = { host = it })
        val button = compose.onNodeWithContentDescription("搜索空间")
        val chat = compose.onNodeWithContentDescription("聊天")
        assertTrue(button.fetchSemanticsNode().boundsInRoot.right <= chat.fetchSemanticsNode().boundsInRoot.left)
        button.performClick()
        compose.runOnIdle {
            assertEquals(SpaceRoute(123456789, "城市漫游"), host)
            data.value = data.value.copy(header = data.value.header!!.copy(isSelf = true))
        }
        chat.assertDoesNotExist()
        button.assertIsDisplayed()
    }

    @Test fun restoresTheCurrentGridAfterVisitingAnotherPage() {
        val restoration = StateRestorationTester(compose)
        show(restoration = restoration)
        compose.onNodeWithText("动态").performClick()
        compose.onNodeWithText("投稿").performClick()
        compose.onNode(gridMatcher).performScrollToIndex(9)
        val video = compose.onNodeWithText("第10集", substring = true)
        val top = video.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("投稿").assertIsSelected()
        assertEquals(top, video.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top, 1f)
    }

    @Test fun loadingKeepsBackButtonAndDelaysTheSpinnerUntilNeeded() {
        val ready = data.value
        data.value = SpaceUiState()
        compose.mainClock.autoAdvance = false
        try {
            show()
            val spinner = compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
            val back = compose.onNodeWithContentDescription("返回")
            val bounds = back.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            compose.onNodeWithText("个人空间").assertDoesNotExist()
            compose.onNodeWithContentDescription("聊天").assertDoesNotExist()
            compose.mainClock.advanceTimeBy(160)
            spinner.assertDoesNotExist()
            compose.mainClock.advanceTimeBy(100)
            spinner.assertIsDisplayed()
            compose.runOnIdle { data.value = ready }
            compose.mainClock.advanceTimeBy(300)
            spinner.assertDoesNotExist()
            assertEquals(bounds, back.fetchSemanticsNode().boundsInRoot)
            compose.onNodeWithContentDescription("聊天").assertIsDisplayed()
            compose.onNodeWithContentDescription("更多操作").assertIsDisplayed()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun failedHeaderKeepsBackAndRetryWithoutATemporaryTitle() {
        data.value = SpaceUiState(homeError = "空间加载失败")
        var retries = 0
        show(theme = { ThemeMode.LIGHT }, retry = { retries++ })
        compose.onNodeWithContentDescription("返回").assertIsDisplayed()
        compose.onNodeWithText("个人空间").assertDoesNotExist()
        compose.onNodeWithText("重试").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test fun homePreviewsLinkToTheMatchingSubmissionCategory() {
        val header = requireNotNull(data.value.header)
        val posts = List(4) { SpaceOpus("id$it", "图文标题$it", null, null, "923") }
        data.value = data.value.copy(
            selectedSection = SpaceSection.HOME,
            header = header.copy(profile = header.profile.copy(articleCount = 4)),
            opuses = SpaceFeed(posts),
            category = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SEASON, 12, "城市漫游记")
        )
        var opened = ""
        show(openOpus = { opened = it })
        val grid = compose.onNode(gridMatcher)
        val home = compose.onNodeWithText("主页")
        val dynamic = compose.onNodeWithText("动态")
        val submissions = compose.onNodeWithText("投稿")
        home.assertIsSelected()
        assertTrue(home.fetchSemanticsNode().boundsInRoot.left < dynamic.fetchSemanticsNode().boundsInRoot.left)
        assertTrue(dynamic.fetchSemanticsNode().boundsInRoot.left < submissions.fetchSemanticsNode().boundsInRoot.left)
        compose.onNodeWithText("最新发布").assertDoesNotExist()
        grid.performScrollToIndex(1)
        compose.onNodeWithText("640").assertIsDisplayed()
        compose.onNodeWithContentDescription("更多视频").performClick()
        submissions.assertIsSelected()
        compose.onNodeWithText("视频").assertIsSelected()
        compose.onNodeWithText("最新发布").assertIsDisplayed()
        home.performClick()
        compose.onRoot().performTouchInput { swipeUp() }
        compose.onNodeWithText("图文标题0").performClick()
        compose.runOnIdle { assertEquals("id0", opened) }
        compose.onNodeWithContentDescription("更多图文").performClick()
        submissions.assertIsSelected()
        compose.onNodeWithText("图文").assertIsSelected()
        compose.onNodeWithText("最新发布").assertDoesNotExist()
        compose.onNodeWithText("图文标题0").assertIsDisplayed()
    }

    @Test fun homeDoesNotPaginateAndKeepsTheInitialVideoOrder() {
        val videos = data.value.videos.items
        data.value = data.value.copy(
            selectedSection = SpaceSection.HOME,
            videos = SpaceFeed(videos.reversed(), hasMore = true)
        )
        show(wide = true, load = { error("主页不应触发投稿翻页") })
        compose.onNode(gridMatcher).performScrollToIndex(1)
        compose.onNodeWithText("第1集", substring = true).assertIsDisplayed()
        compose.onNodeWithText("第4集", substring = true).assertIsDisplayed()
        compose.onNodeWithText("第5集", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("更多图文").assertDoesNotExist()
        compose.onNodeWithContentDescription("更多视频").performClick()
        compose.onNodeWithText("视频").assertIsSelected()
        compose.onNodeWithText("第30集", substring = true).assertIsDisplayed()
    }

    private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    @Test fun longUidKeepsLevelAndMembershipTogetherOnTheNextLine() {
        val header = requireNotNull(data.value.header)
        val profile = header.profile.copy(mid = 3546000000000001L)
        data.value = data.value.copy(header = header.copy(profile = profile))
        show(width = 390.dp)

        val uid = compose.onNodeWithText("UID ${profile.mid}").assertIsDisplayed()
        val layout = uid.textLayout()
        assertEquals(1, layout.lineCount)
        assertTrue(!layout.isLineEllipsized(0))
        val level = compose.onNodeWithText("Lv.6").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val vip = compose.onNodeWithText("年度大会员").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(level.top >= uid.fetchSemanticsNode().boundsInRoot.bottom)
        assertEquals(level.top, vip.top, 1f)
    }

    @Test fun narrowWindowEllipsizesUidOnOneLine() {
        val header = requireNotNull(data.value.header)
        val profile = header.profile.copy(mid = 3546000000000001L, level = 4, vipLabel = null)
        data.value = data.value.copy(header = header.copy(profile = profile))
        show(width = 280.dp)

        val layout = compose.onNodeWithText("UID ${profile.mid}").assertIsDisplayed().textLayout()
        assertEquals(1, layout.lineCount)
        assertTrue(layout.isLineEllipsized(0))
        compose.onNodeWithText("Lv.4").assertIsDisplayed()
    }

    @Test fun verificationExpandsSeparatelyFromTheSignatureAndTags() {
        val header = requireNotNull(data.value.header)
        val description = "年度创作者、城市人文纪录片制作人、旅行摄影师、知名美食UP主、城市漫游系列主创"
        val profile = header.profile.copy(
            tags = listOf("IP属地：重庆", "已实名"),
            articleCount = 4, seriesCount = 7,
            verification = SpaceVerification(description, organization = false)
        )
        data.value = data.value.copy(header = header.copy(profile = profile))
        show()
        val verification = compose.onNodeWithText("bilibili UP主认证：$description", useUnmergedTree = true)
        val collapsedHeight = verification.assertIsDisplayed().fetchSemanticsNode().size.height
        compose.onNodeWithContentDescription("展开认证信息").assertIsDisplayed().performClick()
        assertTrue(verification.fetchSemanticsNode().size.height > collapsedHeight)
        compose.onNodeWithContentDescription("收起认证信息").assertIsDisplayed().performClick()
        assertTrue(verification.fetchSemanticsNode().size.height == collapsedHeight)
        compose.onNodeWithText(profile.sign).assertIsDisplayed()
        profile.tags.forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        listOf("图文 4", "合集 75", "系列 7").forEach {
            compose.onNodeWithText(it, substring = true).assertDoesNotExist()
        }
        compose.runOnIdle { data.value = data.value.copy(header = header) }
        compose.onNodeWithText("UP主认证", substring = true).assertDoesNotExist()
    }

    @Test fun switchesBannersAndDimsOnlyTheDayFallback() {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        fun banner(color: Int, width: Int = 100): String {
            val file = File.createTempFile("space", ".png", cache)
            val bitmap = Bitmap.createBitmap(width, 80, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(color)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return file.absolutePath
        }
        val day = banner(Color.RED)
        val night = banner(Color.GREEN, width = 320)
        val theme = mutableStateOf(ThemeMode.DARK)
        fun awaitBanner(matches: (Int) -> Boolean) {
            compose.waitUntil(5000) {
                val image = compose.onRoot().captureToImage().asAndroidBitmap()
                matches(image.getPixel(image.width / 2, with(compose.density) { 92.dp.roundToPx() }))
            }
        }
        try {
            val header = requireNotNull(data.value.header).copy(bannerUrl = day, nightBannerUrl = night)
            data.value = data.value.copy(header = header)
            show(theme = { theme.value })
            awaitBanner { Color.green(it) > 160 && Color.red(it) < 10 }
            // A wide banner must reach the profile panel even at full pull.
            compose.onRoot().performTouchInput {
                down(center)
                moveTo(Offset(center.x, height * 0.9f), delayMillis = 100)
            }
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            val uidTop = compose.onNodeWithText("UID 123456789").fetchSemanticsNode().boundsInRoot.top
            val abovePanel = uidTop.toInt() - with(compose.density) { 50.dp.roundToPx() }
            val pixel = image.getPixel(image.width / 2, abovePanel)
            assertTrue(Color.green(pixel) > 160 && Color.red(pixel) < 10)
            compose.onRoot().performTouchInput { up() }
            compose.runOnIdle { theme.value = ThemeMode.LIGHT }
            awaitBanner { Color.red(it) > 160 && Color.green(it) < 10 }
            compose.runOnIdle {
                data.value = data.value.copy(header = header.copy(nightBannerUrl = "$night.missing"))
                theme.value = ThemeMode.DARK
            }
            awaitBanner { Color.red(it) in 65..145 && Color.green(it) < 10 }
        } finally {
            File(day).delete()
            File(night).delete()
        }
    }

    @Test fun fullPullSpringsBackOnReleaseEvenWithAnEmptyList() {
        data.value = data.value.copy(videos = SpaceFeed())
        show()
        val name = compose.onNodeWithText("UID 123456789")
        val initial = name.fetchSemanticsNode().boundsInRoot.top
        compose.onRoot().performTouchInput {
            down(center)
            moveTo(Offset(center.x, height * 0.9f), delayMillis = 100)
        }
        assertTrue(name.fetchSemanticsNode().boundsInRoot.top > initial + 50)
        compose.onRoot().performTouchInput {
            advanceEventTime(300)
            up()
        }
        assertEquals(initial, name.fetchSemanticsNode().boundsInRoot.top, 2f)
    }

    @Test fun fastPullSpringsBackWithoutMovingTheList() {
        show()
        val name = compose.onNodeWithText("UID 123456789")
        val initial = name.fetchSemanticsNode().boundsInRoot.top
        compose.onRoot().performTouchInput { swipe(center, Offset(center.x, height * 0.7f), 100) }
        assertEquals(initial, name.fetchSemanticsNode().boundsInRoot.top, 2f)
    }

    @Test fun onlyTheVideosTabOffersServerResume() {
        val collection = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SEASON, 1, "旅行", total = 2)
        data.value = data.value.copy(collections = SpaceFeed(listOf(collection)), resumeAid = 42L)
        var plays = 0
        show(playAll = { plays++ })
        compose.onNode(gridMatcher).performScrollToIndex(1)
        val resume = compose.onNodeWithText("继续播放").assertIsDisplayed()
        resume.performClick()
        compose.runOnIdle { assertEquals(1, plays) }
        compose.onNodeWithText("旅行").performClick()
        resume.assertDoesNotExist()
        compose.onNodeWithText("全部播放").assertIsDisplayed()
        compose.onNodeWithText("视频").performClick()
        resume.assertIsDisplayed()
        compose.runOnIdle { data.value = data.value.copy(preparingPlaylist = true) }
        resume.assertIsNotEnabled()
        compose.runOnIdle { data.value = data.value.copy(preparingPlaylist = false, resumeAid = null) }
        resume.assertDoesNotExist()
        compose.onNodeWithText("全部播放").assertIsDisplayed()
    }

    @Test fun playAllUsesTheActiveCategoryAndStaysBelowTheCategories() {
        val collection = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SERIES, 8, "旅行系列", total = 34)
        data.value = data.value.copy(collections = SpaceFeed(listOf(collection)))
        var plays = 0
        show(playAll = { plays++ })
        compose.onNode(gridMatcher).performScrollToIndex(1)
        val count = compose.onNodeWithText("共640视频").assertIsDisplayed()
        val play = compose.onNodeWithText("全部播放").assertIsDisplayed()
        val category = compose.onNodeWithText("视频").fetchSemanticsNode().boundsInRoot
        assertTrue(count.fetchSemanticsNode().boundsInRoot.top >= category.bottom)
        play.performClick()
        compose.runOnIdle { assertEquals(1, plays) }
        compose.onNodeWithText("旅行系列").performClick()
        count.assertDoesNotExist()
        compose.onNodeWithText("共34视频").assertIsDisplayed()
        play.assertIsNotEnabled()
        compose.runOnIdle {
            data.value = data.value.withCollectionVideos(
                SpaceFeed(data.value.videos.items.take(2), hasMore = true, total = 35)
            )
        }
        compose.onNodeWithText("共35视频").assertIsDisplayed()
        play.performClick()
        compose.runOnIdle { assertEquals(2, plays) }
        compose.onNodeWithText("图文").performClick()
        play.assertDoesNotExist()
        compose.onNodeWithText("共35视频").assertDoesNotExist()
        compose.onNodeWithText("旅行系列").performClick()
        compose.onNodeWithText("共35视频").assertIsDisplayed()
        play.assertIsNotEnabled()
    }

    @Test fun collectionSortTogglesInOneTapWithoutChangingVideoSort() {
        val season = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SEASON, 7, "旅行", total = 2)
        data.value = data.value.copy(
            category = season, collections = SpaceFeed(listOf(season)),
            collectionVideos = SpaceFeed(data.value.videos.items.take(2))
        )
        show()
        compose.onNode(gridMatcher).performScrollToIndex(1)
        compose.onNodeWithText("正序").assertIsDisplayed().performClick()
        compose.onNodeWithText("共2视频").assertIsDisplayed()
        compose.onNodeWithText("全部播放").assertIsDisplayed()
        compose.runOnIdle { assertEquals(2L, data.value.activeVideos.items.first().aid) }
        compose.onNodeWithText("倒序").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1L, data.value.activeVideos.items.first().aid) }
        compose.onNodeWithText("视频").performClick()
        compose.onNodeWithText("倒序").assertDoesNotExist()
        compose.onNodeWithText("最新发布").assertIsDisplayed()
        compose.onNodeWithText("图文").performClick()
        compose.onNodeWithText("倒序").assertDoesNotExist()
    }

    @Test fun narrowWindowKeepsTheCountAndPlayButtonBesideCompactSorting() {
        show(width = 280.dp)
        compose.onNode(gridMatcher).performScrollToIndex(1)
        compose.onNodeWithText("共640视频").assertIsDisplayed()
        compose.onNodeWithText("全部播放").assertIsDisplayed()
        compose.onNodeWithContentDescription("排序，最新发布").performClick()
        compose.onNodeWithText("最多播放").performClick()
        compose.runOnIdle { assertEquals("click", data.value.selectedOrder) }
    }

    @Test fun slightDragDoesNotRequestDynamicsAndDeliberatePreviewLoadsOnlyOnce() {
        var previews = 0
        show(previewDynamics = {
            previews++
            data.value = data.value.copy(dynamics = SpaceFeed())
        })
        compose.onRoot().performTouchInput {
            val start = Offset(width * 0.2f, height * 0.8f)
            down(start)
            moveTo(start + Offset(24.dp.toPx(), 0f), delayMillis = 100)
        }
        compose.runOnIdle { assertEquals(0, previews) }
        compose.onRoot().performTouchInput {
            moveTo(Offset(width * 0.53f, height * 0.8f), delayMillis = 150)
        }
        compose.runOnIdle { assertEquals(1, previews) }
        compose.onRoot().performTouchInput {
            advanceEventTime(300)
            up()
        }
        compose.onNodeWithText("投稿").assertIsSelected()
        compose.onRoot().performTouchInput { swipeRight() }
        compose.onNodeWithText("动态").assertIsSelected()
        compose.runOnIdle { assertEquals(1, previews) }
    }

    @Test fun partialSwipeRevealsAdjacentPageAndSpringsBackWithoutChangingSection() {
        data.value = data.value.copy(
            selectedSection = SpaceSection.DYNAMIC, dynamics = SpaceFeed(),
            collections = SpaceFeed(hasMore = true)
        )
        var requests = 0
        show(loadCollections = { requests++ })
        val tabs = compose.onNodeWithText("动态")
        val initialTop = tabs.fetchSemanticsNode().boundsInRoot.top
        val row = compose.onNodeWithText("这个空间还没有动态")
        val initialLeft = row.fetchSemanticsNode().boundsInRoot.left
        compose.onRoot().performTouchInput {
            down(Offset(width * 0.8f, height * 0.8f))
            moveTo(Offset(width * 0.65f, height * 0.8f), delayMillis = 120)
            moveTo(Offset(width * 0.48f, height * 0.8f), delayMillis = 120)
        }
        val draggedLeft = row.fetchSemanticsNode().boundsInRoot.left
        assertTrue(draggedLeft < initialLeft - 40)
        assertEquals(initialTop, tabs.fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.onNodeWithText("共640视频").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        try {
            compose.onRoot().performTouchInput {
                advanceEventTime(350)
                up()
            }
            compose.mainClock.advanceTimeBy(80)
            val returningLeft = row.fetchSemanticsNode().boundsInRoot.left
            assertTrue(returningLeft < initialLeft && returningLeft > draggedLeft)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertEquals(initialLeft, row.fetchSemanticsNode().boundsInRoot.left, 1f)
        tabs.assertIsSelected()
        compose.runOnIdle {
            assertEquals(SpaceSection.DYNAMIC, data.value.selectedSection)
            assertEquals(0, requests)
        }
        compose.onNodeWithText("投稿").performClick()
        compose.runOnIdle { assertEquals(1, requests) }
    }

    @Test fun cancellingPageSwipeKeepsPinnedTabsAndTheScrolledSubmission() {
        data.value = data.value.copy(dynamics = SpaceFeed())
        show()
        compose.onNode(gridMatcher).performScrollToIndex(9)
        val video = compose.onNodeWithText("第10集", substring = true)
        val top = video.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val tab = compose.onNodeWithText("投稿")
        val pinned = tab.fetchSemanticsNode().boundsInRoot.top
        compose.onRoot().performTouchInput {
            down(Offset(width * 0.2f, height * 0.7f))
            moveTo(Offset(width * 0.45f, height * 0.7f), delayMillis = 150)
            advanceEventTime(300)
            up()
        }
        assertEquals(top, video.fetchSemanticsNode().boundsInRoot.top, 1f)
        tab.assertIsSelected()
        compose.onRoot().performTouchInput { swipeRight() }
        compose.onNodeWithText("动态").assertIsSelected()
        assertEquals(pinned, tab.fetchSemanticsNode().boundsInRoot.top, 1f)
    }

    @Test fun horizontalSwipesSwitchOneSectionAtATimeEvenOnEmptyContent() {
        show()
        fun swipeContent(from: Float, to: Float) {
            compose.onRoot().performTouchInput {
                val y = height * 0.8f
                swipe(Offset(width * from, y), Offset(width * to, y))
            }
        }
        swipeContent(0.8f, 0.2f)
        compose.onNodeWithText("投稿").assertIsSelected()
        swipeContent(0.2f, 0.8f)
        compose.onNodeWithText("动态").assertIsSelected()
        compose.onNodeWithText("这个空间还没有动态").assertIsDisplayed()
        swipeContent(0.2f, 0.8f)
        compose.onNodeWithText("主页").assertIsSelected()
        swipeContent(0.2f, 0.8f)
        compose.onNodeWithText("主页").assertIsSelected()
        swipeContent(0.8f, 0.2f)
        compose.onNodeWithText("动态").assertIsSelected()
        swipeContent(0.8f, 0.2f)
        compose.onNodeWithText("投稿").assertIsSelected()
        compose.onNodeWithText("视频").assertIsSelected()
    }

    @Test fun shortDragsAndCategoryScrollingKeepSubmissionsSelected() {
        val categories = List(20) { SpaceCategory.Collection(SpaceCategory.Collection.Kind.SERIES, it + 1L, "系列 $it") }
        data.value = data.value.copy(collections = SpaceFeed(categories))
        show()
        compose.onNode(gridMatcher).performScrollToIndex(1)
        compose.onNode(categoryMatcher).performScrollToIndex(8).performTouchInput { swipeRight() }
        compose.onNodeWithText("投稿").assertIsSelected()
        compose.onRoot().performTouchInput {
            swipe(center, center + Offset(24.dp.toPx(), 0f))
        }
        compose.onNodeWithText("投稿").assertIsSelected()
    }

    @Test fun tabsStayReachableAndSortingSelectsTheRequestedOrder() {
        show()
        compose.onRoot().performTouchInput { swipeUp() }
        compose.onNodeWithText("最新发布").assertIsDisplayed().performClick()
        compose.onNodeWithText("最多播放").performClick()
        compose.runOnIdle { assertEquals("click", data.value.selectedOrder) }
        compose.onNodeWithText("动态").assertIsDisplayed().performClick()
        compose.onNodeWithText("这个空间还没有动态").assertIsDisplayed()
    }

    @Test fun reselectingNearbyTabAnimatesBackToTheProfile() {
        show()
        val tab = compose.onNodeWithText("投稿")
        val first = compose.onNodeWithText("第1集", substring = true)
        val top = first.fetchSemanticsNode().boundsInRoot.top
        compose.onNode(gridMatcher).performScrollToIndex(2)
        val start = first.fetchSemanticsNode().boundsInRoot.top
        compose.mainClock.autoAdvance = false
        try {
            tab.performClick()
            compose.mainClock.advanceTimeBy(96)
            val during = first.fetchSemanticsNode().boundsInRoot.top
            assertTrue("start=$start, during=$during, top=$top", during > start && during < top)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertEquals(top, first.fetchSemanticsNode().boundsInRoot.top, 2f)
        compose.onNodeWithText("UID 123456789").assertIsDisplayed()
    }

    @Test fun reselectingDistantTabReturnsImmediately() {
        val video = data.value.videos.items.first()
        val videos = List(100) { video.copy(aid = it + 1L, title = "作品 ${it + 1}") }
        data.value = data.value.copy(videos = SpaceFeed(videos))
        show(wide = true)
        val profile = compose.onNodeWithText("UID 123456789")
        val top = profile.fetchSemanticsNode().boundsInRoot.top
        compose.onNode(gridMatcher).performScrollToIndex(45)
        compose.mainClock.autoAdvance = false
        try {
            compose.onNodeWithText("投稿").performClick()
            compose.mainClock.advanceTimeByFrame()
            assertEquals(top, profile.fetchSemanticsNode().boundsInRoot.top, 2f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun reselectingCategoryReturnsToFirstRowWithTabsPinned() {
        show()
        val grid = compose.onNode(gridMatcher)
        val first = compose.onNodeWithText("第1集", substring = true)
        grid.performScrollToIndex(1)
        val pinnedTop = first.fetchSemanticsNode().boundsInRoot.top
        grid.performScrollToIndex(5)
        compose.onNodeWithText("视频").performClick()
        assertEquals(pinnedTop, first.fetchSemanticsNode().boundsInRoot.top, 2f)
        compose.onNodeWithText("视频").assertIsSelected()
    }

    @Test fun submissionCategoriesSwitchFeedsAndKeepSelectionAcrossTabs() {
        val season = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SEASON, 12, "城市漫游记")
        val video = data.value.videos.items.first().copy(title = "合集单集")
        data.value = data.value.copy(
            collections = SpaceFeed(listOf(season)),
            opuses = SpaceFeed(listOf(SpaceOpus("987", "散步日记", null, null, "321")))
        )
        var opened = ""
        show(openOpus = { opened = it })
        compose.onNodeWithText("投稿").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("640", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("视频").assertIsSelected()
        compose.onNodeWithText("图文").performClick()
        compose.onNodeWithText("最新发布").assertDoesNotExist()
        compose.onNodeWithText("散步日记").performClick()
        compose.runOnIdle { assertEquals("987", opened) }
        compose.onNodeWithText("城市漫游记").performClick()
        compose.runOnIdle {
            assertEquals(season, data.value.category)
            data.value = data.value.copy(collectionVideos = SpaceFeed(listOf(video)))
        }
        compose.onNodeWithText("共1视频").assertIsDisplayed()
        compose.onNodeWithText("合集单集").assertIsDisplayed()
        compose.onNodeWithText("动态").performClick()
        compose.onNodeWithText("城市漫游记").assertDoesNotExist()
        compose.onNodeWithText("投稿").performClick()
        compose.onNodeWithText("城市漫游记").assertIsSelected()
        compose.onNodeWithText("视频").performClick()
        compose.onNodeWithText("最新发布").assertIsDisplayed()
        compose.onNodeWithText("第1集", substring = true).assertIsDisplayed()
    }

    @Test fun categoryLoadingDoesNotMoveTheFirstCard() {
        data.value = data.value.copy(collections = SpaceFeed(loading = true, hasMore = true))
        show(wide = true)
        val card = compose.onNodeWithText("第1集", substring = true)
        val top = card.fetchSemanticsNode().boundsInRoot.top
        val series = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SERIES, 1, "第一季")
        compose.runOnIdle { data.value = data.value.copy(collections = SpaceFeed(listOf(series))) }
        compose.onNodeWithText("第一季").assertIsDisplayed()
        assertEquals(top, card.fetchSemanticsNode().boundsInRoot.top, 0f)
    }

    @Test fun categoryLoadingKeepsExistingTabsAndGivesWayToRetryOrResults() {
        val first = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SERIES, 1, "第一季")
        val second = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SERIES, 2, "第二季")
        val loading = SpaceFeed(listOf(first), hasMore = true, loading = true)
        data.value = data.value.copy(collections = loading)
        var calls = 0
        show(loadCollections = {
            calls++
            data.value = data.value.copy(collections = SpaceFeed(listOf(first, second)))
        })
        val indicator = compose.onNodeWithContentDescription("正在加载分类")
        indicator.assertDoesNotExist()
        val card = compose.onNodeWithText("第1集", substring = true)
        val top = card.fetchSemanticsNode().boundsInRoot.top
        compose.onNodeWithText("视频").assertIsSelected()
        compose.onNodeWithText("第一季").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(0, calls)
            data.value = data.value.copy(collections = loading.copy(loading = false, error = "加载失败"))
        }
        indicator.assertDoesNotExist()
        assertEquals(top, card.fetchSemanticsNode().boundsInRoot.top, 0f)
        compose.onNodeWithText("重试加载分类").performClick()
        compose.onNodeWithText("第二季").assertIsDisplayed()
        indicator.assertDoesNotExist()
        assertEquals(top, card.fetchSemanticsNode().boundsInRoot.top, 0f)
        compose.runOnIdle { assertEquals(1, calls) }
    }

    @Test fun categoriesLoadAnotherPageOnlyWhenTheEndIsReached() {
        val categories = List(20) { SpaceCategory.Collection(SpaceCategory.Collection.Kind.SERIES, it + 1L, "系列 $it") }
        data.value = data.value.copy(collections = SpaceFeed(categories, hasMore = true))
        var calls = 0
        show(loadCollections = {
            calls++
            data.value = data.value.copy(collections = SpaceFeed(categories))
        })
        compose.runOnIdle { assertEquals(0, calls) }
        compose.onNode(categoryMatcher).performScrollToIndex(21)
        compose.onNodeWithText("系列 19").performClick()
        compose.runOnIdle {
            assertEquals(categories.last(), data.value.category)
            assertEquals(1, calls)
        }
    }

    @Test fun wideDynamicsFillTheShorterColumnAndKeepTabsPinned() {
        val posts = List(16) { i ->
            DynamicItem(
                id = "$i", type = "text", author = null, publishedText = "时间$i",
                body = DynamicBody.Text(if (i == 1) "一\n二\n三\n四" else "短动态$i"),
                stats = null, desc = null, title = null, cover = null, badge = null,
                videoTarget = null, liveRoute = null, spaceRoute = null,
                trackId = null, reportFlowData = null, canOpen = false
            )
        }
        data.value = data.value.copy(selectedSection = SpaceSection.DYNAMIC, dynamics = SpaceFeed(posts))
        show(wide = true)
        val grid = compose.onNode(gridMatcher)
        grid.performScrollToIndex(1)
        fun bounds(i: Int) = compose.onNodeWithText("时间$i", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(bounds(0).top, bounds(1).top, 1f)
        assertEquals(bounds(0).left, bounds(2).left, 1f)
        assertTrue(bounds(2).top < bounds(3).top)
        val tab = compose.onNodeWithText("投稿")
        val pinned = tab.fetchSemanticsNode().boundsInRoot.top
        grid.performScrollToIndex(9)
        assertEquals(pinned, tab.fetchSemanticsNode().boundsInRoot.top, 1f)
        tab.performClick()
        compose.onNodeWithText("第1集", substring = true).assertIsDisplayed()
    }

    @Test fun widePaginationWaitsForTheLastRowsAndDoesNotRepeatWhileLoading() {
        val initial = data.value.videos.copy(hasMore = true)
        data.value = data.value.copy(videos = initial)
        var calls = 0
        show(wide = true) {
            calls++
            data.value = data.value.copy(videos = initial.copy(loading = true))
        }
        val grid = compose.onNode(gridMatcher)
        grid.performScrollToIndex(4)
        compose.runOnIdle { assertEquals(0, calls) }
        grid.performScrollToIndex(15)
        compose.runOnIdle { assertEquals(1, calls) }
        grid.performScrollToIndex(3)
        grid.performScrollToIndex(15)
        compose.runOnIdle { assertEquals(1, calls) }
    }

    @Test fun wideLayoutPutsTwoCardsInTheSameRow() {
        show(wide = true)
        val first = compose.onNodeWithText("第1集", substring = true).fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithText("第2集", substring = true).fetchSemanticsNode().boundsInRoot
        assertEquals(first.top, second.top, 1f)
        assertTrue(second.left > first.right)
    }

    @Test fun shortPagesLoadUntilFilledAndStopOnError() {
        val items = data.value.videos.items
        data.value = data.value.copy(videos = SpaceFeed(items.take(1), hasMore = true))
        var calls = 0
        show {
            calls++
            data.value = data.value.copy(videos = SpaceFeed(items.take(calls + 1),
                hasMore = true, error = if (calls >= 2) "加载失败" else null))
        }
        compose.runOnIdle { assertEquals(2, calls) }
    }

    @Test fun errorWaitsForExplicitRetry() {
        data.value = data.value.copy(videos = SpaceFeed(error = "加载失败"))
        var retries = 0
        show(retry = { retries++ }, load = { error("Unexpected automatic retry") })
        compose.onNodeWithText("重试").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test fun dismissingTheBlockDialogDoesNotChangeTheRelationship() {
        var changes = 0
        show(block = { changes++ })
        compose.onNodeWithContentDescription("更多操作").performClick()
        compose.onNodeWithText("拉黑").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(0, changes) }
    }
}
