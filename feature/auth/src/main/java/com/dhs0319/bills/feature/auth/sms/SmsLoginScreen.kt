package com.dhs0319.bills.feature.auth.sms

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Arrow_drop_down
import com.composables.icons.materialsymbols.outlinedfilled.Dialpad
import com.dhs0319.bills.core.model.CountryCode
import com.dhs0319.bills.core.model.SmsLoginState
import com.dhs0319.bills.feature.auth.login.LoginCountdown
import com.dhs0319.bills.feature.auth.login.secondsLeft

@Stable
internal class SmsInput(phone: MutableState<String>, code: MutableState<String>) {
    var phone by phone
    var code by code
}

@Composable
internal fun rememberSmsInput(countryCode: Int): SmsInput {
    val phone = rememberSaveable { mutableStateOf("") }
    val code = rememberSaveable(countryCode) { mutableStateOf("") }
    return remember(phone, code) { SmsInput(phone, code) }
}

@Composable
internal fun SmsLoginContent(
    viewModel: SmsLoginViewModel,
    state: SmsLoginState,
    input: SmsInput,
    countryCode: Int
) {
    var showCountries by remember { mutableStateOf(false) }
    if (showCountries) {
        val countries by viewModel.countryList.collectAsStateWithLifecycle()
        val loading by viewModel.loadingCountries.collectAsStateWithLifecycle()
        CountryPicker(
            countries = countries,
            loading = loading,
            onRetry = viewModel::fetchCountryCodes,
            onSelect = {
                viewModel.selectCountry(it)
                showCountries = false
            },
            onDismiss = { showCountries = false }
        )
    }
    SmsLoginForm(
        input = input,
        state = state,
        countryCode = countryCode,
        onCountryClick = {
            showCountries = true
            viewModel.fetchCountryCodes()
        },
        onPhoneChanged = viewModel::resetState,
        onLogin = viewModel::login,
        sendCode = { phone ->
            val timer by viewModel.resendTimer.collectAsStateWithLifecycle()
            SendCodeButton(phone, countryCode, state, timer, viewModel::sendSms)
        }
    )
}

@Composable
internal fun SmsLoginForm(
    input: SmsInput,
    state: SmsLoginState,
    countryCode: Int,
    onCountryClick: () -> Unit,
    onPhoneChanged: () -> Unit,
    onLogin: (String, String) -> Unit,
    sendCode: @Composable (String) -> Unit
) {
    val focus = LocalFocusManager.current
    val codeFocus = remember { FocusRequester() }
    val fontSize = MaterialTheme.typography.bodyLarge.fontSize
    val showDialpad = with(LocalDensity.current) { fontSize.toDp() <= 20.dp }
    val logging = state is SmsLoginState.Logging
    val editable = !state.isBusy()
    val canLogin = input.code.length == 6 && state.canSubmitCode()
    fun submit() {
        if (canLogin) {
            focus.clearFocus()
            onLogin(input.phone, input.code)
        }
    }

    val colors = MaterialTheme.colorScheme
    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedBorderColor = colors.outlineVariant,
        focusedContainerColor = colors.surfaceContainerLow,
        unfocusedContainerColor = colors.surfaceContainerLow
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        OutlinedTextField(
            value = input.phone,
            onValueChange = { value ->
                val digits = value.filter(Char::isDigit)
                if (input.phone != digits) {
                    input.phone = digits
                    input.code = ""
                    onPhoneChanged()
                }
            },
            enabled = editable,
            placeholder = { Text("手机号") },
            leadingIcon = {
                Row(
                    modifier = Modifier
                        .clickable(enabled = editable) {
                            focus.clearFocus()
                            onCountryClick()
                        }
                        .heightIn(min = 48.dp)
                        .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("+$countryCode", style = MaterialTheme.typography.bodyLarge)
                    Icon(
                        MaterialSymbols.OutlinedFilled.Arrow_drop_down,
                        contentDescription = "选择国家码",
                        modifier = Modifier.size(20.dp)
                    )
                    VerticalDivider(Modifier.height(20.dp))
                }
            },
            colors = fieldColors,
            shape = MaterialTheme.shapes.large,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { codeFocus.requestFocus() }),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = input.code,
            onValueChange = { input.code = it.filter(Char::isDigit).take(6) },
            enabled = editable,
            placeholder = { Text("验证码") },
            leadingIcon = if (showDialpad) {
                { Icon(MaterialSymbols.OutlinedFilled.Dialpad, contentDescription = null) }
            } else null,
            trailingIcon = { sendCode(input.phone) },
            colors = fieldColors,
            shape = MaterialTheme.shapes.large,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (canLogin) submit() else focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth().focusRequester(codeFocus)
        )
        if (state is SmsLoginState.Error) {
            Text(state.msg, color = colors.error, style = MaterialTheme.typography.bodyMedium)
        }
        Button(
            onClick = { submit() },
            enabled = canLogin,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) {
            if (logging) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(if (logging) "登录中…" else "登录", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
internal fun SendCodeButton(
    phone: String,
    countryCode: Int,
    state: SmsLoginState,
    timer: LoginCountdown?,
    onSend: (String) -> Unit
) {
    val countdown = timer?.secondsLeft() ?: 0L
    TextButton(
        onClick = { onSend(phone) },
        enabled = canSendSms(phone, countryCode, state, countdown),
        modifier = Modifier.padding(end = 4.dp),
        contentPadding = PaddingValues(horizontal = 12.dp)
    ) {
        Text(
            when {
                state is SmsLoginState.SendingSms -> "发送中…"
                countdown > 0 -> "${countdown}s"
                state.canSubmitCode() -> "重新发送"
                else -> "获取验证码"
            }
        )
    }
}

@Composable
internal fun CountryPicker(
    countries: List<CountryCode>,
    loading: Boolean,
    onRetry: () -> Unit,
    onSelect: (CountryCode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择国家或地区") },
        text = {
            when {
                loading -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                }
                countries.isEmpty() -> TextButton(onClick = onRetry) { Text("加载失败，点击重试") }
                else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(countries, key = { "${it.countryCode}-${it.cname}" }) { country ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onSelect(country) }
                                .heightIn(min = 48.dp).padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(country.cname, modifier = Modifier.weight(1f))
                            Text("+${country.countryCode}", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}
