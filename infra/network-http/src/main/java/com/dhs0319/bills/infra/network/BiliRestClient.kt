package com.dhs0319.bills.infra.network

import com.dhs0319.bills.core.common.AuthProvider
import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.common.LoginCheck
import com.dhs0319.bills.infra.crypto.AppSigner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

class LoginResponse internal constructor(
    val body: JSONObject,
    val region: String,
    val cookies: List<Cookie>
)

internal fun Response.loginCookies(originalUrl: HttpUrl, businessCode: Int): List<Cookie> {
    // 异常响应中的 JSON 也不能用于登录，即使其中已有完整凭据。
    if (!isSuccessful || request.url != originalUrl || !originalUrl.isHttps) {
        throw BiliApiException(-1, "登录响应异常，请重试")
    }
    return if (businessCode == 0) Cookie.parseAll(originalUrl, headers) else emptyList()
}

/**
 * B站 RESTful API 客户端
 *
 * 按显式传入的 profile 选择 appkey 和 appsec
 * 对参数做签名并按 GET/POST 的协议形态发送
 * 统一注入 Header 并检查 code
 *
 * 公参不在这里隐式补，调用方先通过参数构建器准备好业务参数
 */
@Singleton
class BiliRestClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val headerBuilder: BiliHeaderBuilder,
    private val authProvider: AuthProvider
) {
    /**
     * 发送签名后的 POST 请求并要求 code == 0
     *
     * POST 参数会被签名后直接写入请求体
     */
    suspend fun postSigned(
        url: String,
        params: Map<String, String>,
        profile: BiliRestProfile
    ): JSONObject {
        val session = authProvider.session
        val json = executeJson(postRequest(url, params, profile, session), cancelWithCaller = profile.isLogin)
        return json.requireApiSuccess(session.forLoginCheck(profile, params))
    }

    suspend fun postLogin(
        url: String,
        params: Map<String, String>,
        checkCode: Boolean = true
    ): LoginResponse {
        val request = postRequest(url, params, BiliRestProfile.HD_LOGIN, authProvider.session)
        return okHttpClient.newCall(request).executeCancellable { response ->
            val json = JSONObject(response.body?.string() ?: throw BiliApiException(-1, "Empty response"))
            if (checkCode) json.requireApiSuccess(null)
            LoginResponse(
                json,
                response.header("x-bili-metadata-legal-region").orEmpty(),
                response.loginCookies(request.url, json.optInt("code", -1))
            )
        }
    }

    /**
     * 发送签名后的 GET 请求并要求 code == 0
     *
     * GET 参数会被签名后直接拼进 URL query。
     */
    suspend fun getSigned(
        url: String,
        params: Map<String, String>,
        profile: BiliRestProfile,
        cancelWithCaller: Boolean = false,
        pending: AuthSession? = null,
        reportLoginFailure: Boolean = true
    ): JSONObject {
        val session = pending ?: authProvider.session
        val signedQuery = AppSigner.sign(params, profile.appKey, profile.appSec)
        val fullUrl = "$url?$signedQuery"
        val request = Request.Builder().url(fullUrl).get()
            .withHeaders(profile, params, session, pending != null).build()
        val json = executeJson(request, cancelWithCaller)
        return json.requireApiSuccess(
            if (reportLoginFailure && pending == null) session.forLoginCheck(profile, params) else null
        )
    }

    /**
     * 发送签名后的 POST 请求但不检查业务 code
     *
     * 用于短信发送等需要调用方自行处理特殊返回码的接口
     */
    suspend fun postSignedRaw(
        url: String,
        params: Map<String, String>,
        profile: BiliRestProfile
    ): JSONObject = executeJson(
        postRequest(url, params, profile, authProvider.session), cancelWithCaller = profile.isLogin
    )

    private fun postRequest(
        url: String, params: Map<String, String>, profile: BiliRestProfile, session: AuthSession
    ): Request {
        val body = AppSigner.sign(params, profile.appKey, profile.appSec).toRequestBody(null)
        return Request.Builder().url(url).post(body).withHeaders(profile, params, session).build()
    }

    /**
     * 在 IO 线程执行请求并解析 JSON 响应体
     */
    private suspend fun executeJson(request: Request, cancelWithCaller: Boolean = false): JSONObject {
        return withContext(Dispatchers.IO) {
            val call = okHttpClient.newCall(request)
            val read: (okhttp3.Response) -> JSONObject = { response ->
                JSONObject(response.body?.string() ?: throw BiliApiException(-1, "Empty response"))
            }
            if (cancelWithCaller) call.executeCancellable(read) else call.execute().use(read)
        }
    }

    /**
     * 统一附加 RESTful 请求 Header
     */
    private fun Request.Builder.withHeaders(
        profile: BiliRestProfile,
        params: Map<String, String>,
        session: AuthSession,
        validatingLogin: Boolean = false
    ): Request.Builder {
        headerBuilder.build(profile, session, validatingLogin, params["access_key"]).forEach { (key, value) ->
            addHeader(key, value)
        }
        return this
    }
}

internal fun AuthSession.forLoginCheck(profile: BiliRestProfile, params: Map<String, String>) =
    takeIf { !profile.isLogin && mid > 0 && params["access_key"] == accessToken && "from_access_key" !in params }

// 普通业务请求和图片上传共用错误处理，保留原始错误供页面展示。
fun JSONObject.requireApiSuccess(account: AuthSession?, fallback: String = "Unknown error"): JSONObject {
    val code = optInt("code", -1)
    if (code == 0) return this
    val error = BiliApiException(code, optString("message", fallback))
    if (error.isLoginRejection) account?.requestLoginCheck(LoginCheck.REJECTED)
    throw error
}
