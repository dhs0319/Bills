package com.dhs0319.bills.core.feed

import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.infra.network.feedProfile
import com.dhs0319.bills.core.settings.FeedRequestSettings
import com.dhs0319.bills.infra.network.BiliRestProfile
import org.junit.Assert.*
import org.junit.Test

class FeedParamsTest {
    private val defaults = FeedRequestSettings(
        personalizedRcmd = true, lessonsMode = false, teenagersMode = false, teenagersAge = 12
    )

    @Test
    fun feedUsesTabletClientWithoutChangingNormalAppRequests() {
        val profile = AuthSession(0L, "", false).feedProfile
        assertSame(BiliRestProfile.FEED, profile)
        assertSame(profile, AuthSession(7L, "test-only", false).feedProfile)
        assertSame(BiliRestProfile.HD, AuthSession(7L, "test-only", true).feedProfile)
        assertEquals("android_hd", profile.mobiApp)
        assertEquals("android_hd", profile.appKeyName)
        assertEquals("android", BiliRestProfile.APP.mobiApp)
        assertFalse("mobi_app" in feedParams(0, defaults, null))
    }

    @Test
    fun firstPageAndAppendUseAppPageNumbers() {
        for (page in 0..2) {
            val params = feedParams(page, defaults, null)
            assertEquals(page.toString(), params["idx"])
            assertEquals((page == 0).toString(), params["pull"])
            assertEquals("8", params["flush"])
            assertEquals("0", params["disable_rcmd"])
            assertFalse("ps" in params)
            assertFalse("interest_id" in params)
            assertFalse("lessons_mode" in params)
            assertFalse("teenagers_mode" in params)
            assertFalse("teenagers_age" in params)
        }
    }

    @Test
    fun interestAndUserPreferencesAreIndependent() {
        val settings = defaults.copy(personalizedRcmd = false, lessonsMode = true, teenagersMode = true)
        val first = feedParams(0, settings, FeedInterest(1, "test", "2"))
        assertEquals("1", first["interest_id"])
        assertEquals("test", first["interest_result"])
        assertEquals("2", first["interest_pos_ids"])
        val next = feedParams(1, settings, null)
        assertFalse(next.keys.any { it.startsWith("interest_") })
        for (params in listOf(first, next)) {
            assertEquals("1", params["disable_rcmd"])
            assertEquals("1", params["lessons_mode"])
            assertEquals("1", params["teenagers_mode"])
            assertEquals("12", params["teenagers_age"])
        }
    }
}
