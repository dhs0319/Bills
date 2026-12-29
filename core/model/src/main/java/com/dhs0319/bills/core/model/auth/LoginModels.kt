package com.dhs0319.bills.core.model

// 旧版账号没有记录平台，保留原有请求方式直到重新登录。
enum class LoginPlatform {
    UNKNOWN, ANDROID, ANDROID_HD;

    companion object {
        fun fromStorage(name: String?) = entries.firstOrNull { it.name == name } ?: UNKNOWN
    }
}

/**
 * 登录凭证
 */
data class LoginCredential(
    val mid: Long,                    // 用户 ID
    val accessToken: String,          // 访问令牌
    val refreshToken: String,         // 刷新令牌
    val expiresIn: Long,              // 过期时间（秒）
    val cookies: List<Cookie>,
    val platform: LoginPlatform = LoginPlatform.UNKNOWN
)

/**
 * Cookie 数据
 */
data class Cookie(
    val name: String,
    val value: String,
    val httpOnly: Boolean,
    val expires: Long,
    val secure: Boolean
)
