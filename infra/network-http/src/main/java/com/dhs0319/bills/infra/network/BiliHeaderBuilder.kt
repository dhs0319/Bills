package com.dhs0319.bills.infra.network

import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.common.UserAgentBuilder
import com.dhs0319.bills.infra.crypto.RegionCodeCache
import com.dhs0319.bills.infra.crypto.AuroraEidGenerator
import com.dhs0319.bills.infra.crypto.DeviceIdentity
import com.dhs0319.bills.infra.crypto.GuestIdGenerator
import com.dhs0319.bills.infra.crypto.TicketGenerator
import com.dhs0319.bills.infra.crypto.TraceIdGenerator
import javax.inject.Inject
import javax.inject.Singleton
/**
 * RESTful 请求公共 Header 构建器
 * 按照官方顺序构建
 * 请求头和响应校验使用同一份会话
 */
@Singleton
class BiliHeaderBuilder @Inject constructor(
    private val deviceIdentity: DeviceIdentity,
    private val metadataBuilder: BiliMetadataBuilder,
    private val regionCodeCache: RegionCodeCache,
    private val ticketGenerator: TicketGenerator,
    private val guestIdGenerator: GuestIdGenerator
) {
    private val userAgent by lazy {
        UserAgentBuilder.buildRestfulUserAgent(deviceIdentity.model, deviceIdentity.osVer)
    }
    private val hdUserAgent by lazy {
        UserAgentBuilder.buildRestfulUserAgent(BiliConstants.MOBI_APP_HD, deviceIdentity.osVer, hd = true)
    }

    fun build(
        profile: BiliRestProfile,
        session: AuthSession,
        validatingLogin: Boolean,
        accessKey: String? = null
    ): Map<String, String> {
        val mid = profile.headerMid(session, accessKey)
        return buildMap {
            put("accept", "*/*")
            put("app-key", profile.appKeyName)
            put("bili-http-engine", "ignet")
            put("buvid", deviceIdentity.buvid)
            put("content-type", "application/x-www-form-urlencoded; charset=utf-8")
            put("env", BiliConstants.ENV)
            put("fp_local", deviceIdentity.fp)
            put("fp_remote", deviceIdentity.fp)
            val guestId = guestIdGenerator.getCachedGuestId()
            if (guestId.isNotEmpty()) {
                put("guestid", guestId)
            }
            val sessionId = guestIdGenerator.getCachedSessionId()
            if (sessionId.isNotEmpty()) {
                put("session_id", sessionId)
            }
            put("user-agent", if (profile.mobiApp == BiliConstants.MOBI_APP_HD) hdUserAgent else userAgent)
            if (mid > 0) {
                put("x-bili-aurora-eid", AuroraEidGenerator.generate(mid))
            }
            put("x-bili-locale-bin", metadataBuilder.buildLocaleBase64())
            put("x-bili-metadata-ip-region", regionCodeCache.get())
            if (mid > 0) {
                val legalRegion = session.legalRegion
                if (legalRegion.isNotEmpty()) put("x-bili-metadata-legal-region", legalRegion)
                put("x-bili-mid", mid.toString())
            }
            put("x-bili-network-bin", metadataBuilder.buildNetworkBase64())
            // 校验候选账号时不能使用当前账号的票据。
            if (!profile.isLogin && !validatingLogin) {
                val ticket = ticketGenerator.getTicketForHeader(mid, session.accessToken)
                if (ticket.isNotEmpty()) put("x-bili-ticket", ticket)
            }
            put("x-bili-trace-id", TraceIdGenerator.generate())
        }
    }
}

internal fun BiliRestProfile.headerMid(session: AuthSession, accessKey: String?): Long {
    if (isLogin) {
        check(accessKey.isNullOrEmpty()) { "登录请求不能携带已有账号凭据" }
        return 0L
    }
    check(accessKey.isNullOrEmpty() || accessKey == session.accessToken) { "账号已切换，请重试" }
    return session.mid
}
