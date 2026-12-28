package com.dhs0319.bills.infra.network

import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.common.UserAgentBuilder
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.*
import org.junit.Test

class BiliRestProfileTest {
    @Test
    fun onlySuccessfulLoginReadsAllSetCookieHeadersFromTheOriginalEndpoint() {
        val request = Request.Builder().url("https://login.example.org/confirm").build()
        val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .addHeader("Set-Cookie", "first=test; Expires=Wed, 09 Jun 2038 10:18:14 GMT; Path=/")
            .addHeader("set-cookie", "second=test; Path=/")
            .build()
        assertEquals(listOf("first", "second"), response.loginCookies(request.url, 0).map { it.name })
        for (code in listOf(86039, 86090, 86038, -1)) {
            assertTrue(response.loginCookies(request.url, code).isEmpty())
        }
        val otherUrl = request.url.newBuilder().host("other.example.org").build()
        assertThrows(BiliApiException::class.java) { response.loginCookies(otherUrl, 0) }
        assertThrows(BiliApiException::class.java) {
            response.newBuilder().code(403).build().loginCookies(request.url, 0)
        }
        val insecure = request.newBuilder().url("http://login.example.org/confirm").build()
        assertThrows(BiliApiException::class.java) {
            response.newBuilder().request(insecure).build().loginCookies(insecure.url, 0)
        }
    }

    @Test
    fun onlySignedBusinessCallsUsingThisSessionCanTriggerChecks() {
        val session = AuthSession(42L, "test-only", false)
        val params = mapOf("access_key" to session.accessToken)
        assertSame(session, session.forLoginCheck(BiliRestProfile.APP, params))
        assertNull(session.forLoginCheck(BiliRestProfile.HD_LOGIN, params))
        assertNull(session.forLoginCheck(BiliRestProfile.APP, emptyMap()))
        assertNull(session.forLoginCheck(BiliRestProfile.APP, params + ("from_access_key" to session.accessToken)))
        assertNull(session.forLoginCheck(BiliRestProfile.APP, mapOf("access_key" to "different")))
        assertTrue(BiliApiException(-101, "").isLoginRejection)
        assertTrue(BiliApiException(-2, "鉴权失败，请联系账号组").isLoginRejection)
        assertFalse(BiliApiException(-500, "服务器错误").isLoginRejection)
    }

    @Test
    fun loginHeadersAreAnonymousAndVerificationUsesTheCandidate() {
        val current = AuthSession(42L, "old-test", false)
        val pending = AuthSession(7L, "new-test", true)
        assertEquals(0L, BiliRestProfile.HD_LOGIN.headerMid(current, null))
        assertThrows(IllegalStateException::class.java) {
            BiliRestProfile.HD_LOGIN.headerMid(current, current.accessToken)
        }
        assertEquals(7L, pending.appProfile.headerMid(pending, pending.accessToken))
        assertThrows(IllegalStateException::class.java) {
            pending.appProfile.headerMid(current, pending.accessToken)
        }
    }

    @Test
    fun businessProfileFollowsAccountAndKeepsLoginSeparate() {
        val hd = AuthSession(42L, "test-only", true)
        val phone = AuthSession(42L, "test-only", false)
        assertSame(BiliRestProfile.HD, hd.appProfile)
        assertSame(BiliRestProfile.APP, phone.appProfile)
        assertFalse(hd.appProfile.isLogin)
        assertFalse(phone.appProfile.isLogin)
        assertTrue(BiliRestProfile.HD_LOGIN.isLogin)
        assertEquals(BiliRestProfile.HD_LOGIN.channel, hd.appProfile.channel)
        assertEquals(BiliRestProfile.HD_LOGIN.mobiApp, hd.appProfile.mobiApp)
        assertEquals(BiliRestProfile.HD_LOGIN.build, hd.appProfile.build)
        assertSame(BiliRestProfile.HD, hd.feedProfile)
        assertSame(BiliRestProfile.FEED, phone.feedProfile)
        assertSame(BiliRestProfile.FEED, AuthSession(0L, "", false).feedProfile)
        for (session in listOf(hd, phone)) {
            val ua = UserAgentBuilder.buildGrpcUserAgent("model", "os", session.isHd)
            val profile = session.appProfile
            assertTrue(ua.contains("mobi_app/${profile.mobiApp} "))
            assertTrue(ua.contains("build/${profile.build} channel/${profile.channel} "))
        }
    }
}
