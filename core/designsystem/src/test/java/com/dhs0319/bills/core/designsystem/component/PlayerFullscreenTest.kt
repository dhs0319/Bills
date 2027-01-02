package com.dhs0319.bills.core.designsystem.component

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerFullscreenTest {
    @Test fun landscapeAndSquareUseLandscapeOrientation() {
        assertTrue(isLandscapeVideo(1920, 1080))
        assertTrue(isLandscapeVideo(1080, 1080))
        assertFalse(isLandscapeVideo(720, 1280))
    }

    @Test fun missingOrInvalidDimensionsKeepCurrentOrientation() {
        assertFalse(isLandscapeVideo(0, 0))
        assertFalse(isLandscapeVideo(1920, 0))
        assertFalse(isLandscapeVideo(0, 1080))
        assertFalse(isLandscapeVideo(1920, -1))
    }
}
