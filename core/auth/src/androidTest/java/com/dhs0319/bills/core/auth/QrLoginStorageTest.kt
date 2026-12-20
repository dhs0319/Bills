package com.dhs0319.bills.core.auth

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QrLoginStorageTest {
    @Test
    fun confirmedAccountLeavesGuestModeAndCanBeSwitchedAfterReopening() {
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
                )))
            val result = parseQrPoll(JSONObject().put("code", 0).put("data", data), "")
                as QrPollResult.Confirmed
            store.saveCredential(result.credential.copy(mid = 7))
            store.guestMode = true
            assertNull(store.getSavedCredential())
            store.saveCredential(result.credential)

            val reopened = AuthStore(context)
            assertFalse(reopened.guestMode)
            assertTrue(reopened.getSavedCredential() == result.credential)
            assertEquals(setOf(7L, 42L), reopened.getAllAccounts().map { it.mid }.toSet())
            reopened.switchAccount(7L)
            assertEquals(7L, reopened.mid)
            reopened.switchAccount(42L)
            assertTrue(reopened.getSavedCredential() == result.credential)

            // 旧账号退出晚于切换完成，不能清掉当前登录。
            reopened.removeAccount(7L)
            assertTrue(reopened.getSavedCredential() == result.credential)
            val exported = reopened.exportAllAccounts()
            reopened.guestMode = true
            reopened.removeAccount(42L)
            reopened.guestMode = false
            assertNull(reopened.getSavedCredential())
            assertTrue(reopened.getAllAccounts().isEmpty())
            assertTrue(reopened.importAccounts(exported).single() == result.credential)
            assertTrue(reopened.switchAccount(42L) == result.credential)
        } finally {
            target.deleteSharedPreferences(prefsName)
        }
    }
}
