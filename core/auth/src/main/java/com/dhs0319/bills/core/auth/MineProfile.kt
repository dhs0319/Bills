package com.dhs0319.bills.core.auth

import com.dhs0319.bills.core.model.User
import com.dhs0319.bills.infra.network.BiliApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

data class MineProfile(
    val user: User? = null,
    val hasStats: Boolean = false,
    val needsLogin: Boolean = false,
    val mid: Long = user?.mid ?: 0L
)

private const val NOT_LOGGED_IN = -101

// 每次登录或切换账号都新建会话，包括同一账号重新扫码。
internal class MineProfileSession(val mid: Long) {
    private val mutex = Mutex()
    private var recentInfo: User? = null
    private var syncedAt = TimeSource.Monotonic.markNow()

    private fun freshInfo(): User? = recentInfo?.takeIf { syncedAt.elapsedNow() < 5.seconds }

    // 登录页和“我的”页可能同时请求资料，只在当前会话内短暂复用成功结果。
    suspend fun myInfo(fetch: suspend () -> User): User = mutex.withLock {
        freshInfo()?.let { return it }
        val user = fetch()
        check(user.mid == mid && mid > 0)
        recentInfo = user
        syncedAt = TimeSource.Monotonic.markNow()
        user
    }

    suspend fun resolve(
        fetchMine: suspend () -> User?,
        fetchMyInfo: suspend () -> User,
        cached: User?
    ): MineProfile {
        if (mid <= 0) return MineProfile()
        val local = cached?.takeIf { it.mid == mid }
        val mine = try {
            fetchMine()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is BiliApiException || e.code != NOT_LOGGED_IN) {
                // 离线或服务异常时不追加网络请求，等正在进行的登录同步结束。
                return MineProfile(mutex.withLock { freshInfo() ?: local }, mid = mid)
            }
            null
        }
        if (mine?.mid == mid) {
            val sign = mine.sign.ifBlank { local?.sign.orEmpty() }
            return MineProfile(if (sign == mine.sign) mine else mine.copy(sign = sign), hasStats = true)
        }

        // mine 可能以成功响应返回游客。只有 myinfo 明确拒绝当前登录态才提示重新登录。
        try {
            return MineProfile(myInfo(fetchMyInfo))
        } catch (e: CancellationException) {
            throw e
        } catch (e: BiliApiException) {
            if (e.code == NOT_LOGGED_IN) return MineProfile(needsLogin = true)
        } catch (_: Exception) {
            // 网络或解析失败时仍可展示当前账号的本地资料。
        }
        return MineProfile(local, mid = mid)
    }
}

// mine 的游客响应可能只有 mid，先识别游客再读取资料字段。
internal fun parseAccountInfo(data: JSONObject): User? {
    val mid = data.getLong("mid")
    if (mid <= 0L) return null
    val vip = data.optJSONObject("vip")
    return User(
        mid = mid,
        name = data.getString("name"),
        avatar = data.getString("face"),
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
