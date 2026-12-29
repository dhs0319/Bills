package com.dhs0319.bills.core.auth

import android.content.Context
import androidx.core.content.edit
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.model.LoginPlatform
import com.dhs0319.bills.core.model.Cookie
import com.dhs0319.bills.core.model.LoginCredential
import com.dhs0319.bills.core.model.User
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 账号凭证存储
 * 管理登录凭证、多账号
 */
@Singleton
class AuthStore @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "AuthStore"
    }

    private val prefs = context.getSharedPreferences("auth", Context.MODE_PRIVATE)
    private val profileCache = AccountProfileCache()
    internal val accountProfiles = profileCache.profiles

    // 只缓存一份完整资料，用资料自身的账号 ID 校验，避免并发读取时串号。
    @Volatile
    private var cachedUser: User? = null

    // 当前凭证

    var guestMode: Boolean
        get() = prefs.getBoolean("guest_mode", false)
        set(value) {
            if (value == guestMode) return
            prefs.edit { putBoolean("guest_mode", value) }
            session = readSession()
        }

    private fun readSession(): AuthSession {
        val mid = if (guestMode) 0L else prefs.getLong("mid", 0L)
        if (mid <= 0L) return AuthSession(0L, "", false)
        return storedPlatform().sessionFor(mid, prefs.getString("access_token", "").orEmpty(), storedRegion(mid))
    }

    private fun storedPlatform() = LoginPlatform.fromStorage(prefs.getString("login_platform", null))

    // 老版本的全局地区没有账号归属，不将它分配给任意一个已保存账号。
    private fun storedRegion(mid: Long) = prefs.getString("legal_region_$mid", null).orEmpty()

    @Volatile
    var session = readSession()
        private set

    val mid: Long get() = session.mid
    val accessToken: String get() = session.accessToken

    fun saveCredential(credential: LoginCredential, user: User? = null, region: String = "") =
        activateCredential(credential, user, region, saveAccount = true)

    private fun activateCredential(credential: LoginCredential, user: User?, region: String, saveAccount: Boolean) {
        require(user == null || user.mid == credential.mid)
        val cookies = cookiesToJson(credential.cookies)
        prefs.edit {
            putBoolean("guest_mode", false)
            if (saveAccount) {
                putString("account_${credential.mid}", credentialToJson(credential, cookies).toString())
                putString("legal_region_${credential.mid}", region.ifEmpty { null })
            }
            putLong("mid", credential.mid)
            putString("login_platform", credential.platform.name)
            if (user != null) putString(userInfoKey(user.mid), userToJson(user))
            putString("access_token", credential.accessToken)
            putString("refresh_token", credential.refreshToken)
            putLong("expires_in", credential.expiresIn)
            putLong("login_time", System.currentTimeMillis())
            putString("cookies_json", cookies.toString())
        }
        session = credential.toAuthSession(region)
        if (user != null) cachedUser = user
        if (saveAccount) profileCache.add(credential.mid, user)
    }

    fun getSavedCredential(): LoginCredential? {
        val account = session
        if (account.mid <= 0L) return null
        return LoginCredential(
            mid = account.mid,
            accessToken = account.accessToken,
            refreshToken = prefs.getString("refresh_token", "") ?: "",
            expiresIn = prefs.getLong("expires_in", 0),
            cookies = cookiesFromJson(prefs.getString("cookies_json", null)),
            platform = storedPlatform()
        ).takeIf { session === account }
    }

    // 多账号

    fun getAllAccounts(): List<LoginCredential> {
        return prefs.all.entries
            .filter { it.key.startsWith("account_") }
            .mapNotNull { credentialFromJson(it.value as? String) }
    }

    fun switchAccount(mid: Long): LoginCredential? {
        val json = prefs.getString("account_$mid", null) ?: return null
        val credential = credentialFromJson(json)?.takeIf { it.mid == mid } ?: return null
        activateCredential(credential, user = null, region = storedRegion(mid), saveAccount = false)
        return credential
    }

    // 只移除发起复核的登录。切号、同账号重登或覆盖导入后，旧请求不能删除新记录。
    internal fun expireAccount(account: AuthSession): Boolean {
        if (account !== session || account.mid <= 0L) return false
        if (prefs.contains("account_${account.mid}") && !matchesAccount(account.mid, account.accessToken)) return false
        removeAccount(account.mid)
        return true
    }

    fun removeAccount(mid: Long) {
        prefs.edit {
            remove("account_$mid")
            remove("legal_region_$mid")
            remove(userInfoKey(mid))
            // 同时清理旧版本的 HD 绑定，游客模式下也要检查实际存储的账号。
            remove("hd_key_$mid")
            remove("hd_exp_$mid")
            if (prefs.getLong("mid", 0L) == mid) {
                putBoolean("guest_mode", true)
                remove("mid")
                remove("login_platform")
                remove("access_token")
                remove("refresh_token")
                remove("expires_in")
                remove("login_time")
                remove("cookies_json")
            }
        }
        if (session.mid == mid) session = readSession()
        if (cachedUser?.mid == mid) cachedUser = null
        profileCache.remove(mid)
    }

    fun exportAllAccounts(): String {
        val arr = JSONArray()
        getAllAccounts().forEach { arr.put(credentialToJson(it)) }
        return arr.toString(2)
    }

    fun importAccounts(json: String): List<LoginCredential> {
        val arr = try {
            JSONArray(json)
        } catch (e: JSONException) {
            return emptyList()
        }
        val result = (0 until arr.length()).mapNotNull { i ->
            credentialFromJson(arr.optJSONObject(i)?.toString())
        }
        if (result.isNotEmpty()) {
            prefs.edit {
                for (credential in result) {
                    putString("account_${credential.mid}", credentialToJson(credential).toString())
                }
            }
            profileCache.addAll(result.asSequence().map { it.mid })
        }
        return result
    }

    private fun credentialToJson(
        credential: LoginCredential,
        cookies: JSONArray = cookiesToJson(credential.cookies)
    ): JSONObject {
        return JSONObject().apply {
            put("mid", credential.mid)
            put("login_platform", credential.platform.name)
            put("access_token", credential.accessToken)
            put("refresh_token", credential.refreshToken)
            put("expires_in", credential.expiresIn)
            put("cookies", cookies)
            put("export_time", System.currentTimeMillis())
        }
    }

    private fun credentialFromJson(json: String?): LoginCredential? {
        if (json.isNullOrEmpty()) return null
        return try {
            val obj = JSONObject(json)
            LoginCredential(
                mid = obj.getLong("mid"),
                accessToken = obj.getString("access_token"),
                refreshToken = obj.getString("refresh_token"),
                expiresIn = obj.optLong("expires_in", 0),
                cookies = cookiesFromJson(obj.optJSONArray("cookies")),
                platform = LoginPlatform.fromStorage(obj.optString("login_platform"))
            )
        } catch (e: JSONException) {
            Logger.w(TAG) { "账号信息解析失败" }
            null
        }
    }

    private fun cookiesToJson(cookies: List<Cookie>): JSONArray {
        val arr = JSONArray()
        cookies.forEach { cookie ->
            arr.put(JSONObject().apply {
                put("name", cookie.name)
                put("value", cookie.value)
                put("http_only", cookie.httpOnly)
                put("expires", cookie.expires)
                put("secure", cookie.secure)
            })
        }
        return arr
    }

    private fun cookiesFromJson(json: String?): List<Cookie> {
        if (json.isNullOrEmpty()) return emptyList()
        return try {
            cookiesFromJson(JSONArray(json))
        } catch (_: JSONException) {
            emptyList()
        }
    }

    private fun cookiesFromJson(arr: JSONArray?): List<Cookie> {
        if (arr == null) return emptyList()
        return try {
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                Cookie(
                    name = obj.getString("name"),
                    value = obj.getString("value"),
                    httpOnly = obj.optBoolean("http_only", false),
                    expires = obj.optLong("expires", 0),
                    secure = obj.optBoolean("secure", false)
                )
            }
        } catch (e: JSONException) {
            Logger.w(TAG) { "账号 Cookie 解析失败" }
            emptyList()
        }
    }

    // 用户信息
    fun saveUserInfo(user: User) {
        prefs.edit {
            putString(userInfoKey(user.mid), userToJson(user))
        }
        cachedUser = user
        profileCache.save(user)
    }

    internal suspend fun loadAccountProfiles() = profileCache.load {
        val entries = prefs.all
        buildMap {
            for (key in entries.keys) {
                if (!key.startsWith("account_")) continue
                val mid = key.substringAfter("account_").toLongOrNull() ?: continue
                if (mid <= 0L) continue
                val user = userFromJson(entries[userInfoKey(mid)] as? String)
                put(mid, user?.takeIf { it.mid == mid }?.let(::AccountProfile))
            }
        }
    }

    internal fun matchesAccount(mid: Long, accessToken: String): Boolean {
        val json = prefs.getString("account_$mid", null) ?: return false
        return try {
            JSONObject(json).optString("access_token") == accessToken
        } catch (_: JSONException) {
            false
        }
    }

    fun getUserInfo(): User? = getUserInfo(mid)

    internal fun getUserInfo(currentMid: Long): User? {
        if (currentMid <= 0L) return null
        cachedUser?.takeIf { it.mid == currentMid }?.let { return it }
        return userFromJson(prefs.getString(userInfoKey(currentMid), null))
            ?.takeIf { it.mid == currentMid }
            ?.also { cachedUser = it }
    }

    private fun userInfoKey(mid: Long): String = "uinfo_$mid"

    private fun userToJson(user: User): String = JSONObject().apply {
        put("mid", user.mid)
        put("name", user.name)
        put("avatar", user.avatar)
        put("sign", user.sign)
        put("level", user.level)
        put("coins", user.coins)
        put("sex", user.sex)
        put("birthday", user.birthday)
        put("vip_type", user.vipType)
        put("vip_status", user.vipStatus)
        put("email_verified", user.emailVerified)
        put("phone_verified", user.phoneVerified)
        put("official_role", user.officialRole)
        put("silence", user.silence)
        put("dynamic", user.dynamic)
        put("following", user.following)
        put("follower", user.follower)
    }.toString()

    private fun userFromJson(json: String?): User? {
        if (json.isNullOrEmpty()) return null
        return try {
            val o = JSONObject(json)
            User(
                mid = o.getLong("mid"),
                name = o.optString("name"),
                avatar = o.optString("avatar"),
                sign = o.optString("sign"),
                level = o.optInt("level"),
                coins = o.optDouble("coins", 0.0),
                sex = o.optInt("sex"),
                birthday = o.optString("birthday"),
                vipType = o.optInt("vip_type"),
                vipStatus = o.optInt("vip_status"),
                emailVerified = o.optBoolean("email_verified"),
                phoneVerified = o.optBoolean("phone_verified"),
                officialRole = o.optInt("official_role"),
                silence = o.optBoolean("silence"),
                dynamic = o.optInt("dynamic"),
                following = o.optInt("following"),
                follower = o.optInt("follower")
            )
        } catch (e: JSONException) {
            Logger.w(TAG) { "user json parse failed: ${e.message}" }
            null
        }
    }
}

internal fun LoginCredential.toAuthSession(region: String = "") =
    platform.sessionFor(mid, accessToken, region)

private fun LoginPlatform.sessionFor(mid: Long, token: String, region: String) =
    AuthSession(mid, token, this == LoginPlatform.ANDROID_HD, region, legacyPlatform = this == LoginPlatform.UNKNOWN)
