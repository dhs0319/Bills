package com.dhs0319.bills.core.model

sealed class SmsLoginState {
    data object Idle : SmsLoginState()
    data object SendingSms : SmsLoginState()
    data object SmsSent : SmsLoginState()
    // 每次挑战独立处理，即使服务端返回相同字段也要重新创建验证弹窗。
    class NeedGeetest(
        val gt: String,
        val challenge: String,
        val token: String
    ) : SmsLoginState()
    data object Logging : SmsLoginState()
    data object Success : SmsLoginState()
    data class Error(val msg: String, val canRetryLogin: Boolean = false) : SmsLoginState()
}

data class GeetestResult(
    val validate: String,
    val seccode: String,
    val challenge: String
)

data class CountryCode(
    val countryCode: Int,
    val cname: String
)

data class CountryListResponse(
    val default: CountryCode,
    val list: List<CountryCode>
)
