package com.dhs0319.bills.core.auth

import com.dhs0319.bills.core.model.User
import com.dhs0319.bills.infra.network.BiliApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class MineProfileTest {
    private val user = User(42, "测试", "", sign = "签名")
    private val session = MineProfileSession(user.mid)

    @Test
    fun profileParsesBothCoinFieldsAndMinimalGuestResponse() {
        val data = JSONObject().put("mid", 0)
        assertNull(parseAccountInfo(data))
        data.put("mid", user.mid).put("name", user.name).put("face", "")
        assertEquals(12.5, parseAccountInfo(data.put("coin", 12.5))!!.coins, 0.0)
        data.remove("coin")
        assertEquals(0.0, parseAccountInfo(data.put("coins", 0))!!.coins, 0.0)
    }

    @Test
    fun guestResponseDuringLoginSharesOneProfileRequest() = runTest {
        var requests = 0
        val load: suspend () -> User = {
            requests++
            delay(100)
            user
        }
        val login = async { session.myInfo(load) }
        val mine = async { session.resolve({ null }, load, null) }
        assertEquals(user, login.await())
        assertEquals(MineProfile(user), mine.await())
        assertEquals(1, requests)
    }

    @Test
    fun mineStatsAndCachedSignatureSurviveWithoutAnotherRequest() = runTest {
        val mine = user.copy(sign = "", following = 12)
        val result = session.resolve({ mine }, { fail("不应重复请求"); user }, user)
        assertEquals(MineProfile(user.copy(following = 12), hasStats = true), result)
    }

    @Test
    fun onlyExplicitLoginRejectionConfirmsExpiry() = runTest {
        val rejected = session.resolve({ null }, { throw BiliApiException(-101, "") }, user)
        assertEquals(MineProfile(needsLogin = true), rejected)
        val uncertain = session.resolve({ null }, { throw BiliApiException(-500, "") }, user)
        assertEquals(MineProfile(user), uncertain)
        val valid = session.resolve({ throw BiliApiException(-101, "") }, { user }, null)
        assertEquals(MineProfile(user), valid)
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
        session.myInfo { user }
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
