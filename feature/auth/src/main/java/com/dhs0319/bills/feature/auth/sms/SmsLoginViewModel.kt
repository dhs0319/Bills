package com.dhs0319.bills.feature.auth.sms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.auth.LoginValidationException
import com.dhs0319.bills.core.model.CountryCode
import com.dhs0319.bills.core.model.GeetestResult
import com.dhs0319.bills.core.model.SmsCodeResult
import com.dhs0319.bills.core.model.SmsLoginState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

internal fun canSendSms(tel: String, cid: Int, state: SmsLoginState, countdown: Int): Boolean =
    countdown == 0 && tel.isNotBlank() && (cid != 86 || tel.length == 11) &&
        (state is SmsLoginState.Idle || state is SmsLoginState.SmsSent || state is SmsLoginState.Error)

internal fun SmsLoginState.canSubmitCode() =
    this is SmsLoginState.SmsSent || (this is SmsLoginState.Error && canRetryLogin)

@HiltViewModel
class SmsLoginViewModel @Inject constructor(
    private val authRepo: AuthRepository
) : ViewModel() {

    private val _state = MutableStateFlow<SmsLoginState>(SmsLoginState.Idle)
    val state: StateFlow<SmsLoginState> = _state.asStateFlow()

    private val _countdown = MutableStateFlow(0)
    val countdown: StateFlow<Int> = _countdown.asStateFlow()

    private var countdownJob: Job? = null
    private var sentCode: SmsCodeResult? = null
    private var pendingTel = ""

    private val _countryList = MutableStateFlow<List<CountryCode>>(emptyList())
    val countryList: StateFlow<List<CountryCode>> = _countryList.asStateFlow()

    private val _selectedCountry = MutableStateFlow(CountryCode(countryCode = 86, cname = "中国大陆"))
    val selectedCountry: StateFlow<CountryCode> = _selectedCountry.asStateFlow()

    private val _loadingCountries = MutableStateFlow(false)
    val loadingCountries: StateFlow<Boolean> = _loadingCountries.asStateFlow()

    fun fetchCountryCodes() {
        if (_loadingCountries.value || _countryList.value.isNotEmpty()) return
        viewModelScope.launch {
            _loadingCountries.value = true
            try {
                authRepo.getCountryCodes().onSuccess { response ->
                    _countryList.value = response.list
                    if (pendingTel.isEmpty()) _selectedCountry.value = response.default
                }
            } finally {
                _loadingCountries.value = false
            }
        }
    }

    fun selectCountry(country: CountryCode) {
        if (country.countryCode == _selectedCountry.value.countryCode) return
        resetState()
        _selectedCountry.value = country
    }

    fun sendSms(tel: String) {
        val cid = _selectedCountry.value.countryCode
        if (!canSendSms(tel, cid, _state.value, _countdown.value)) return
        sentCode = null
        pendingTel = tel
        doSendSms(tel, cid)
    }

    private fun doSendSms(
        tel: String, cid: Int,
        geeValidate: String = "", geeSeccode: String = "",
        geeChallenge: String = "", recaptchaToken: String = ""
    ) {
        viewModelScope.launch {
            _state.value = SmsLoginState.SendingSms

            authRepo.sendSmsCode(tel, cid, geeValidate, geeSeccode, geeChallenge, recaptchaToken)
                .onSuccess { result ->
                    if (result.needGeetest) {
                        _state.value = SmsLoginState.NeedGeetest(
                            gt = result.geeGt,
                            challenge = result.geeChallenge,
                            token = result.recaptchaToken
                        )
                    } else {
                        sentCode = result
                        _state.value = SmsLoginState.SmsSent
                        startCountdown()
                    }
                }
                .onFailure { e ->
                    _state.value = SmsLoginState.Error(e.message ?: "发送验证码失败")
                }
        }
    }

    fun onGeetestResult(result: GeetestResult, challenge: SmsLoginState.NeedGeetest) {
        if (_state.value !== challenge) return
        doSendSms(
            tel = pendingTel,
            cid = _selectedCountry.value.countryCode,
            geeValidate = result.validate,
            geeSeccode = result.seccode,
            geeChallenge = result.challenge,
            recaptchaToken = challenge.token
        )
    }

    fun login(tel: String, code: String) {
        val cid = _selectedCountry.value.countryCode
        val sent = sentCode ?: return
        if (tel != pendingTel || code.length != 6 || !_state.value.canSubmitCode()) return
        viewModelScope.launch {
            _state.value = SmsLoginState.Logging

            authRepo.loginBySms(tel, cid, code, sent)
                .onSuccess {
                    sentCode = null
                    _state.value = SmsLoginState.Success
                }
                .onFailure { e ->
                    val retryCode = e !is LoginValidationException
                    if (!retryCode) sentCode = null
                    _state.value = SmsLoginState.Error(e.message ?: "登录失败", canRetryLogin = retryCode)
                }
        }
    }

    fun resetState() {
        countdownJob?.cancel()
        countdownJob = null
        _countdown.value = 0
        sentCode = null
        pendingTel = ""
        _state.value = SmsLoginState.Idle
    }

    private fun startCountdown() {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (i in 60 downTo 1) {
                _countdown.value = i
                delay(1000)
            }
            _countdown.value = 0
        }
    }
}
