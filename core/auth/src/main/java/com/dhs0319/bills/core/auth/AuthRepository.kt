package com.dhs0319.bills.core.auth

import androidx.core.net.toUri
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.model.LoginCredential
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
import com.dhs0319.bills.infra.crypto.LegalRegionCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val restClient: BiliRestClient,
    private val authStore: AuthStore,
    private val guestIdGenerator: GuestIdGenerator,
    private val deviceIdentity: DeviceIdentity,
    private val restParamBuilder: BiliRestParamBuilder,
    private val cacheManager: CacheManager,
    private val legalRegionCache: LegalRegionCache
) {

    private val _currentMidFlow = MutableStateFlow(authStore.mid)
    val currentMidFlow: StateFlow<Long> = _currentMidFlow.asStateFlow()

    companion object {
        private const val TAG = "AuthRepository"

        private const val QR_AUTH_CODE_ENDPOINT = "/x/passport-tv-login/qrcode/auth_code"
        private const val QR_POLL_ENDPOINT = "/x/passport-tv-login/qrcode/poll"
        private const val REVOKE_ENDPOINT = "/x/passport-login/revoke"
        private const val MY_INFO_ENDPOINT = "/x/v2/account/myinfo"
        private const val MINE_IPAD_ENDPOINT = "/x/v2/account/mine"

        private const val SMS_SEND_ENDPOINT = "/x/passport-login/sms/send"
        private const val SMS_LOGIN_ENDPOINT = "/x/passport-login/login/sms"
        private const val COUNTRY_CODE_ENDPOINT = "/x/passport-login/country"
        private const val PRE_CAPTURE_ENDPOINT = "/x/safecenter/captcha/pre"
    }

    var guestMode: Boolean
        get() = authStore.guestMode
        set(value) {
            authStore.guestMode = value
            _currentMidFlow.value = if (value) 0L else authStore.mid
        }

    suspend fun getQrCode(): QrLoginSession {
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
        return parseQrSession(json.getJSONObject("data"), sessionId)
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

    suspend fun logout(credential: LoginCredential) {
        try {
            val ts = System.currentTimeMillis() / 1000

            restClient.postSigned(
                url = "${BiliConstants.BASE_URL_PASSPORT}$REVOKE_ENDPOINT",
                params = restParamBuilder.passport(BiliRestProfile.APP, ts, credential.accessToken) + mapOf(
                    "from_access_key" to credential.accessToken,
                    "mid" to credential.mid.toString(),
                    "revoke_type" to "2"
                ),
                profile = BiliRestProfile.APP
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Logger.w(TAG) { "远端退出失败，继续移除本地账号" }
        }
        // 等待期间可能已切换账号，避免清理新账号的会话。
        if (authStore.mid == credential.mid) {
            cacheManager.clearSession()
            legalRegionCache.clear()
        }
        removeAccount(credential.mid)
    }

    fun completeQrLogin(result: QrPollResult.Confirmed) {
        legalRegionCache.set(result.region)
        saveCredential(result.credential)
    }

    fun saveCredential(credential: LoginCredential) {
        authStore.saveCredential(credential)
        _currentMidFlow.value = credential.mid
    }
    fun getSavedCredential(): LoginCredential? = authStore.getSavedCredential()
    fun getAllAccounts(): List<LoginCredential> = authStore.getAllAccounts()
    fun switchAccount(mid: Long): LoginCredential? {
        val result = authStore.switchAccount(mid)
        _currentMidFlow.value = authStore.mid
        return result
    }
    fun removeAccount(mid: Long) {
        authStore.removeAccount(mid)
        // Keep the shared session state in sync when the active account is removed.
        _currentMidFlow.value = authStore.mid
    }
    fun getUserInfo(): User? = authStore.getUserInfo()
    fun getAllUserInfos(): Map<Long, User> = authStore.getAllUserInfos()

    // 登录已经完成，弱网下限制账号管理页头像和昵称的等待时间。
    suspend fun syncLoginProfile(credential: LoginCredential) {
        try {
            withTimeoutOrNull(3_000) { fetchMyInfo(credential) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Logger.w(TAG) { "登录后同步账号资料失败" }
        }
    }

    private suspend fun fetchMyInfo(credential: LoginCredential) {
        val ts = System.currentTimeMillis() / 1000
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_APP}$MY_INFO_ENDPOINT",
            params = restParamBuilder.app(BiliRestProfile.APP, ts, credential.accessToken) + mapOf(
                "buvid" to deviceIdentity.buvid,
                "local_id" to deviceIdentity.buvid
            ),
            profile = BiliRestProfile.APP,
            cancelWithCaller = true
        )
        val data = json.getJSONObject("data")
        val vip = data.optJSONObject("vip")
        val official = data.optJSONObject("official")
        val user = User(
            mid = data.getLong("mid"),
            name = data.getString("name"),
            avatar = data.getString("face"),
            sign = data.optString("sign"),
            level = data.optInt("level"),
            coins = data.optDouble("coins"),
            sex = data.optInt("sex"),
            birthday = data.optString("birthday"),
            vipType = vip?.optInt("type") ?: 0,
            vipStatus = vip?.optInt("status") ?: 0,
            emailVerified = data.optInt("email_status") == 1,
            phoneVerified = data.optInt("tel_status") == 1,
            officialRole = official?.optInt("role") ?: 0,
            silence = data.optInt("silence") == 1
        )
        if (user.mid == credential.mid && authStore.mid == credential.mid) {
            authStore.saveUserInfo(user)
        }
    }

    suspend fun fetchMineInfo(credential: LoginCredential): Result<User> = runCatching {
        val ts = System.currentTimeMillis() / 1000
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_APP}$MINE_IPAD_ENDPOINT",
            params = restParamBuilder.app(BiliRestProfile.APP, ts, credential.accessToken),
            profile = BiliRestProfile.APP
        )
        val data = json.getJSONObject("data")
        val vip = data.optJSONObject("vip")
        val user = User(
            mid = data.getLong("mid"),
            name = data.getString("name"),
            avatar = data.getString("face"),
            level = data.optInt("level"),
            coins = data.optDouble("coin"),
            vipType = vip?.optInt("type") ?: 0,
            vipStatus = vip?.optInt("status") ?: 0,
            silence = data.optInt("silence") == 1,
            dynamic = data.optInt("dynamic"),
            following = data.optInt("following"),
            follower = data.optInt("follower")
        )
        Logger.d(TAG) { "获取 mine/ipad 成功: mid=${user.mid} following=${user.following} follower=${user.follower}" }
        user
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
                    // 成功且无极验
                    SmsCodeResult(captchaKey = data?.optString("captcha_key").orEmpty())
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
    }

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
        tel: String, cid: Int, code: String, captchaKey: String
    ): Result<LoginCredential> = runCatching {
        val ts = System.currentTimeMillis() / 1000
        val loginSessionId = cacheManager.loginSessionId

        val (dt, deviceMeta) = guestIdGenerator.generateLoginDtAndDeviceMeta(loginSessionId)
            ?: throw Exception("生成 dt 和 device_meta 失败")

        val params = restParamBuilder.passport(BiliRestProfile.SMS, ts) + mapOf(
            "captcha_key" to captchaKey,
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
        val credential = parseLoginCredential(json.getJSONObject("data"))
        legalRegionCache.set(legalRegion)
        credential
    }.onFailure { if (it is CancellationException) throw it }

    suspend fun getCountryCodes(): Result<CountryListResponse> = runCatching {
        val ts = System.currentTimeMillis() / 1000
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_PASSPORT}$COUNTRY_CODE_ENDPOINT",
            params = restParamBuilder.passport(BiliRestProfile.SMS, ts),
            profile = BiliRestProfile.SMS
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
    }

    private fun generateLoginSessionId(): String {
        val buvid = deviceIdentity.buvid
        val tsMs = System.currentTimeMillis().toString()
        val input = buvid + tsMs
        val md = MessageDigest.getInstance("MD5")
        return md.digest(input.toByteArray()).joinToString("") { "%02x".format(it) }
    }

}
