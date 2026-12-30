package com.dhs0319.bills.core.auth

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import com.dhs0319.bills.core.model.User
import com.dhs0319.bills.core.model.LoginPlatform
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QrLoginStorageTest {
    @Test
    fun smsChallengeUrlPreservesTheOriginalAttempt() = runBlocking {
        val session = SmsLoginSession("test", 86, "test", Any())
        val data = JSONObject().put("recaptcha_url", "https://example.invalid/?gee_gt=test&gee_challenge=a%2Bb")
        val response = JSONObject().put("code", 0).put("data", data)
        val challenge = session.parseResponse(response) { error("无需预校验") } as SmsCodeResult.Challenge
        assertSame(session, challenge.session)
        assertEquals("a+b", challenge.state.challenge)
    }

    @Test
    fun confirmedAccountLeavesGuestModeAndCanBeSwitchedAfterReopening() = runBlocking {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsName = "qr_login_test_${System.nanoTime()}"
        val context = object : ContextWrapper(target) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                target.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        }
        try {
            val store = AuthStore(context)
            val data = JSONObject()
                .put("mid", 42)
                .put("access_token", "test-only")
                .put("refresh_token", "test-only")
                .put("expires_in", 7200)
                .put("cookie_info", JSONObject().put("cookies", JSONArray().put(
                    JSONObject().put("name", "SESSDATA").put("value", "test-only")
                ).put(JSONObject().put("name", "bili_jct").put("value", "test-only"))))
            val result = parseQrPoll(JSONObject().put("code", 0).put("data", data), "")
                as QrPollResult.Confirmed
            store.saveCredential(result.credential.copy(mid = 7, platform = LoginPlatform.ANDROID), region = "first")
            store.guestMode = true
            assertEquals("", store.session.legalRegion)
            assertNull(store.getSavedCredential())
            assertFalse(store.session.isHd)
            store.saveCredential(result.credential, region = "second")

            val reopened = AuthStore(context)
            assertFalse(reopened.guestMode)
            assertTrue(reopened.session.isHd)
            val first = reopened.session
            assertEquals("second", first.legalRegion)
            val user = User(42, "校验通过", "avatar", sign = "签名", level = 5, coins = 42.5)
            reopened.saveCredential(result.credential, user)
            assertFalse(reopened.expireAccount(first))
            assertNotSame(first.cacheKey, reopened.session.cacheKey)
            assertEquals("校验通过", reopened.getUserInfo()?.name)
            assertTrue(reopened.getSavedCredential() == result.credential)
            assertEquals(setOf(7L, 42L), reopened.getAllAccounts().map { it.mid }.toSet())
            val profiles = reopened.accountProfiles
            assertNull(profiles.value)
            reopened.loadAccountProfiles()
            assertEquals(setOf(7L, 42L), profiles.value?.keys)
            assertEquals(AccountProfile(user.name, user.avatar), profiles.value?.get(42L))
            assertNull(profiles.value?.get(7L))
            // 账号列表不变时，「我的」仍需读到最新的完整资料。
            val before = profiles.value
            val refreshed = user.copy(sign = "新签名", level = 6, coins = 46.5, following = 17, follower = 23, dynamic = 4)
            reopened.saveUserInfo(refreshed)
            assertSame(before, profiles.value)
            assertEquals(refreshed, reopened.getUserInfo())
            assertEquals(refreshed, AuthStore(context).getUserInfo())
            reopened.saveUserInfo(User(42, "测试账号", ""))
            val snapshot = profiles.value
            assertEquals("测试账号", snapshot?.get(42L)?.name)
            assertTrue(reopened.matchesAccount(42L, result.credential.accessToken))
            assertFalse(reopened.matchesAccount(42L, "obsolete-test-only"))
            reopened.switchAccount(7L)
            assertEquals(7L, reopened.mid)
            assertEquals("first", reopened.session.legalRegion)
            assertFalse(reopened.session.isHd)
            reopened.switchAccount(42L)
            assertEquals("", reopened.session.legalRegion)
            assertSame(snapshot, profiles.value)
            assertTrue(reopened.getSavedCredential() == result.credential)

            // 旧账号退出晚于切换完成，不能清掉当前登录。
            reopened.removeAccount(7L)
            assertEquals(setOf(42L), profiles.value?.keys)
            assertTrue(reopened.getSavedCredential() == result.credential)
            val exported = reopened.exportAllAccounts()
            reopened.guestMode = true
            reopened.removeAccount(42L)
            assertTrue(profiles.value!!.isEmpty())
            reopened.guestMode = false
            assertNull(reopened.getSavedCredential())
            assertTrue(reopened.getAllAccounts().isEmpty())
            assertTrue(reopened.importAccounts(exported).single() == result.credential)
            assertEquals(setOf(42L), profiles.value?.keys)
            assertNull(profiles.value?.get(42L))
            reopened.saveCredential(result.credential.copy(mid = 7))
            assertEquals(setOf(7L, 42L), profiles.value?.keys)
            assertTrue(reopened.switchAccount(42L) == result.credential)
            assertTrue(reopened.session.isHd)
            val legacy = JSONArray(exported)
            legacy.getJSONObject(0).remove("login_platform")
            val legacyAccount = reopened.importAccounts(legacy.toString()).single()
            assertEquals(LoginPlatform.UNKNOWN, legacyAccount.platform)
            reopened.switchAccount(42L)
            assertFalse(reopened.session.isHd)
            assertEquals(LoginPlatform.UNKNOWN, AuthStore(context).getSavedCredential()?.platform)
            assertTrue(reopened.session.legacyPlatform)
            assertTrue(AuthStore(context).session.legacyPlatform)
            val old = reopened.session
            val sms = parseLoginCredential(JSONObject()
                .put("token_info", data)
                .put("cookie_info", data.getJSONObject("cookie_info")))
            reopened.saveCredential(sms, User(42, "重新登录", ""))
            assertTrue(AuthStore(context).session.isHd)
            assertFalse(reopened.expireAccount(old))
            assertFalse(reopened.session.legacyPlatform)
            assertTrue(AuthStore(context).session.isHd)

            val active = reopened.session
            assertTrue(reopened.expireAccount(active))
            assertFalse(reopened.expireAccount(active))
            assertFalse(reopened.expireAccount(reopened.session))
            assertEquals(0L, reopened.mid)
            assertTrue(reopened.guestMode)
            assertNull(reopened.getSavedCredential())
            assertNull(reopened.getUserInfo(42L))
            assertEquals(setOf(7L), profiles.value?.keys)
            val afterExpiry = AuthStore(context)
            assertEquals(0L, afterExpiry.mid)
            assertEquals(listOf(7L), afterExpiry.getAllAccounts().map { it.mid })
            assertNotNull(afterExpiry.switchAccount(7L))
            assertFalse(afterExpiry.expireAccount(active))
            assertEquals(7L, afterExpiry.mid)
            val beforeImport = afterExpiry.session
            val replacement = JSONArray(afterExpiry.exportAllAccounts())
            replacement.getJSONObject(0).put("access_token", "replacement-test-only")
            afterExpiry.importAccounts(replacement.toString())
            assertFalse(afterExpiry.expireAccount(beforeImport))
            assertTrue(afterExpiry.matchesAccount(7L, "replacement-test-only"))
        } finally {
            target.deleteSharedPreferences(prefsName)
        }
    }
}
