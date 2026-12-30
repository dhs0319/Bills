package com.dhs0319.bills.feature.auth.sms

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.auth.LoginValidationException
import com.dhs0319.bills.core.auth.SmsCodeResult
import com.dhs0319.bills.core.model.CountryCode
import com.dhs0319.bills.core.model.GeetestResult
import com.dhs0319.bills.core.model.SmsLoginState
import com.dhs0319.bills.feature.auth.login.LoginCountdown
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

internal fun SmsLoginState.isBusy() = when (this) {
    SmsLoginState.Idle, SmsLoginState.SmsSent, is SmsLoginState.Error -> false
    SmsLoginState.SendingSms, is SmsLoginState.NeedGeetest, SmsLoginState.Logging, SmsLoginState.Success -> true
}

internal fun canSendSms(tel: String, cid: Int, state: SmsLoginState, countdown: Long): Boolean =
    countdown == 0L && !state.isBusy() && tel.isNotBlank() && (cid != 86 || tel.length == 11)

internal fun SmsLoginState.canSubmitCode() =
    this is SmsLoginState.SmsSent || (this is SmsLoginState.Error && canRetryLogin)

@HiltViewModel
class SmsLoginViewModel @Inject constructor(
    private val authRepo: AuthRepository
) : ViewModel() {

    private val _state = MutableStateFlow<SmsLoginState>(SmsLoginState.Idle)
    val state: StateFlow<SmsLoginState> = _state.asStateFlow()

    private val _resendTimer = MutableStateFlow<LoginCountdown?>(null)
    internal val resendTimer = _resendTimer.asStateFlow()

    private var request: Job? = null
    private var pending: SmsCodeResult? = null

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
                    if (_state.value == SmsLoginState.Idle) _selectedCountry.value = response.default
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
        val remaining = _resendTimer.value?.remainingSeconds(SystemClock.elapsedRealtime()) ?: 0L
        if (!canSendSms(tel, cid, _state.value, remaining)) return
        send { authRepo.sendSmsCode(tel, cid) }
    }

    fun onGeetestResult(result: GeetestResult, challenge: SmsLoginState.NeedGeetest) {
        val previous = pending as? SmsCodeResult.Challenge ?: return
        if (_state.value !== challenge || previous.state !== challenge) return
        send { authRepo.continueSms(previous, result) }
    }

    private fun send(action: suspend () -> Result<SmsCodeResult>) {
        pending = null
        _state.value = SmsLoginState.SendingSms
        request = viewModelScope.launch {
            val response = action()
            ensureActive()
            val result = response.getOrElse {
                _state.value = SmsLoginState.Error(it.message ?: "发送验证码失败")
                return@launch
            }
            pending = result
            when (result) {
                is SmsCodeResult.Challenge -> _state.value = result.state
                is SmsCodeResult.Sent -> {
                    _resendTimer.value = LoginCountdown(SystemClock.elapsedRealtime(), 60L)
                    _state.value = SmsLoginState.SmsSent
                }
            }
        }
    }

    fun login(tel: String, code: String) {
        val sent = pending as? SmsCodeResult.Sent ?: return
        if (code.length != 6 || !_state.value.canSubmitCode()) return
        if (!sent.matches(tel, _selectedCountry.value.countryCode)) return
        _state.value = SmsLoginState.Logging
        request = viewModelScope.launch {
            val response = authRepo.loginBySms(code, sent)
            ensureActive()
            response.onSuccess {
                pending = null
                _state.value = SmsLoginState.Success
            }.onFailure { e ->
                val retryCode = e !is LoginValidationException
                if (!retryCode) pending = null
                _state.value = SmsLoginState.Error(e.message ?: "登录失败", canRetryLogin = retryCode)
            }
        }
    }

    fun resetState() {
        if (_state.value == SmsLoginState.Idle) return
        request?.cancel()
        request = null
        _resendTimer.value = null
        pending = null
        _state.value = SmsLoginState.Idle
    }
}
