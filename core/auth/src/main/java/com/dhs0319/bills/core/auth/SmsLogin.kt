package com.dhs0319.bills.core.auth

import androidx.core.net.toUri
import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.model.SmsLoginState
import org.json.JSONObject

// 只在发码时捕获一次，极验回调和验证码提交都沿用这次请求的账号、区号和号码。
internal class SmsLoginSession(
    val tel: String,
    val cid: Int,
    val sessionId: String,
    val accountKey: Any
) {
    fun checkCurrent(current: AuthSession) {
        if (current.cacheKey !== accountKey) throw LoginValidationException("登录期间账号已切换，请重新获取验证码")
    }
}

sealed class SmsCodeResult private constructor(internal val session: SmsLoginSession) {
    class Sent internal constructor(session: SmsLoginSession, internal val captchaKey: String) : SmsCodeResult(session) {
        fun matches(tel: String, cid: Int) = session.tel == tel && session.cid == cid
    }

    class Challenge internal constructor(session: SmsLoginSession, val state: SmsLoginState.NeedGeetest) :
        SmsCodeResult(session)
}

internal suspend fun SmsLoginSession.parseResponse(
    json: JSONObject,
    preCapture: suspend () -> JSONObject
): SmsCodeResult {
    val data = json.optJSONObject("data")
    return when (val code = json.optInt("code", -1)) {
        0 -> {
            val url = data?.optString("recaptcha_url").orEmpty()
            if (url.isEmpty()) {
                val key = data?.opt("captcha_key") as? String
                check(!key.isNullOrBlank() && key != "null") { "未收到有效验证码信息，请重试" }
                SmsCodeResult.Sent(this, key)
            } else {
                val uri = url.toUri()
                challenge { uri.getQueryParameter(it) }
            }
        }
        86214 -> challenge { data?.optString(it) }
        2400 -> {
            val pre = preCapture()
            challenge { pre.optString(it) }
        }
        else -> throw Exception(json.optString("message", "发送验证码失败 (code=$code)"))
    }
}

private inline fun SmsLoginSession.challenge(field: (String) -> String?): SmsCodeResult.Challenge {
    val gt = field("gee_gt").orEmpty()
    val challenge = field("gee_challenge").orEmpty()
    check(gt.isNotBlank() && challenge.isNotBlank()) { "人机验证信息不完整，请重试" }
    val state = SmsLoginState.NeedGeetest(gt, challenge, field("recaptcha_token").orEmpty())
    return SmsCodeResult.Challenge(this, state)
}
