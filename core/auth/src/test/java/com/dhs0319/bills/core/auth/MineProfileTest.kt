package com.dhs0319.bills.core.auth

import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.common.LoginCheck
import com.dhs0319.bills.core.model.User
import com.dhs0319.bills.infra.network.BiliApiException
import com.dhs0319.bills.infra.network.requireApiSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class MineProfileTest {
    private val user = User(42, "测试", "", sign = "签名")
    private val session = MineProfileSession(user.mid)

    @Test
    fun onlyVerifiedCurrentLoginCanReplaceAccount() = runTest {
        var saved: User? = null
        suspend fun reject(current: Boolean = true, load: suspend () -> User?) {
            try {
                verifyLogin(user.mid, load, { current }) { saved = it }
                fail("不能接受未验证的账号")
            } catch (_: LoginValidationException) {
                assertNull(saved)
            }
        }
        reject { null }
        reject { user.copy(mid = 7) }
        reject { throw BiliApiException(-101, "") }
        reject { throw IOException() }
        reject { delay(9_000); user }
        reject(false) { user }
        verifyLogin(user.mid, { user }, { true }) { saved = it }
        assertSame(user, saved)
    }

    @Test
    fun accountChangeBeforeOrDuringVerificationDiscardsResult() = runTest {
        for (changedBefore in listOf(true, false)) {
            var current = !changedBefore
            var requests = 0
            try {
                verifyLogin(user.mid, {
                    requests++
                    current = false
                    user
                }, { current }) { fail("旧登录不能覆盖当前账号") }
                fail("账号切换后必须丢弃结果")
            } catch (_: LoginValidationException) {
                assertEquals(if (changedBefore) 0 else 1, requests)
            }
        }
    }

    @Test
    fun cachedSignatureIsNeverSharedBetweenAccounts() {
        val mine = user.copy(sign = "")
        assertSame(mine, mine.withCachedSign(user.copy(mid = 7)))
        assertEquals(user, mine.withCachedSign(user))
    }

    @Test
    fun cancelledLoginDoesNotReplaceAccount() = runTest {
        try {
            verifyLogin(user.mid, { throw CancellationException() }, { true }) { fail() }
            fail("取消必须透传")
        } catch (_: CancellationException) {
            // 取消后不写入本地账号。
        }
    }

    @Test
    fun verifiedLoginSuppliesStatsWithoutAnotherRequest() = runTest {
        val verified = MineProfileSession(user.mid, user)
        val result = verified.resolve({ error("重复请求") }, { error("重复请求") }, null)
        assertEquals(MineProfile(user, hasStats = true), result)
    }

    @Test
    fun profileParsesBothCoinFieldsAndMinimalGuestResponse() {
        val data = JSONObject().put("mid", 0)
        assertNull(parseAccountInfo(data))
        assertNull(parseAccountInfo(JSONObject().put("mid", user.mid)))
        data.put("mid", user.mid).put("name", user.name).put("face", "")
        assertEquals(12.5, parseAccountInfo(data.put("coin", 12.5))!!.coins, 0.0)
        data.remove("coin")
        assertEquals(0.0, parseAccountInfo(data.put("coins", 0))!!.coins, 0.0)
    }

    @Test
    fun malformedMineIsNotATrustworthyGuestResponse() {
        assertNull(parseMineInfo(JSONObject().put("mid", 0)))
        assertNull(parseMineInfo(JSONObject().put("mid", "0")))
        for (data in listOf(JSONObject(), JSONObject().put("mid", user.mid), JSONObject().put("mid", "bad"))) {
            assertThrows(IllegalStateException::class.java) { parseMineInfo(data) }
        }
    }

    @Test
    fun mineStatsAndCachedSignatureSurviveWithoutAnotherRequest() = runTest {
        val mine = user.copy(sign = "", following = 12)
        val result = session.resolve({ mine }, { fail("不应重复请求"); user }, user)
        assertEquals(MineProfile(user.copy(following = 12), hasStats = true), result)
    }

    @Test
    fun expiryRequiresConfirmationAndKeepsAWorkingLogin() = runTest {
        val error = BiliApiException(-2, "鉴权失败，请联系账号组")
        assertNull(session.resolve({ null }, { throw BiliApiException(-101, "") }, user))
        assertNull(session.resolve({ throw error }, { throw error }, user))
        assertEquals(MineProfile(user), session.resolve({ throw error }, { user }, null))
        assertEquals(MineProfile(user), session.resolve({ null }, { user }, null))
        assertEquals(MineProfile(user, hasStats = true),
            session.resolve({ user }, { error("不应追加请求") }, user, LoginCheck.REJECTED))
    }

    @Test
    fun legacyPlatformAloneDoesNotInvalidatePhoneLoginOrChangeRequestProfile() = runTest {
        val phone = AuthSession(user.mid, "test-only", false, legacyPlatform = true)
        assertFalse(phone.isHd)
        val result = session.resolve({ user }, { error("不应追加请求") }, null, legacyPlatform = phone.legacyPlatform)
        assertEquals(MineProfile(user, hasStats = true), result)
        assertEquals(MineProfile(user), session.resolve({ null }, { user }, null, legacyPlatform = true))
        assertEquals(result, session.resolve({ user }, { error("不应追加请求") }, user, LoginCheck.SUSPECTED, true))
    }

    @Test
    fun legacyUnreadFailureRequiresASecondGuestResponse() = runTest {
        val account = AuthSession(user.mid, "test-only", false, legacyPlatform = true)
        account.requestLoginCheck(LoginCheck.SUSPECTED)
        assertEquals(MineProfile(user), session.resolve({ null }, { user }, null))
        var checks = 0
        val expired = session.awaitExpiry(account, { true }, {
            checks++
            null
        }, { error("不应重复请求基础资料") })
        assertEquals(1, checks)
        assertTrue(expired)
    }

    @Test
    fun expiredSessionOnlyPromptsOnceAndManualLogoutIsSilent() {
        val expired = MineProfileSession(0L, expired = true)
        assertEquals(MineProfile(expired = true), expired.guestProfile())
        assertEquals(MineProfile(), expired.guestProfile())
        assertEquals(MineProfile(), MineProfileSession(0L).guestProfile())
    }

    @Test
    fun failedRecheckCannotTurnAnOldGuestResultIntoExpiry() = runTest {
        assertNotNull(session.resolve({ null }, { user }, null))
        assertNotNull(session.resolve({ throw IOException() }, { error("重复") }, user, LoginCheck.SUSPECTED, true))
        assertNotNull(session.resolve({ null }, { user }, user, LoginCheck.SUSPECTED, true))
    }

    @Test
    fun unknownGrpcErrorAloneCannotExpireAnAccount() = runTest {
        for (legacy in listOf(false, true)) {
            val login = MineProfileSession(user.mid)
            assertEquals(MineProfile(user), login.resolve({ null }, { user }, user, LoginCheck.SUSPECTED, legacy))
            assertEquals(MineProfile(user, hasStats = true),
                login.resolve({ user }, { error("重复") }, user, LoginCheck.SUSPECTED, legacy))
        }
    }

    @Test
    fun explicitBusinessRejectionBypassesCachedProfileAndCoalescesFailures() = runTest {
        val account = AuthSession(user.mid, "test-only", false, legacyPlatform = true)
        account.requestLoginCheck(LoginCheck.SUSPECTED)
        val response = JSONObject().put("code", -2).put("message", "鉴权失败，请联系账号组")
        repeat(5) {
            val failure = assertThrows(BiliApiException::class.java) { response.requireApiSuccess(account) }
            assertEquals(-2, failure.code)
        }
        var requests = 0
        val expired = withTimeoutOrNull(1000) {
            MineProfileSession(user.mid, user).awaitExpiry(account, { true }, {
                requests++
                null
            }, { error("基础资料不能覆盖业务拒绝") })
        }
        assertEquals(1, requests)
        assertEquals(true, expired)
        assertNull(withTimeoutOrNull(100) { account.loginChecks.first() })
    }

    @Test
    fun errorsAndMismatchesAreNotExpiryEvidence() = runTest {
        for (e in listOf(BiliApiException(-500, ""), IOException(), IllegalStateException())) {
            assertEquals(MineProfile(user), session.resolve({ null }, { throw e }, user))
            for (reason in LoginCheck.entries) {
                assertEquals(MineProfile(user), session.resolve({ throw e }, { error("重复") }, user, reason))
            }
        }
        assertEquals(MineProfile(user), session.resolve({ null }, { user.copy(mid = 99) }, user))
        assertEquals(MineProfile(user), session.resolve({ user.copy(mid = 99) }, { error("不应复核") }, user))
    }

    @Test
    fun successfulCheckAndLateRejectionAfterSameAccountLoginDoNotExpire() = runTest {
        val account = AuthSession(user.mid, "test-only", true)
        account.requestLoginCheck(LoginCheck.SUSPECTED)
        assertNull(withTimeoutOrNull(100) { session.awaitExpiry(account, { true }, { user }) { error("不应追加请求") } })

        val next = AuthSession(user.mid, "test-only", false)
        var current = next
        next.requestLoginCheck(LoginCheck.REJECTED)
        val result = MineProfileSession(user.mid).awaitExpiry(next, { current === next }, {
            current = AuthSession(user.mid, "test-only", true)
            throw BiliApiException(-101, "")
        }, { error("不应追加请求") })
        assertFalse(result)
    }

    @Test
    fun serverErrorAndLoginCandidateNeverStartBusinessRecheck() = runTest {
        val account = AuthSession(user.mid, "test-only", false)
        val success = JSONObject().put("code", 0)
        assertSame(success, success.requireApiSuccess(account))
        assertThrows(BiliApiException::class.java) { JSONObject().put("code", -500).requireApiSuccess(account) }
        assertThrows(BiliApiException::class.java) { JSONObject().put("code", -101).requireApiSuccess(null) }
        assertNull(withTimeoutOrNull(100) { account.loginChecks.first() })
    }

    @Test
    fun repeatedFailuresAreCoalescedAndSignalsStayWithOriginalSession() = runTest {
        val old = AuthSession(user.mid, "test-only", true)
        val fresh = AuthSession(user.mid, "test-only", false)
        val guest = AuthSession(0L, "", false)
        old.requestLoginCheck(LoginCheck.SUSPECTED)
        assertEquals(LoginCheck.SUSPECTED, old.loginChecks.first())
        repeat(10) { old.requestLoginCheck(LoginCheck.SUSPECTED) }
        guest.requestLoginCheck(LoginCheck.SUSPECTED)
        for (account in listOf(old, fresh, guest)) {
            assertNull(withTimeoutOrNull(10) { account.loginChecks.first() })
        }
        fresh.requestLoginCheck(LoginCheck.SUSPECTED)
        assertEquals(LoginCheck.SUSPECTED, fresh.loginChecks.first())
    }

    @Test
    fun networkFailureKeepsCurrentCacheAndDoesNotRetry() = runTest {
        val result = session.resolve({ throw IOException() }, { fail("离线不应补请求"); user }, user)
        assertEquals(MineProfile(user), result)
    }

    @Test
    fun otherAccountsAndGuestModeNeverExposeOldProfile() = runTest {
        val other = user.copy(mid = 99)
        assertEquals(MineProfile(mid = user.mid), session.resolve({ other }, { other }, other))
        val guest = MineProfileSession(0)
        assertEquals(MineProfile(), guest.resolve({ fail(); user }, { fail(); user }, user))
    }

    @Test
    fun freshLoginForSameMidDoesNotInheritOldSession() = runTest {
        session.resolve({ null }, { user }, null)
        val newUser = user.copy(name = "重新登录")
        val result = MineProfileSession(user.mid).resolve({ null }, { newUser }, user)
        assertEquals(MineProfile(newUser), result)
    }

    @Test
    fun cancellationPropagatesFromEitherRequest() = runTest {
        for (cancelMine in listOf(true, false)) {
            try {
                session.resolve(
                    { if (cancelMine) throw CancellationException() else null },
                    { throw CancellationException() },
                    user
                )
                fail("不得吞掉取消异常")
            } catch (_: CancellationException) {
                // 已取消，不能再发布账号状态。
            }
        }
    }
}
