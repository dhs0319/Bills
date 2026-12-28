package com.dhs0319.bills.feature.auth.sms

import com.dhs0319.bills.core.model.SmsLoginState
import org.junit.Assert.*
import org.junit.Test

class SmsLoginTest {
    @Test
    fun sendingRequiresPhoneAndIdleRequest() {
        val phone = "0".repeat(11)
        assertTrue(canSendSms(phone, 86, SmsLoginState.Idle, 0))
        assertFalse(canSendSms(phone.dropLast(1), 86, SmsLoginState.Idle, 0))
        assertFalse(canSendSms("", 1, SmsLoginState.Idle, 0))
        assertFalse(canSendSms(phone, 86, SmsLoginState.SendingSms, 0))
        assertFalse(canSendSms(phone, 86, SmsLoginState.Logging, 0))
        assertFalse(canSendSms(phone, 86, SmsLoginState.SmsSent, 1))
        assertTrue(canSendSms(phone, 86, SmsLoginState.SmsSent, 0))
    }

    @Test
    fun challengeAndVerificationBlockDuplicateRequests() {
        val challenge = SmsLoginState.NeedGeetest("", "", "")
        for (state in listOf(challenge, SmsLoginState.Logging, SmsLoginState.Success)) {
            assertFalse(canSendSms("0".repeat(11), 86, state, 0))
            assertFalse(state.canSubmitCode())
        }
    }

    @Test
    fun onlySuccessfulSendAndFailedLoginAllowSubmittingCode() {
        assertTrue(SmsLoginState.SmsSent.canSubmitCode())
        assertTrue(SmsLoginState.Error("登录失败", canRetryLogin = true).canSubmitCode())
        assertFalse(SmsLoginState.Error("发送失败").canSubmitCode())
        assertFalse(SmsLoginState.Idle.canSubmitCode())
        assertFalse(SmsLoginState.Logging.canSubmitCode())
        assertFalse(SmsLoginState.Success.canSubmitCode())
    }
}
