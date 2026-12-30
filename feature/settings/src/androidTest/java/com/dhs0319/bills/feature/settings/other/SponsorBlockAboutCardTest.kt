package com.dhs0319.bills.feature.settings.other

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SponsorBlockAboutCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun opensBiliFlashDropRepository() {
        var opened: String? = null
        val handler = object : UriHandler {
            override fun openUri(uri: String) { opened = uri }
        }
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides handler) {
                MaterialTheme { SponsorBlockAboutCard() }
            }
        }
        compose.onNodeWithText("BiliFlashDrop").assertIsDisplayed()
        compose.onNodeWithText("关于空降助手").performClick()
        compose.runOnIdle { assertEquals("https://github.com/BilibiliSponsorBlock/plugin", opened) }
    }
}
