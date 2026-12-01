package com.dhs0319.bills.infra.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerConfigTest {
    @Test
    fun invalidBuffersAreNormalizedToMedia3Constraints() {
        val config = PlayerConfig(
            minBufferMs = -1,
            maxBufferMs = 100,
            playBufferMs = -2,
            rebufferMs = 1_000,
            backBufferMs = -3
        ).normalized()
        assertEquals(1_000, config.minBufferMs)
        assertEquals(1_000, config.maxBufferMs)
        assertEquals(0, config.playBufferMs)
        assertEquals(1_000, config.rebufferMs)
        assertEquals(0, config.backBufferMs)
        assertEquals(config, config.normalized())
    }
}
