package com.dhs0319.bills.infra.network

import com.dhs0319.bills.core.common.AuthProvider
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.common.UserAgentBuilder
import com.dhs0319.bills.infra.crypto.RegionCodeCache
import com.dhs0319.bills.infra.crypto.AuroraEidGenerator
import com.dhs0319.bills.infra.crypto.DeviceIdentity
import com.dhs0319.bills.infra.crypto.GuestIdGenerator
import com.dhs0319.bills.infra.crypto.LegalRegionCache
import com.dhs0319.bills.infra.crypto.TicketGenerator
import com.dhs0319.bills.infra.crypto.TraceIdGenerator
import javax.inject.Inject
import javax.inject.Singleton
/**
 * RESTful 请求公共 Header 构建器
 * 按照官方顺序构建
 * 登录态从 AuthProvider 自动读取
 */
@Singleton
class BiliHeaderBuilder @Inject constructor(
    private val authProvider: AuthProvider,
    private val deviceIdentity: DeviceIdentity,
    private val metadataBuilder: BiliMetadataBuilder,
    private val regionCodeCache: RegionCodeCache,
    private val legalRegionCache: LegalRegionCache,
    private val ticketGenerator: TicketGenerator,
    private val guestIdGenerator: GuestIdGenerator
) {
    private val userAgent by lazy {
        UserAgentBuilder.buildRestfulUserAgent(deviceIdentity.model, deviceIdentity.osVer)
    }
    private val hdUserAgent by lazy {
        UserAgentBuilder.buildRestfulUserAgent(BiliConstants.MOBI_APP_HD, deviceIdentity.osVer, hd = true)
    }

    fun build(profile: BiliRestProfile = BiliRestProfile.APP): Map<String, String> {
        // 添加账号时二维码属于待登录的用户，不能附带当前账号的信息。
        val login = profile == BiliRestProfile.QR_LOGIN
        val mid = if (login) 0L else authProvider.mid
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
            put("user-agent", if (login || profile == BiliRestProfile.FEED) hdUserAgent else userAgent)
            if (mid > 0) {
                put("x-bili-aurora-eid", AuroraEidGenerator.generate(mid))
            }
            put("x-bili-locale-bin", metadataBuilder.buildLocaleBase64())
            put("x-bili-metadata-ip-region", regionCodeCache.get())
            val legalRegion = legalRegionCache.get()
            if (mid > 0 && legalRegion.isNotEmpty()) {
                put("x-bili-metadata-legal-region", legalRegion)
            }
            if (mid > 0) {
                put("x-bili-mid", mid.toString())
            }
            put("x-bili-network-bin", metadataBuilder.buildNetworkBase64())
            val ticket = if (login) "" else ticketGenerator.getTicketForHeader(mid, authProvider.accessToken)
            if (ticket.isNotEmpty()) {
                put("x-bili-ticket", ticket)
            }
            put("x-bili-trace-id", TraceIdGenerator.generate())
        }
    }
}
