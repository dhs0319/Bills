package com.dhs0319.bills.core.auth

import com.dhs0319.bills.core.model.Cookie
import com.dhs0319.bills.core.model.LoginPlatform
import com.dhs0319.bills.core.model.LoginCredential
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

// 会话仅在扫码页面存活期间保留，避免把授权信息放入导航参数或日志。
class QrLoginSession internal constructor(
    val url: String,
    internal val authCode: String,
    internal val sessionId: String,
    val expiresInSeconds: Long,
    internal val accountKey: Any
)

sealed interface QrPollResult {
    data object Waiting : QrPollResult
    data object Scanned : QrPollResult
    data object Expired : QrPollResult
    data object Rejected : QrPollResult
    class Confirmed internal constructor(
        val credential: LoginCredential,
        internal val region: String
    ) : QrPollResult
}

internal fun parseQrSession(data: JSONObject, sessionId: String, accountKey: Any): QrLoginSession {
    val url = data.requiredText("url")
    val authCode = data.requiredText("auth_code")
    val lifetime = data.optLong("expires_in").takeIf { it > 0 } ?: 180L
    return QrLoginSession(url, authCode, sessionId, lifetime.coerceAtMost(180L), accountKey)
}

internal suspend fun awaitQrConfirmation(
    remainingMillis: Long,
    onScanned: () -> Unit,
    poll: suspend () -> QrPollResult
): QrPollResult = withTimeoutOrNull(remainingMillis) {
    var status: QrPollResult = QrPollResult.Waiting
    var scanned = false
    while (status == QrPollResult.Waiting || status == QrPollResult.Scanned) {
        delay(2_000)
        status = poll()
        if (status == QrPollResult.Scanned && !scanned) {
            scanned = true
            onScanned()
        }
    }
    status
} ?: QrPollResult.Expired

internal fun parseQrPoll(json: JSONObject, region: String): QrPollResult =
    when (json.optInt("code", -1)) {
        86039 -> QrPollResult.Waiting
        86090 -> QrPollResult.Scanned
        86038 -> QrPollResult.Expired
        0 -> {
            val credential = parseLoginCredential(json.getJSONObject("data"), LoginPlatform.ANDROID_HD)
            // 仅有 App 令牌的旧式绑定响应不能覆盖完整的账号登录态。
            require(credential.cookies.any { it.name == "SESSDATA" && it.value.isNotBlank() })
            QrPollResult.Confirmed(credential, region)
        }
        else -> QrPollResult.Rejected
    }

// 短信登录的令牌位于 token_info，扫码接口也可能直接放在 data 下。
internal fun parseLoginCredential(data: JSONObject, platform: LoginPlatform): LoginCredential {
    val token = data.optJSONObject("token_info") ?: data
    val mid = token.optLong("mid")
    require(mid > 0)
    val entries = data.optJSONObject("cookie_info")?.optJSONArray("cookies")
    val cookies = buildList {
        if (entries != null) {
            for (i in 0 until entries.length()) {
                val item = entries.getJSONObject(i)
                val name = item.requiredText("name")
                val value = item.opt("value") as? String ?: continue
                if (name == "DedeUserID") require(value.toLongOrNull() == mid)
                add(Cookie(
                    name = name,
                    value = value,
                    httpOnly = item.flag("http_only"),
                    expires = item.optLong("expires"),
                    secure = item.flag("secure")
                ))
            }
        }
    }
    return LoginCredential(
        mid = mid,
        accessToken = token.requiredText("access_token"),
        refreshToken = token.requiredText("refresh_token"),
        expiresIn = token.optLong("expires_in"),
        cookies = cookies,
        platform = platform
    )
}

private fun JSONObject.requiredText(key: String): String =
    requireNotNull((opt(key) as? String)?.takeIf { it.isNotBlank() && it != "null" }) { "登录信息不完整" }

private fun JSONObject.flag(key: String) = optBoolean(key) || optInt(key) == 1
