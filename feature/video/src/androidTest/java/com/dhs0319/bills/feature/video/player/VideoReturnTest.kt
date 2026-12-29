package com.dhs0319.bills.feature.video.player

import android.content.res.Configuration
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.dhs0319.bills.core.designsystem.theme.AnimationSpeed
import com.dhs0319.bills.core.designsystem.theme.TransitionStyle
import com.dhs0319.bills.core.designsystem.theme.buildNavTransitions
import com.dhs0319.bills.core.designsystem.theme.createAnimations
import com.dhs0319.bills.core.navigation.LocalPageStack
import com.dhs0319.bills.core.navigation.NavigationContainer
import com.dhs0319.bills.feature.video.detail.VideoDetailLayout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class VideoReturnTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun rapidBackAndReopenDuringZoom() = checkReopen(TransitionStyle.SHARED_AXIS_Z)
    @Test fun rapidBackAndReopenDuringHorizontalSlide() = checkReopen(TransitionStyle.SHARED_AXIS_X)
    @Test fun rapidBackAndReopenDuringVerticalSlide() = checkReopen(TransitionStyle.SHARED_AXIS_Y)
    @Test fun rapidBackAndReopenDuringFade() = checkReopen(TransitionStyle.FADE_THROUGH)
    @Test fun rapidBackAndReopenWithoutTransitions() = checkReopen(TransitionStyle.NONE)

    @Test fun exitKeepsLastDrawnListWithoutBlockingTouches() = checkExitLayers(landscapeAudio = false)
    @Test fun landscapeAudioAndSummaryLetTapsThroughOnExit() = checkExitLayers(landscapeAudio = true)

    @Test fun portraitAudioRestoresCoverSpace() = checkAudioSwitch(landscape = false)
    @Test fun shortPortraitAudioLeavesHalfTheWindowForTabs() = checkAudioSwitch(landscape = false, shortWindow = true)
    @Test fun landscapeAudioKeepsBothColumnsInPlace() = checkAudioSwitch(landscape = true)

    private fun checkAudioSwitch(landscape: Boolean, shortWindow: Boolean = false) {
        var audioOnly by mutableStateOf(false)
        ui.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply {
                orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                smallestScreenWidthDp = 320
            }
            val bounds = if (landscape) Modifier.size(360.dp, 180.dp)
                else Modifier.size(320.dp, if (shortWindow) 480.dp else 640.dp)
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                Box(bounds.testTag("window")) {
                    VideoDetailLayout(
                        isLandscape = landscape, isExpandedWidth = false, playerOnly = false,
                        audioOnly = audioOnly, exiting = false, animated = true,
                        player = { Box(it.testTag("player")) }
                    ) { summary, tabs ->
                        if (landscape) Box(summary.testTag("summary"))
                        Box(tabs.testTag("tabs"))
                    }
                }
            }
        }
        val tags = if (landscape) listOf("player", "tabs", "summary") else listOf("player", "tabs")
        fun paneBounds() = tags.map { ui.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
        val videoBounds = paneBounds()
        val player = videoBounds.first()
        assertEquals(player.width * 9f / 16f, player.height, 1f)
        ui.runOnIdle { audioOnly = true }
        val audioBounds = paneBounds()
        if (landscape) {
            assertEquals(videoBounds, audioBounds)
        } else {
            val window = ui.onNodeWithTag("window").fetchSemanticsNode().boundsInRoot
            val (audio, tabs) = audioBounds
            assertEquals(window.topLeft, audio.topLeft)
            assertEquals(window.width, audio.width, 1f)
            assertEquals(minOf(window.width * 0.9f, window.height * 0.5f), audio.height, 1f)
            assertEquals(audio.bottom, tabs.top, 1f)
        }
        ui.runOnIdle { audioOnly = false }
        assertEquals(videoBounds, paneBounds())
    }

    private fun checkExitLayers(landscapeAudio: Boolean) {
        var exiting by mutableStateOf(false)
        var clicks = 0
        ui.setContent {
            val bounds = if (landscapeAudio) Modifier.size(300.dp, 180.dp) else Modifier.size(180.dp, 300.dp)
            Box(bounds.testTag("stack")) {
                Box(Modifier.fillMaxSize().clickable { clicks++ })
                VideoDetailLayout(
                    isLandscape = landscapeAudio, isExpandedWidth = false, playerOnly = false,
                    audioOnly = landscapeAudio, exiting = exiting, animated = true,
                    player = { Box(it.testTag("player").background(Color.Blue).clickable { error("stale audio tap") }) }
                ) { summary, tabs ->
                    if (landscapeAudio) {
                        Box(summary.fillMaxSize().testTag("summary").background(Color.Green)
                            .clickable { error("stale summary tap") })
                    }
                    LazyColumn(tabs.fillMaxSize().testTag("list")) {
                        item { Box(Modifier.fillParentMaxSize().background(Color.Red).clickable { error("stale tap") }) }
                    }
                }
            }
        }
        val stack = ui.onNodeWithTag("stack")
        // Use the actual pane centers so display cutouts and system bars stay outside the sample.
        val origin = stack.fetchSemanticsNode().boundsInRoot.topLeft
        fun centerOf(tag: String) = ui.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center - origin
        val panes = buildList {
            add(centerOf("list") to Color.Red)
            if (landscapeAudio) {
                add(centerOf("player") to Color.Blue)
                add(centerOf("summary") to Color.Green)
            }
        }
        ui.runOnIdle { exiting = true }
        val pixels = stack.captureToImage().toPixelMap()
        for ((point, color) in panes) {
            assertEquals(color, pixels[point.x.toInt(), point.y.toInt()])
            stack.performTouchInput { click(point) }
        }
        ui.runOnIdle { assertEquals(panes.size, clicks) }
    }

    private fun checkReopen(style: TransitionStyle) {
        val transitions = buildNavTransitions(style, createAnimations(AnimationSpeed.NORMAL))
        lateinit var nav: NavHostController
        var plays = 0
        var opened = 0
        ui.setContent {
            nav = rememberNavController()
            NavigationContainer(nav, animated = transitions.enter != EnterTransition.None) {
                NavHost(
                    nav, startDestination = "list",
                    enterTransition = { transitions.enter },
                    exitTransition = { transitions.exit(this) },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { transitions.popExit }
                ) {
                    composable("list") {
                        Box(Modifier.fillMaxSize().clickable {
                            opened++
                            nav.navigate("video")
                        })
                    }
                    composable("video") { entry ->
                        val pages = LocalPageStack.current
                        val active = pages.current === entry
                        BackHandler(enabled = active) { nav.popBackStack() }
                        VideoDetailLayout(
                            isLandscape = false, isExpandedWidth = false, playerOnly = false, audioOnly = false,
                            exiting = pages.isExiting(entry), animated = pages.animated,
                            player = { modifier ->
                                Box(modifier) {
                                    VideoCoverOverlay(
                                        url = null, title = null, detailLoading = false, waitingForPlay = true,
                                        showCoverImage = true, showBeforeFirstFrame = false, showBuffering = false,
                                        isFull = false, interactive = active, onPlay = { plays++ }
                                    )
                                }
                            }
                        ) { _, tabs ->
                            LazyColumn(tabs.fillMaxSize()) {
                                item { Box(Modifier.fillParentMaxSize().clickable { plays++ }) }
                            }
                        }
                    }
                }
            }
        }
        ui.waitForIdle()
        val clock = ui.mainClock
        clock.autoAdvance = false
        val dispatcher = ui.activity.onBackPressedDispatcher
        ui.onRoot().performTouchInput { click(center) }
        for ((index, delay) in listOf(320L, 80L, 128L, 320L).withIndex()) {
            clock.advanceTimeBy(delay)
            ui.runOnIdle {
                assertEquals("video", nav.currentDestination?.route)
                if (index % 2 == 0) {
                    dispatcher.dispatchOnBackStarted(BackEventCompat(900f, 300f, 0f, BackEventCompat.EDGE_RIGHT))
                    dispatcher.dispatchOnBackProgressed(BackEventCompat(640f, 300f, 0.6f, BackEventCompat.EDGE_RIGHT))
                    dispatcher.onBackPressed()
                } else {
                    nav.popBackStack()
                }
            }
            clock.advanceTimeBy(if (index == 3) 176 else 112)
            ui.runOnIdle { assertEquals("list", nav.currentDestination?.route) }
            ui.onRoot().performTouchInput {
                click(percentOffset(0.5f, if (index == 1) 0.15f else 0.65f))
            }
            ui.runOnIdle {
                assertEquals(0, plays)
                assertEquals(index + 2, opened)
            }
        }
        clock.autoAdvance = true
        ui.onRoot().performTouchInput { click(percentOffset(0.5f, 0.15f)) }
        ui.runOnIdle {
            assertEquals("video", nav.currentDestination?.route)
            assertEquals(1, plays)
        }
    }
}
