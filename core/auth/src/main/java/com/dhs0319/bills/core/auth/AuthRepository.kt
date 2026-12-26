package com.dhs0319.bills.core.auth

import androidx.core.net.toUri
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.model.LoginCredential
import com.dhs0319.bills.core.model.LoginPlatform
import com.dhs0319.bills.infra.network.appProfile
import com.dhs0319.bills.core.model.CountryCode
import com.dhs0319.bills.core.model.CountryListResponse
import com.dhs0319.bills.core.model.SmsCodeResult
import com.dhs0319.bills.core.model.User
import java.security.MessageDigest
import com.dhs0319.bills.infra.crypto.DeviceIdentity
import com.dhs0319.bills.infra.crypto.GuestIdGenerator
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.infra.network.BiliRestClient
import com.dhs0319.bills.infra.network.BiliRestParamBuilder
import com.dhs0319.bills.infra.network.BiliRestProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val restClient: BiliRestClient,
    private val authStore: AuthStore,
    private val guestIdGenerator: GuestIdGenerator,
    private val deviceIdentity: DeviceIdentity,
    private val restParamBuilder: BiliRestParamBuilder,
    private val cacheManager: CacheManager
) {

    private val _currentMidFlow = MutableStateFlow(authStore.mid)
    val currentMidFlow: StateFlow<Long> = _currentMidFlow.asStateFlow()
    private val profileSessions = MutableStateFlow(MineProfileSession(_currentMidFlow.value))

    // 账号 ID 不变时，新的登录会话仍会触发依赖登录态的页面重载。
    val sessionMids: Flow<Long> = profileSessions.map { it.mid }

    companion object {
        private const val TAG = "AuthRepository"

        private const val QR_AUTH_CODE_ENDPOINT = "/x/passport-tv-login/qrcode/auth_code"
        private const val QR_POLL_ENDPOINT = "/x/passport-tv-login/qrcode/poll"
        private const val REVOKE_ENDPOINT = "/x/passport-login/revoke"
        private const val MY_INFO_ENDPOINT = "/x/v2/account/myinfo"
        private const val MINE_ENDPOINT = "/x/v2/account/mine"

        private const val SMS_SEND_ENDPOINT = "/x/passport-login/sms/send"
        private const val SMS_LOGIN_ENDPOINT = "/x/passport-login/login/sms"
        private const val COUNTRY_CODE_ENDPOINT = "/x/passport-login/country"
        private const val PRE_CAPTURE_ENDPOINT = "/x/safecenter/captcha/pre"
    }

    var guestMode: Boolean
        get() = authStore.guestMode
        set(value) {
            authStore.guestMode = value
            publishAccount()
        }

    private fun publishAccount(newLogin: Boolean = false, verified: User? = null, expired: Boolean = false) {
        val mid = authStore.mid
        _currentMidFlow.value = mid
        if (newLogin || mid != profileSessions.value.mid) {
            profileSessions.value = MineProfileSession(mid, verified, expired)
        }
    }

    suspend fun getQrCode(): QrLoginSession {
        val accountKey = authStore.session.cacheKey
        val sessionId = cacheManager.generateLoginSessionId()
        val profile = BiliRestProfile.QR_LOGIN
        val json = restClient.postSigned(
            url = "${BiliConstants.BASE_URL_PASSPORT}$QR_AUTH_CODE_ENDPOINT",
            params = restParamBuilder.passport(profile, System.currentTimeMillis() / 1000) + mapOf(
                "app_id" to "",
                "code" to "",
                "device_tourist_id" to cacheManager.guestId,
                "extend" to "",
                "gourl" to "",
                "login_session_id" to sessionId,
                "spm_id" to "from_spmid"
            ),
            profile = profile
        )
        return parseQrSession(json.getJSONObject("data"), sessionId, accountKey)
    }

    suspend fun waitForQrLogin(
        session: QrLoginSession,
        remainingMillis: Long,
        onScanned: () -> Unit
    ): QrPollResult = awaitQrConfirmation(remainingMillis, onScanned) { pollQrCode(session) }

    private suspend fun pollQrCode(session: QrLoginSession): QrPollResult {
        val profile = BiliRestProfile.QR_LOGIN
        val (dt, deviceMeta) = guestIdGenerator.generateLoginDtAndDeviceMeta(session.sessionId)
            ?: error("暂时无法获取登录所需的设备信息")
        val (json, region) = restClient.postSignedReadHeader(
            url = "${BiliConstants.BASE_URL_PASSPORT}$QR_POLL_ENDPOINT",
            params = restParamBuilder.passport(profile, System.currentTimeMillis() / 1000) + mapOf(
                "auth_code" to session.authCode,
                "device_tourist_id" to cacheManager.guestId,
                "device_meta" to deviceMeta,
                "dt" to dt,
                "extend" to "",
                "login_session_id" to session.sessionId,
                "spm_id" to "from_spmid"
            ),
            headerName = "x-bili-metadata-legal-region",
            profile = profile,
            checkCode = false
        )
        return parseQrPoll(json, region)
    }

    suspend fun logout(mid: Long) {
        val session = authStore.session
        if (session.mid != mid || mid <= 0) return
        val accessToken = session.accessToken
        try {
            val ts = System.currentTimeMillis() / 1000

            restClient.postSigned(
                url = "${BiliConstants.BASE_URL_PASSPORT}$REVOKE_ENDPOINT",
                params = restParamBuilder.passport(session.appProfile, ts, accessToken) + mapOf(
                    "from_access_key" to accessToken,
                    "mid" to mid.toString(),
                    "revoke_type" to "2"
                ),
                profile = session.appProfile
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Logger.w(TAG) { "远端退出失败，继续移除本地账号" }
        }
        // 等待期间可能切换账号，或同一账号已经重新登录。
        if (!authStore.matchesAccount(mid, accessToken)) return
        if (authStore.mid == mid && authStore.session !== session) return
        removeAccount(mid)
    }

    suspend fun completeQrLogin(session: QrLoginSession, result: QrPollResult.Confirmed) =
        completeLogin(result.credential, result.region, session.accountKey)

    private suspend fun completeLogin(credential: LoginCredential, region: String, accountKey: Any) {
        val pending = credential.toAuthSession(region)
        verifyLogin(
            expectedMid = pending.mid,
            fetch = { fetchMineInfo(pending, validatingLogin = true) },
            stillCurrent = { authStore.session.cacheKey === accountKey }
        ) { verified ->
            val user = if (verified.sign.isBlank()) {
                verified.withCachedSign(authStore.getUserInfo(verified.mid))
            } else verified
            cacheManager.clearTicketCache()
            authStore.saveCredential(credential, user, region)
            publishAccount(newLogin = true, verified = user)
        }
    }

    val accountProfiles = authStore.accountProfiles

    suspend fun loadAccountProfiles() =
        withContext(Dispatchers.IO) { authStore.loadAccountProfiles() }

    fun switchAccount(mid: Long): LoginCredential? {
        val result = authStore.switchAccount(mid) ?: return null
        publishAccount(newLogin = true)
        return result
    }

    fun removeAccount(mid: Long) {
        val active = mid == authStore.mid
        authStore.removeAccount(mid)
        if (active) publishGuest(expired = false)
    }

    private fun publishGuest(expired: Boolean) {
        cacheManager.clearSession()
        cacheManager.clearTicketCache()
        publishAccount(expired = expired)
    }

    fun getUserInfo(): User? = authStore.getUserInfo()

    @OptIn(ExperimentalCoroutinesApi::class)
    // 过期提示随移除后的游客会话一起发布，避免切换会话时丢失提示。
    val mineProfiles: Flow<MineProfile> = profileSessions.transformLatest { session ->
        val account = authStore.session
        fun isCurrent() = profileSessions.value === session && authStore.session === account && account.mid == session.mid
        if (!isCurrent()) return@transformLatest
        if (session.mid <= 0L) {
            emit(session.guestProfile())
            return@transformLatest
        }
        val verified = session.freshMine()
        val cached = verified ?: authStore.getUserInfo(session.mid)
        val fetchMine: suspend () -> User? = { fetchMineInfo(account) }
        val fetchInfo: suspend () -> User = { fetchMyInfo(account) }
        if (verified == null) {
            emit(MineProfile(cached, mid = session.mid))
            if (!isCurrent()) return@transformLatest
        }
        val profile = session.resolve(fetchMine, fetchInfo, cached)
        if (!isCurrent()) return@transformLatest
        if (profile != null) {
            emit(profile)
            if (!session.awaitExpiry(account, ::isCurrent, fetchMine, fetchInfo)) return@transformLatest
        }
        if (isCurrent() && authStore.expireAccount(account)) publishGuest(expired = true)
    }

    private suspend fun fetchMyInfo(account: AuthSession): User {
        val ts = System.currentTimeMillis() / 1000
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_APP}$MY_INFO_ENDPOINT",
            params = restParamBuilder.app(account.appProfile, ts, account.accessToken) + mapOf(
                "buvid" to deviceIdentity.buvid,
                "local_id" to deviceIdentity.buvid
            ),
            profile = account.appProfile,
            cancelWithCaller = true,
            reportLoginFailure = false
        )
        val user = checkNotNull(parseAccountInfo(json.getJSONObject("data")))
        if (user.mid == account.mid && authStore.session === account) {
            if (authStore.getUserInfo(account.mid) != user) authStore.saveUserInfo(user)
        }
        return user
    }

    private suspend fun fetchMineInfo(account: AuthSession, validatingLogin: Boolean = false): User? {
        val ts = System.currentTimeMillis() / 1000
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_APP}$MINE_ENDPOINT",
            params = restParamBuilder.app(account.appProfile, ts, account.accessToken),
            profile = account.appProfile,
            cancelWithCaller = true,
            pending = account.takeIf { validatingLogin },
            reportLoginFailure = false
        )
        return parseMineInfo(json.getJSONObject("data"))
    }

    // ── 短信登录 ──

    suspend fun sendSmsCode(
        tel: String, cid: Int,
        geeValidate: String = "", geeSeccode: String = "",
        geeChallenge: String = "", recaptchaToken: String = ""
    ): Result<SmsCodeResult> = runCatching {
        val ts = System.currentTimeMillis() / 1000
        val loginSessionId = generateLoginSessionId()
        cacheManager.saveSession(cacheManager.guestId, cacheManager.sessionId, loginSessionId)

        val params = restParamBuilder.passport(BiliRestProfile.SMS, ts) + buildMap {
            put("cid", cid.toString())
            put("tel", tel)
            put("login_session_id", loginSessionId)
            if (geeValidate.isNotEmpty()) put("gee_validate", geeValidate)
            if (geeSeccode.isNotEmpty()) put("gee_seccode", geeSeccode)
            if (geeChallenge.isNotEmpty()) put("gee_challenge", geeChallenge)
            if (recaptchaToken.isNotEmpty()) put("recaptcha_token", recaptchaToken)
        }

        val json = restClient.postSignedRaw(
            url = "${BiliConstants.BASE_URL_PASSPORT}$SMS_SEND_ENDPOINT",
            params = params,
            profile = BiliRestProfile.SMS
        )

        val code = json.optInt("code", -1)
        val data = json.optJSONObject("data")

        when (code) {
            0 -> {
                val recaptchaUrl = data?.optString("recaptcha_url").orEmpty()
                if (recaptchaUrl.isEmpty()) {
                    parseSentSms(data, loginSessionId)
                } else {
                    // 成功但需要极验 (recaptcha_url 非空)
                    val uri = recaptchaUrl.toUri()
                    SmsCodeResult(
                        needGeetest = true,
                        geeGt = uri.getQueryParameter("gee_gt").orEmpty(),
                        geeChallenge = uri.getQueryParameter("gee_challenge").orEmpty(),
                        recaptchaToken = uri.getQueryParameter("recaptcha_token").orEmpty()
                    )
                }
            }
            86214 -> {
                // 86214: 极验参数在 data 中
                SmsCodeResult(
                    needGeetest = true,
                    geeGt = data?.optString("gee_gt").orEmpty(),
                    geeChallenge = data?.optString("gee_challenge").orEmpty(),
                    recaptchaToken = data?.optString("recaptcha_token").orEmpty()
                )
            }
            // 2400: 需要先 preCapture
            2400 -> preCapture()
            else -> throw Exception(json.optString("message", "发送验证码失败 (code=$code)"))
        }
    }.onFailure { if (it is CancellationException) throw it }

    private suspend fun preCapture(): SmsCodeResult {
        val ts = System.currentTimeMillis() / 1000
        val json = restClient.postSigned(
            url = "${BiliConstants.BASE_URL_PASSPORT}$PRE_CAPTURE_ENDPOINT",
            params = restParamBuilder.passport(BiliRestProfile.SMS, ts),
            profile = BiliRestProfile.SMS
        )
        val data = json.getJSONObject("data")
        return SmsCodeResult(
            needGeetest = true,
            geeGt = data.optString("gee_gt", ""),
            geeChallenge = data.optString("gee_challenge", ""),
            recaptchaToken = data.optString("recaptcha_token", "")
        )
    }

    suspend fun loginBySms(
        tel: String, cid: Int, code: String, sent: SmsCodeResult
    ): Result<Unit> = runCatching {
        val accountKey = authStore.session.cacheKey
        val ts = System.currentTimeMillis() / 1000
        val loginSessionId = sent.loginSessionId
        require(loginSessionId.isNotBlank() && sent.captchaKey.isNotBlank())

        val (dt, deviceMeta) = guestIdGenerator.generateLoginDtAndDeviceMeta(loginSessionId)
            ?: throw Exception("生成 dt 和 device_meta 失败")

        val params = restParamBuilder.passport(BiliRestProfile.SMS, ts) + mapOf(
            "captcha_key" to sent.captchaKey,
            "cid" to cid.toString(),
            "code" to code,
            "device_tourist_id" to cacheManager.guestId,
            "device_meta" to deviceMeta,
            "dt" to dt,
            "from_pv" to "main.my-information.my-login.0.click",
            "from_url" to "bilibili://user_center/mine",
            "login_session_id" to loginSessionId,
            "tel" to tel
        )

        val (json, legalRegion) = restClient.postSignedReadHeader(
            url = "${BiliConstants.BASE_URL_PASSPORT}$SMS_LOGIN_ENDPOINT",
            params = params,
            headerName = "x-bili-metadata-legal-region",
            profile = BiliRestProfile.SMS
        )
        val credential = parseLoginCredential(json.getJSONObject("data"), LoginPlatform.ANDROID)
        completeLogin(credential, legalRegion, accountKey)
    }.onFailure { if (it is CancellationException) throw it }

    suspend fun getCountryCodes(): Result<CountryListResponse> = runCatching {
        val ts = System.currentTimeMillis() / 1000
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_PASSPORT}$COUNTRY_CODE_ENDPOINT",
            params = restParamBuilder.passport(BiliRestProfile.SMS, ts),
            profile = BiliRestProfile.SMS,
            cancelWithCaller = true
        )
        val data = json.getJSONObject("data")
        val defaultJson = data.getJSONObject("default")
        val default = CountryCode(
            countryCode = defaultJson.getInt("country_code"),
            cname = defaultJson.getString("cname")
        )
        val listArray = data.getJSONArray("list")
        val list = (0 until listArray.length()).map { i ->
            val item = listArray.getJSONObject(i)
            CountryCode(
                countryCode = item.getInt("country_code"),
                cname = item.getString("cname")
            )
        }
        CountryListResponse(default = default, list = list)
    }.onFailure { if (it is CancellationException) throw it }

    private fun generateLoginSessionId(): String {
        val buvid = deviceIdentity.buvid
        val tsMs = System.currentTimeMillis().toString()
        val input = buvid + tsMs
        val md = MessageDigest.getInstance("MD5")
        return md.digest(input.toByteArray()).joinToString("") { "%02x".format(it) }
    }

}

internal fun parseSentSms(data: JSONObject?, loginSessionId: String): SmsCodeResult {
    val key = data?.opt("captcha_key") as? String
    check(!key.isNullOrBlank() && key != "null") { "未收到有效验证码信息，请重试" }
    return SmsCodeResult(loginSessionId = loginSessionId, captchaKey = key)
}
