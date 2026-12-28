package com.dhs0319.bills.core.auth

import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.model.Cookie
import com.dhs0319.bills.core.model.LoginPlatform
import com.dhs0319.bills.core.model.LoginCredential
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Cookie as HeaderCookie
import okhttp3.HttpUrl.Companion.toHttpUrl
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

internal fun parseQrPoll(
    json: JSONObject,
    region: String,
    headerCookies: List<HeaderCookie> = emptyList()
): QrPollResult =
    when (json.optInt("code", -1)) {
        86039 -> QrPollResult.Waiting
        86090 -> QrPollResult.Scanned
        86038 -> QrPollResult.Expired
        0 -> QrPollResult.Confirmed(parseLoginCredential(json.getJSONObject("data"), headerCookies), region)
        else -> QrPollResult.Rejected
    }

// 短信登录的令牌位于 token_info，扫码接口也可能直接放在 data 下。
internal fun parseLoginCredential(
    data: JSONObject,
    headerCookies: List<HeaderCookie> = emptyList()
): LoginCredential {
    val token = data.optJSONObject("token_info") ?: data
    val mid = token.optLong("mid")
    if (mid <= 0) throw LoginValidationException("登录信息不完整")
    return LoginCredential(
        mid = mid,
        accessToken = token.requiredText("access_token"),
        refreshToken = token.requiredText("refresh_token"),
        expiresIn = token.optLong("expires_in"),
        cookies = data.loginCookies(mid, headerCookies),
        platform = LoginPlatform.ANDROID_HD
    )
}

private fun JSONObject.loginCookies(mid: Long, headers: List<HeaderCookie>): List<Cookie> {
    val cookies = linkedMapOf<String, Cookie>()
    fun checkAccount(name: String, value: String) {
        if (name == "DedeUserID" && value.toLongOrNull() != mid) {
            throw LoginValidationException("登录账号信息不一致")
        }
    }

    val entries = optJSONObject("cookie_info")?.optJSONArray("cookies")
    if (entries != null) {
        for (i in 0 until entries.length()) {
            val item = entries.optJSONObject(i) ?: continue
            val name = item.requiredText("name")
            val value = item.opt("value") as? String ?: continue
            if (value.isBlank() || value == "null") continue
            checkAccount(name, value)
            cookies[name] = Cookie(name, value, item.flag("http_only"), item.optLong("expires"), item.flag("secure"))
        }
    }

    if (headers.isNotEmpty()) {
        // 保存格式不含域和路径，不能把仅限登录页的 Cookie 扩大到业务接口。
        val api = BiliConstants.BASE_URL_API.toHttpUrl()
        val now = System.currentTimeMillis()
        val seen = mutableSetOf<String>()
        for (i in headers.indices.reversed()) {
            val cookie = headers[i]
            val name = cookie.name
            if (name != "SESSDATA" && name != "bili_jct" && name != "DedeUserID") continue
            // 同名响应头以最后一次设置为准，删除指令也会使之前的值失效。
            if (!cookie.matches(api) || !seen.add(name)) continue
            if (cookie.expiresAt <= now || cookie.value.isBlank() || cookie.value == "null") continue
            checkAccount(name, cookie.value)
            if (name in cookies) continue
            val expires = if (cookie.persistent) cookie.expiresAt / 1_000 else 0L
            cookies[name] = Cookie(name, cookie.value, cookie.httpOnly, expires, cookie.secure)
        }
    }
    // mine 只确认 App 身份，缺少网页会话或写操作凭据时不能覆盖原账号。
    if ("SESSDATA" !in cookies || "bili_jct" !in cookies) {
        throw LoginValidationException("登录信息不完整，请重新登录")
    }
    return cookies.values.toList()
}

private fun JSONObject.requiredText(key: String): String =
    (opt(key) as? String)?.takeIf { it.isNotBlank() && it != "null" }
        ?: throw LoginValidationException("登录信息不完整")

private fun JSONObject.flag(key: String) = optBoolean(key) || optInt(key) == 1
