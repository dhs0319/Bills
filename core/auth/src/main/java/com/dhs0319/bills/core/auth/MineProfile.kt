package com.dhs0319.bills.core.auth

import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.common.LoginCheck
import com.dhs0319.bills.core.model.User
import com.dhs0319.bills.infra.network.BiliApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

data class MineProfile(
    val user: User? = null,
    val hasStats: Boolean = false,
    val mid: Long = user?.mid ?: 0L,
    val expired: Boolean = false
)

class LoginValidationException(message: String) : Exception(message)

// 只认可当前业务接口返回的同一账号。不能用历史资料或基础资料回退来确认新登录。
internal suspend fun verifyLogin(
    expectedMid: Long,
    fetch: suspend () -> User?,
    stillCurrent: () -> Boolean,
    commit: (User) -> Unit
) {
    fun checkAccount() {
        if (!stillCurrent()) throw LoginValidationException("登录期间账号已切换，请重试")
    }
    checkAccount()
    val user = try {
        withTimeoutOrNull(8_000) {
            fetch() ?: throw LoginValidationException("未能确认账号登录，请重新登录")
        } ?: throw LoginValidationException("账号验证超时，请检查网络后重试")
    } catch (e: CancellationException) {
        throw e
    } catch (e: LoginValidationException) {
        throw e
    } catch (e: BiliApiException) {
        throw LoginValidationException("账号验证失败（${e.code}），请重新登录")
    } catch (_: Exception) {
        throw LoginValidationException("暂时无法验证账号，请检查网络后重试")
    }
    currentCoroutineContext().ensureActive()
    if (user.mid != expectedMid || expectedMid <= 0) throw LoginValidationException("登录账号与返回的资料不一致")
    checkAccount()
    commit(user)
}

internal fun User.withCachedSign(cached: User?): User =
    if (sign.isBlank() && cached?.mid == mid && cached.sign.isNotBlank()) copy(sign = cached.sign) else this

// 每次登录或切换账号都新建会话，包括同一账号重新扫码。
internal class MineProfileSession(val mid: Long, private val verified: User? = null, private var expired: Boolean = false) {
    private val started = TimeSource.Monotonic.markNow()
    private var sawGuest = false
    fun freshMine() = verified?.takeIf { it.mid == mid && started.elapsedNow() < 5.seconds }

    // 过期提示只交给一次订阅，重建页面时恢复普通游客状态。
    fun guestProfile(): MineProfile = MineProfile(expired = expired).also { expired = false }

    // 只有确认过期才返回 null。离线、响应不完整或账号不匹配时保留当前资料。
    suspend fun resolve(
        fetchMine: suspend () -> User?,
        fetchMyInfo: suspend () -> User,
        cached: User?,
        reason: LoginCheck? = null,
        legacyPlatform: Boolean = false
    ): MineProfile? {
        if (mid <= 0) return MineProfile()
        val local = cached?.takeIf { it.mid == mid }
        val fallback = MineProfile(local, mid = mid)
        val previousGuest = sawGuest
        sawGuest = false
        val mine = try {
            if (reason == null) freshMine() ?: fetchMine() else fetchMine()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is BiliApiException || !e.isLoginRejection) return fallback
            if (reason != null) return null
            null
        }
        if (mine != null) {
            if (mine.mid != mid) return fallback
            return MineProfile(mine.withCachedSign(local), hasStats = true)
        }

        // 业务明确拒绝且 mine 为游客，或旧登录多次返回游客并出现业务错误。
        if (reason == LoginCheck.REJECTED || (reason == LoginCheck.SUSPECTED && legacyPlatform && previousGuest)) {
            return null
        }
        val info = try {
            fetchMyInfo()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return if (e is BiliApiException && e.isLoginRejection) null else fallback
        }
        if (info.mid != mid) return fallback
        sawGuest = true
        return MineProfile(info)
    }

    // gRPC 2 无法单独证明过期。旧登录须在首屏和实时复核中都明确返回游客。
    suspend fun awaitExpiry(
        account: AuthSession,
        stillCurrent: () -> Boolean,
        fetchMine: suspend () -> User?,
        fetchMyInfo: suspend () -> User
    ): Boolean {
        if (account.mid != mid || mid <= 0 || !stillCurrent()) return false
        account.loginChecks.first { reason ->
            !stillCurrent() || resolve(fetchMine, fetchMyInfo, null, reason, account.legacyPlatform) == null
        }
        return stillCurrent()
    }
}

// 仅明确的 mid=0 代表游客，残缺响应不能作为鉴权失败的依据。
internal fun parseMineInfo(data: JSONObject): User? {
    if (data.opt("mid")?.toString() == "0") return null
    return checkNotNull(parseAccountInfo(data)) { "账号资料不完整" }
}

// mine 的游客响应可能只有 mid，先识别游客再读取资料字段。
internal fun parseAccountInfo(data: JSONObject): User? {
    val mid = data.optLong("mid")
    if (mid <= 0L) return null
    val name = data.optString("name")
    // 游客响应可能只有 mid，交给 myinfo 继续确认，避免把空资料当成登录成功。
    if (name.isBlank()) return null
    val vip = data.optJSONObject("vip")
    return User(
        mid = mid,
        name = name,
        avatar = data.optString("face"),
        sign = data.optString("sign"),
        level = data.optInt("level"),
        coins = data.optDouble("coins", data.optDouble("coin", 0.0)),
        sex = data.optInt("sex"),
        birthday = data.optString("birthday"),
        vipType = vip?.optInt("type") ?: 0,
        vipStatus = vip?.optInt("status") ?: 0,
        emailVerified = data.optInt("email_status") == 1,
        phoneVerified = data.optInt("tel_status") == 1,
        officialRole = data.optJSONObject("official")?.optInt("role") ?: 0,
        silence = data.optInt("silence") == 1,
        dynamic = data.optInt("dynamic"),
        following = data.optInt("following"),
        follower = data.optInt("follower")
    )
}
