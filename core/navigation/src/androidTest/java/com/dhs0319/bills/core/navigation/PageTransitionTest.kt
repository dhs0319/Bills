package com.dhs0319.bills.core.navigation

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PageTransitionTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private lateinit var nav: NavHostController
    private var animated by mutableStateOf(true)
    private var opened = 0
    private var detailClicks = 0
    private var mounts = 0

    private fun showList() {
        ui.setContent {
            nav = rememberNavController()
            NavigationContainer(nav, animated) {
                NavHost(
                    nav, startDestination = "list",
                    enterTransition = { if (animated) fadeIn(tween(300)) else EnterTransition.None },
                    exitTransition = { if (animated) ExitTransition.KeepUntilTransitionsFinished else ExitTransition.None },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = {
                        if (animated) fadeOut(tween(250, easing = LinearEasing)) else ExitTransition.None
                    }
                ) {
                    billsPage("list") {
                        Box(Modifier.fillMaxSize().background(Color.Black).testTag("list").clickable {
                            opened++
                            nav.navigate("item/7")
                        })
                    }
                    billsPage("item/{id}", listOf(navArgument("id") { type = NavType.IntType })) { entry ->
                        assertEquals(7, entry.arguments?.getInt("id"))
                        DisposableEffect(Unit) {
                            mounts++
                            onDispose { }
                        }
                        LazyColumn(Modifier.fillMaxSize().testTag("detail")) {
                            item {
                                Box(Modifier.fillParentMaxSize().background(Color.Red).clickable { detailClicks++ })
                            }
                        }
                    }
                }
            }
        }
        ui.waitForIdle()
    }

    private fun tap() = ui.onRoot().performTouchInput { click(center) }

    @Test fun poppedPageStillDrawsWhileTheListAcceptsRapidReopens() {
        showList()
        ui.mainClock.autoAdvance = false
        tap()
        for ((index, wait) in listOf(400L, 128L, 400L, 80L).withIndex()) {
            ui.mainClock.advanceTimeBy(wait)
            val old = ui.runOnIdle { nav.currentBackStackEntry }
            ui.runOnIdle { nav.popBackStack() }
            ui.mainClock.advanceTimeBy(64)
            ui.onNodeWithTag("detail").assertDoesNotExist()
            if (index == 0) {
                val pixels = ui.onRoot().captureToImage().toPixelMap()
                val color = pixels[pixels.width / 2, pixels.height / 2]
                assertTrue("Expected fading red, got $color", color.red in 0.4f..0.99f && color.green < 0.05f)
            }
            tap()
            ui.runOnIdle {
                assertNotSame(old, nav.currentBackStackEntry)
                assertEquals(index + 2, opened)
                assertEquals(0, detailClicks)
            }
        }
        ui.mainClock.autoAdvance = true
        tap()
        ui.runOnIdle { assertEquals(1, detailClicks) }
    }

    private fun previewBack() {
        showList()
        tap()
        val dispatcher = ui.activity.onBackPressedDispatcher
        ui.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(900f, 300f, 0f, BackEventCompat.EDGE_RIGHT)) }
        ui.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(600f, 300f, 0.5f, BackEventCompat.EDGE_RIGHT)) }
        ui.onNodeWithTag("list").assertExists()
        ui.onNodeWithTag("detail").assertExists()
    }

    @Test fun cancelledBackPreviewKeepsTheOriginalPageInteractive() {
        previewBack()
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        tap()
        ui.runOnIdle {
            assertEquals(1, detailClicks)
            assertEquals(1, mounts)
        }
    }

    @Test fun committedBackPreviewLetsTheNextTapOpenANewEntry() {
        previewBack()
        ui.mainClock.autoAdvance = false
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.mainClock.advanceTimeBy(64)
        ui.onNodeWithTag("detail").assertDoesNotExist()
        tap()
        ui.runOnIdle {
            assertEquals(2, opened)
            assertEquals(0, detailClicks)
        }
        ui.mainClock.autoAdvance = true
    }

    @Test fun poppingADuplicateRouteKeepsTheUnderlyingEntryInteractive() {
        showList()
        tap()
        val first = ui.runOnIdle { nav.currentBackStackEntry }
        ui.runOnIdle { nav.navigate("item/7") }
        ui.runOnIdle { assertNotSame(first, nav.currentBackStackEntry) }
        ui.mainClock.autoAdvance = false
        ui.runOnIdle { nav.popBackStack() }
        ui.mainClock.advanceTimeBy(64)
        ui.onNodeWithTag("detail").assertExists()
        tap()
        ui.runOnIdle {
            assertSame(first, nav.currentBackStackEntry)
            assertEquals(1, detailClicks)
        }
        ui.mainClock.autoAdvance = true
    }

    @Test fun disablingAnimationsInPlacePreservesThePageAndSkipsExitDrawing() {
        showList()
        tap()
        ui.runOnIdle { animated = false }
        tap()
        ui.runOnIdle {
            assertEquals(1, mounts)
            assertEquals(1, detailClicks)
            nav.popBackStack()
        }
        ui.onNodeWithTag("detail").assertDoesNotExist()
        tap()
        ui.runOnIdle { assertEquals(2, opened) }
    }
}
