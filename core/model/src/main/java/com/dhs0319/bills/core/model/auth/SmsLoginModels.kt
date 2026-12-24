package com.dhs0319.bills.core.model

sealed class SmsLoginState {
    data object Idle : SmsLoginState()
    data object SendingSms : SmsLoginState()
    data object SmsSent : SmsLoginState()
    data class NeedGeetest(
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

class SmsCodeResult(
    val loginSessionId: String = "",
    val captchaKey: String = "",
    val needGeetest: Boolean = false,
    val geeGt: String = "",
    val geeChallenge: String = "",
    val recaptchaToken: String = ""
)

data class CountryCode(
    val countryCode: Int,
    val cname: String
)

data class CountryListResponse(
    val default: CountryCode,
    val list: List<CountryCode>
)
