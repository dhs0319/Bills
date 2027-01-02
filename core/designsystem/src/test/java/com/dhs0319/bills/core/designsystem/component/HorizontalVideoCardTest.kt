package com.dhs0319.bills.core.designsystem.component

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class HorizontalVideoCardTest {
    @Test
    fun regularCoversUseSixteenByTenWithDeviceSpecificWidths() {
        // 扣除两侧内边距后剩 400dp，手机和平板分别分配 172dp 和 196dp 给封面。
        assertEquals(123.5.dp, horizontalVideoCardSkeletonHeight(416.dp))
        assertEquals(138.5.dp, horizontalVideoCardSkeletonHeight(416.dp, isTablet = true))
    }

    @Test
    fun compactCoversKeepTheirWidthLimitAndAlignmentRules() {
        assertEquals(97.dp, horizontalVideoCardSkeletonHeight(416.dp, compact = true))
        assertEquals(
            106.dp,
            horizontalVideoCardSkeletonHeight(416.dp, compact = true, alignCoverToContent = true)
        )
    }

    @Test
    fun narrowCardsStillReserveEnoughSpaceForText() {
        assertEquals(90.dp, horizontalVideoCardSkeletonHeight(240.dp))
    }
}
