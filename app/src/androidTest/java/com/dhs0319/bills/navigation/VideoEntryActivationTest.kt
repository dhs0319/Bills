package com.dhs0319.bills.navigation

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.animation.EnterTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.dhs0319.bills.core.designsystem.theme.AnimationSpeed
import com.dhs0319.bills.core.designsystem.theme.TransitionStyle
import com.dhs0319.bills.core.designsystem.theme.buildNavTransitions
import com.dhs0319.bills.core.designsystem.theme.createAnimations
import com.dhs0319.bills.core.model.StreamPlaybackTarget
import com.dhs0319.bills.core.model.VideoTarget
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class VideoEntryActivationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var navController: NavHostController
    private val currentTarget = MutableStateFlow<StreamPlaybackTarget?>(video(1))
    private val activations = mutableListOf<Boolean>()

    @Test
    fun committingPredictiveBackReactivatesVideoWhenSessionStaysEmpty() {
        openSpaceAndSecondVideo(keepSecondVideo = false)
        previewBackToFirstVideo()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.runOnIdle {
            assertEquals("firstVideo", navController.currentDestination?.route)
            assertEquals(listOf(false), activations)
        }
    }

    @Test
    fun committingPredictiveBackReactivatesVideoWhenMiniPlayerRetainsSecondVideo() {
        openSpaceAndSecondVideo(keepSecondVideo = true)
        previewBackToFirstVideo()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.runOnIdle {
            assertEquals("firstVideo", navController.currentDestination?.route)
            assertEquals(listOf(true), activations)
        }
    }

    @Test
    fun cancellingPredictiveBackDoesNotActivatePreviewedVideo() {
        openSpaceAndSecondVideo(keepSecondVideo = true)
        previewBackToFirstVideo()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.dispatchOnBackCancelled() }

        compose.runOnIdle {
            assertEquals("space", navController.currentDestination?.route)
            assertEquals(video(2), currentTarget.value)
            assertTrue(activations.isEmpty())
        }
    }

    @Test
    fun poppingSpaceNormallyReactivatesVideoWithSecondVideoStillInMiniPlayer() {
        openSpaceAndSecondVideo(keepSecondVideo = true)
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { navController.popBackStack() }
        compose.mainClock.advanceTimeBy(96)
        compose.runOnIdle { assertTrue(activations.isEmpty()) }
        compose.mainClock.advanceTimeBy(112)
        compose.runOnIdle {
            assertEquals("firstVideo", navController.currentDestination?.route)
            assertEquals(listOf(true), activations)
        }
        compose.mainClock.autoAdvance = true
    }

    private fun openSpaceAndSecondVideo(keepSecondVideo: Boolean) {
        val transitions = buildNavTransitions(TransitionStyle.SHARED_AXIS_Z, createAnimations(AnimationSpeed.NORMAL))
        compose.setContent {
            navController = rememberNavController()
            NavHost(
                navController, startDestination = "firstVideo",
                enterTransition = { transitions.enter },
                exitTransition = { transitions.exit(this) },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { transitions.popExit }
            ) {
                composable("firstVideo") { entry ->
                    ObserveActiveVideoEntry(entry, navController, currentTarget) { activations += it }
                    Box(Modifier.fillMaxSize().testTag("firstVideo"))
                }
                composable("space") { Box(Modifier.fillMaxSize().testTag("space")) }
                composable("secondVideo") { Box(Modifier.fillMaxSize().testTag("secondVideo")) }
            }
        }
        compose.runOnIdle {
            assertEquals(listOf(true), activations)
            navController.navigate("space")
        }
        compose.runOnIdle {
            currentTarget.value = video(2)
            navController.navigate("secondVideo")
        }
        compose.runOnIdle {
            navController.popBackStack()
            if (!keepSecondVideo) currentTarget.value = null
            activations.clear()
        }
        compose.onNodeWithTag("space").assertExists()
    }

    private fun previewBackToFirstVideo() {
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 100f, 0f, BackEventCompat.EDGE_LEFT))
        }
        compose.runOnIdle {
            dispatcher.dispatchOnBackProgressed(BackEventCompat(80f, 100f, 0.5f, BackEventCompat.EDGE_LEFT))
        }
        compose.onNodeWithTag("firstVideo").assertExists()
        compose.runOnIdle {
            assertEquals("space", navController.currentDestination?.route)
            assertTrue(activations.isEmpty())
        }
    }

    private fun video(aid: Long) = StreamPlaybackTarget.Video(VideoTarget.Ugc(aid, cid = aid))
}
