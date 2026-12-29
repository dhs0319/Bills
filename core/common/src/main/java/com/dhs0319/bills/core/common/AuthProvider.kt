package com.dhs0319.bills.core.common

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * 登录态提供者
 * 网络层自动读取，调用方无需手动传递
 */
interface AuthProvider {
    val session: AuthSession
    val mid: Long get() = session.mid
    val accessToken: String get() = session.accessToken
}

enum class LoginCheck { SUSPECTED, REJECTED }

// 一次读取同一账号的请求信息。缓存只持有不包含凭证的标识。
class AuthSession(
    val mid: Long,
    val accessToken: String,
    val isHd: Boolean,
    val legalRegion: String = "",
    val legacyPlatform: Boolean = false
) {
    val cacheKey = Any()

    // 信号只送给发起请求的会话。多个页面同时失败时合并复核，切号后旧信号自然失效。
    private val checks = Channel<LoginCheck>(Channel.CONFLATED)
    val loginChecks = checks.receiveAsFlow()
    private var lastCheck: TimeMark? = null
    private var lastReason: LoginCheck? = null

    @Synchronized
    fun requestLoginCheck(reason: LoginCheck) {
        if (mid <= 0L || accessToken.isBlank()) return
        // 普通 gRPC 错误不能抢占随后到达的明确拒绝。
        if (lastCheck?.let { it.elapsedNow() < 30.seconds } == true &&
            (lastReason == LoginCheck.REJECTED || reason == LoginCheck.SUSPECTED)
        ) return
        lastCheck = TimeSource.Monotonic.markNow()
        lastReason = reason
        checks.trySend(reason)
    }
}
