package com.dhs0319.bills.infra.network

import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.common.UserAgentBuilder
import org.junit.Assert.*
import org.junit.Test

class BiliRestProfileTest {
    @Test
    fun onlySignedBusinessCallsUsingThisSessionCanTriggerChecks() {
        val session = AuthSession(42L, "test-only", false)
        val params = mapOf("access_key" to session.accessToken)
        assertSame(session, session.forLoginCheck(BiliRestProfile.APP, params))
        assertNull(session.forLoginCheck(BiliRestProfile.SMS, params))
        assertNull(session.forLoginCheck(BiliRestProfile.QR_LOGIN, params))
        assertNull(session.forLoginCheck(BiliRestProfile.APP, emptyMap()))
        assertNull(session.forLoginCheck(BiliRestProfile.APP, params + ("from_access_key" to session.accessToken)))
        assertNull(session.forLoginCheck(BiliRestProfile.APP, mapOf("access_key" to "different")))
        assertTrue(BiliApiException(-101, "").isLoginRejection)
        assertTrue(BiliApiException(-2, "鉴权失败，请联系账号组").isLoginRejection)
        assertFalse(BiliApiException(-500, "服务器错误").isLoginRejection)
    }

    @Test
    fun businessProfileFollowsAccountAndKeepsLoginSeparate() {
        val hd = AuthSession(42L, "test-only", true)
        val phone = AuthSession(42L, "test-only", false)
        assertSame(BiliRestProfile.HD, hd.appProfile)
        assertSame(BiliRestProfile.APP, phone.appProfile)
        assertFalse(hd.appProfile.isLogin)
        assertFalse(phone.appProfile.isLogin)
        assertTrue(BiliRestProfile.QR_LOGIN.isLogin)
        assertTrue(BiliRestProfile.SMS.isLogin)
        assertEquals(BiliRestProfile.QR_LOGIN.channel, hd.appProfile.channel)
        assertEquals(BiliRestProfile.QR_LOGIN.mobiApp, hd.appProfile.mobiApp)
        assertEquals(BiliRestProfile.SMS.mobiApp, phone.appProfile.mobiApp)
        for (session in listOf(hd, phone)) {
            val ua = UserAgentBuilder.buildGrpcUserAgent("model", "os", session.isHd)
            val profile = session.appProfile
            assertTrue(ua.contains("mobi_app/${profile.mobiApp} "))
            assertTrue(ua.contains("build/${profile.build} channel/${profile.channel} "))
        }
    }
}
