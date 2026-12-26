package com.dhs0319.bills.infra.network

import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.common.BiliConstants

/**
 * RESTful 签名 profile
 *
 * 不同接口使用的 appkey、appsec、build、mobi_app 并不完全相同，
 * 调用方必须显式选择 profile，不能靠拦截器在末尾偷偷改参数
 */
enum class BiliRestProfile(
    val appKey: String,
    val appSec: String,
    val appKeyName: String,
    val build: String,
    val mobiApp: String,
    val statistics: String
) {
    APP(
        appKey = BiliConstants.APP_KEY,
        appSec = BiliConstants.APP_SEC,
        appKeyName = BiliConstants.APP_KEY_NAME,
        build = BiliConstants.BUILD_STR,
        mobiApp = BiliConstants.MOBI_APP,
        statistics = BiliConstants.STATISTICS_JSON
    ),
    // 推荐沿用当前账号与普通 App 签名，查询参数和请求头使用平板标识以增加首批卡片数。
    FEED(
        appKey = BiliConstants.APP_KEY,
        appSec = BiliConstants.APP_SEC,
        appKeyName = BiliConstants.APP_KEY_NAME_HD,
        build = "8430300",
        mobiApp = BiliConstants.MOBI_APP_HD,
        statistics = """{"appId":1,"platform":3,"version":"8.43.0","abtest":""}"""
    ),
    HD(
        appKey = BiliConstants.APP_KEY_HD,
        appSec = BiliConstants.APP_SEC_HD,
        appKeyName = BiliConstants.APP_KEY_NAME_HD,
        build = BiliConstants.BUILD_STR_HD,
        mobiApp = BiliConstants.MOBI_APP_HD,
        statistics = BiliConstants.STATISTICS_JSON_HD
    ),
    // 登录请求不附带已登录账号的信息。
    QR_LOGIN(HD.appKey, HD.appSec, HD.appKeyName, HD.build, HD.mobiApp, HD.statistics),
    SMS(
        appKey = BiliConstants.APP_KEY_SMS,
        appSec = BiliConstants.APP_SEC_SMS,
        appKeyName = BiliConstants.APP_KEY_NAME,
        build = BiliConstants.BUILD_STR,
        mobiApp = BiliConstants.MOBI_APP,
        statistics = BiliConstants.STATISTICS_JSON
    );

    val isLogin get() = this == QR_LOGIN || this == SMS
    val channel get() = if (mobiApp == BiliConstants.MOBI_APP_HD) "master" else BiliConstants.CHANNEL
}

val AuthSession.appProfile: BiliRestProfile
    get() = if (isHd) BiliRestProfile.HD else BiliRestProfile.APP

val AuthSession.feedProfile: BiliRestProfile
    get() = if (isHd) BiliRestProfile.HD else BiliRestProfile.FEED
