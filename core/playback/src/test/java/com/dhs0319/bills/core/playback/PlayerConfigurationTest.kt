package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.PlayerBufferProfile
import com.dhs0319.bills.core.model.PlayerBufferSettings
import com.dhs0319.bills.core.model.PlayerSettingsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerConfigurationTest {
    @Test
    fun everyBufferProfileHasRoomForItsRebufferThreshold() {
        for (profile in PlayerBufferProfile.entries) {
            val config = PlayerSettingsState(buffer = PlayerBufferSettings(profile)).toPlayerConfig()
            assertTrue(config.playBufferMs < config.rebufferMs)
            assertTrue(config.minBufferMs >= config.rebufferMs)
            val live = config.forLive()
            assertEquals(0, live.backBufferMs)
            assertTrue(live.maxBufferMs <= 5_000)
            assertTrue(live.minBufferMs >= live.rebufferMs)
            assertEquals(config.decoderMode, live.decoderMode)
        }
    }
}
