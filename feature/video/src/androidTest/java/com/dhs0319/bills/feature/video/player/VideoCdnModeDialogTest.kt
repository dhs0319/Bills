package com.dhs0319.bills.feature.video.player

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import com.dhs0319.bills.core.model.VideoCdnMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class VideoCdnModeDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun opensAtSelectedRouteAndCanScrollBackToFirstRoute() {
        val current = VideoCdnMode.entries.last()
        var selected: VideoCdnMode? = null
        compose.setContent {
            MaterialTheme {
                VideoCdnModeDialog(current, onDismiss = {}, onSelect = { selected = it })
            }
        }
        compose.onNodeWithText(current.label).assertIsDisplayed().assertIsSelected()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.onNodeWithText(VideoCdnMode.BaseUrl.label).performClick()
        compose.runOnIdle { assertEquals(VideoCdnMode.BaseUrl, selected) }
    }
}
