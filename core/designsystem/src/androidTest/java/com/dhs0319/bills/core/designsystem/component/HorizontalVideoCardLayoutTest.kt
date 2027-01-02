package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HorizontalVideoCardLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun phoneUsesGridWidth() {
        checkCover(expectedWidth = 120.4f, expectedHeight = 75.25f)
    }

    @Test
    fun tabletMeasuresWidthWhenGridDoesNotProvideIt() {
        checkCover(expectedWidth = 137.2f, expectedHeight = 85.75f, isTablet = true, measureWidth = true)
    }

    @Test
    fun explicitCoverSizeTakesPriority() {
        checkCover(expectedWidth = 160f, expectedHeight = 90f, coverSize = DpSize(160.dp, 90.dp))
    }

    private fun checkCover(
        expectedWidth: Float,
        expectedHeight: Float,
        isTablet: Boolean = false,
        measureWidth: Boolean = false,
        coverSize: DpSize? = null
    ) {
        val width = 296.dp
        compose.setContent {
            HorizontalVideoCard(
                title = "封面尺寸",
                coverUrl = null,
                durationText = null,
                onClick = null,
                modifier = Modifier.width(width),
                isTablet = isTablet,
                cardWidth = if (measureWidth) null else width,
                coverSize = coverSize,
                coverOverlay = { Box(Modifier.matchParentSize().testTag("cover")) }
            ) {}
        }
        val cover = compose.onNodeWithTag("cover").getUnclippedBoundsInRoot()
        assertEquals(expectedWidth, cover.width.value, 1f)
        assertEquals(expectedHeight, cover.height.value, 1f)
    }
}
