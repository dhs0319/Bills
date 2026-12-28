package com.dhs0319.bills.feature.auth.sms

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Arrow_drop_down
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.component.CollapsingTopBarScaffold
import com.dhs0319.bills.core.model.SmsLoginState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsLoginScreen(
    viewModel: SmsLoginViewModel = hiltViewModel(),
    onLoginSuccess: () -> Unit = {},
    onBack: () -> Unit = {},
    onSwitchToQr: () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val countryList by viewModel.countryList.collectAsStateWithLifecycle()
    val selectedCountry by viewModel.selectedCountry.collectAsStateWithLifecycle()
    val loadingCountries by viewModel.loadingCountries.collectAsStateWithLifecycle()

    var phone by rememberSaveable { mutableStateOf("") }
    var smsCode by rememberSaveable { mutableStateOf("") }
    var countryDropdownExpanded by remember { mutableStateOf(false) }

    val logging = state is SmsLoginState.Logging
    val editable = !logging && state !is SmsLoginState.SendingSms && state !is SmsLoginState.Success

    fun leave() {
        viewModel.resetState()
        onBack()
    }

    BackHandler(enabled = logging || state is SmsLoginState.SendingSms) { leave() }

    LaunchedEffect(state) {
        if (state is SmsLoginState.Success) {
            onLoginSuccess()
        }
    }

    // 极验弹窗
    val geetestState = state
    if (geetestState is SmsLoginState.NeedGeetest) key(geetestState) {
        GeetestDialog(
            gt = geetestState.gt,
            challenge = geetestState.challenge,
            onResult = { result ->
                viewModel.onGeetestResult(result, geetestState)
            },
            onDismiss = {
                if (viewModel.state.value === geetestState) viewModel.resetState()
            }
        )
    }

    CollapsingTopBarScaffold(
        topBar = { scrollBehavior ->
            TopAppBar(
                title = { Text("手机号登录") },
                navigationIcon = {
                    IconButton(onClick = { leave() }) {
                        Icon(MirroredSymbols.ArrowBack, contentDescription = "返回")
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(32.dp))

            Box {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { value ->
                        val digits = value.filter { it.isDigit() }
                        if (phone != digits) {
                            phone = digits
                            smsCode = ""
                            viewModel.resetState()
                        }
                    },
                    enabled = editable,
                    label = { Text("手机号") },
                    shape = MaterialTheme.shapes.medium,
                    prefix = {
                        Row(
                            modifier = Modifier.clickable(enabled = editable) {
                                countryDropdownExpanded = true
                                viewModel.fetchCountryCodes()
                            },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "+${selectedCountry.countryCode}",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Icon(
                                MaterialSymbols.OutlinedFilled.Arrow_drop_down,
                                contentDescription = "选择国家码",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )

                DropdownMenu(
                    expanded = countryDropdownExpanded,
                    onDismissRequest = { countryDropdownExpanded = false }
                ) {
                    if (loadingCountries) {
                        DropdownMenuItem(
                            text = { Text("加载中...") },
                            onClick = {},
                            enabled = false
                        )
                    } else {
                        countryList.forEach { country ->
                            DropdownMenuItem(
                                text = {
                                    Text("+${country.countryCode} ${country.cname}")
                                },
                                onClick = {
                                    if (country.countryCode != selectedCountry.countryCode) smsCode = ""
                                    viewModel.selectCountry(country)
                                    countryDropdownExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = smsCode,
                    enabled = editable,
                    onValueChange = { smsCode = it.filter { c -> c.isDigit() }.take(6) },
                    label = { Text("验证码") },
                    shape = MaterialTheme.shapes.medium,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(12.dp))

                SendCodeButton(viewModel, phone, selectedCountry.countryCode, state)
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = { viewModel.login(phone, code = smsCode) },
                enabled = smsCode.length == 6 && state.canSubmitCode(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (logging) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text("登录")
                }
            }

            // 错误提示
            val errorState = state
            if (errorState is SmsLoginState.Error) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = errorState.msg,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "手机号仅用于请求 B站官方接口获取鉴权信息，所有数据均保存于本地设备。请务必通过 GitHub 渠道下载本应用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))

            TextButton(onClick = {
                viewModel.resetState()
                onSwitchToQr()
            }, enabled = !logging) {
                Text("扫码登录")
            }
        }
    }
}

@Composable
private fun SendCodeButton(viewModel: SmsLoginViewModel, phone: String, cid: Int, state: SmsLoginState) {
    val countdown by viewModel.countdown.collectAsStateWithLifecycle()
    Button(
        onClick = { viewModel.sendSms(phone) },
        enabled = canSendSms(phone, cid, state, countdown),
        modifier = Modifier.height(56.dp)
    ) {
        Text(
            when {
                state is SmsLoginState.SendingSms -> "发送中..."
                countdown > 0 -> "${countdown}s"
                state.canSubmitCode() -> "重新发送"
                else -> "获取验证码"
            }
        )
    }
}
