package com.dhs0319.bills.feature.auth.login

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Qr_code_scanner
import com.composables.icons.materialsymbols.outlinedfilled.Sms
import com.composables.icons.materialsymbols.outlinedfilled.Verified_user
import com.dhs0319.bills.core.designsystem.component.CollapsingTopBarScaffold
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.model.SmsLoginState
import com.dhs0319.bills.feature.auth.sms.GeetestDialog
import com.dhs0319.bills.feature.auth.sms.SmsLoginContent
import com.dhs0319.bills.feature.auth.sms.SmsLoginViewModel
import com.dhs0319.bills.feature.auth.sms.isBusy
import com.dhs0319.bills.feature.auth.sms.rememberSmsInput

@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit,
    onBack: () -> Unit,
    sms: SmsLoginViewModel = hiltViewModel(),
    qr: LoginViewModel = hiltViewModel()
) {
    var useQr by rememberSaveable { mutableStateOf(false) }
    val smsState by sms.state.collectAsStateWithLifecycle()
    val selectedCountry by sms.selectedCountry.collectAsStateWithLifecycle()
    // 输入状态独立于登录方式和分栏，切换窗口尺寸时复用同一份内容。
    val input = rememberSmsInput(selectedCountry.countryCode)
    val qrState by qr.state.collectAsStateWithLifecycle()
    val success = smsState == SmsLoginState.Success || qrState == QrUiState.Success
    val busy = loginBusy(smsState, qrState)

    fun leave() {
        sms.resetState()
        qr.cancelLogin()
        onBack()
    }

    BackHandler(enabled = busy && !success) { leave() }
    LaunchedEffect(success) {
        if (success) onLoginSuccess()
    }
    if (useQr) {
        LifecycleResumeEffect(qr) {
            qr.resume()
            onPauseOrDispose { qr.pause() }
        }
    }
    val challenge = smsState as? SmsLoginState.NeedGeetest
    if (challenge != null) key(challenge) {
        GeetestDialog(
            gt = challenge.gt,
            challenge = challenge.challenge,
            onResult = { sms.onGeetestResult(it, challenge) },
            onDismiss = { if (sms.state.value === challenge) sms.resetState() }
        )
    }

    LoginContent(
        useQr = useQr,
        canSwitch = !busy,
        onSelect = { selected ->
            // 切换事件可能早于状态重组，提交登录后不能再启动另一种方式。
            if (!loginBusy(sms.state.value, qr.state.value)) {
                if (!selected) qr.pause()
                useQr = selected
            }
        },
        onBack = { leave() },
        smsContent = { SmsLoginContent(sms, smsState, input, selectedCountry.countryCode) },
        qrContent = { compact -> QrLoginPanel(qrState, compact, qr::refresh) }
    )
}

internal fun loginBusy(sms: SmsLoginState, qr: QrUiState) =
    sms.isBusy() || qr == QrUiState.SigningIn || qr == QrUiState.Success

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LoginContent(
    useQr: Boolean,
    canSwitch: Boolean,
    onSelect: (Boolean) -> Unit,
    onBack: () -> Unit,
    smsContent: @Composable () -> Unit,
    qrContent: @Composable (compact: Boolean) -> Unit
) {
    val focus = LocalFocusManager.current
    val selector: @Composable () -> Unit = {
        LoginMethodSelector(useQr, canSwitch) { selected ->
            if (selected != useQr) {
                focus.clearFocus()
                onSelect(selected)
            }
        }
    }

    CollapsingTopBarScaffold(
        topBar = { behavior ->
            TopAppBar(
                title = { Text("登录") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(MirroredSymbols.ArrowBack, contentDescription = "返回")
                    }
                },
                scrollBehavior = behavior
            )
        }
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            // 在键盘和收起的顶栏影响内容高度前确定分栏，避免输入时切换布局。
            val wide = maxWidth >= 560.dp && maxWidth > maxHeight
            val compact = wide && maxHeight < 500.dp
            val gap = if (compact) 16.dp else 32.dp
            val top = if (compact) 8.dp else 20.dp
            val panel: @Composable () -> Unit = {
                if (useQr) {
                    qrContent(compact)
                } else {
                    smsContent()
                }
            }
            val body = Modifier.padding(padding).imePadding()
            val panelScroll = key(useQr, wide) { rememberScrollState() }
            if (wide) {
                Row(
                    modifier = body.widthIn(max = 960.dp).fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    Column(
                        modifier = Modifier.weight(0.43f).verticalScroll(rememberScrollState())
                            .padding(top = top, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        selector()
                        LoginNotice(useQr)
                    }
                    Column(
                        modifier = Modifier.weight(0.57f).verticalScroll(panelScroll)
                            .padding(top = top, bottom = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        panel()
                    }
                }
            } else {
                Column(
                    modifier = body.widthIn(max = 480.dp).fillMaxWidth()
                        .verticalScroll(panelScroll).padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    selector()
                    panel()
                    LoginNotice(useQr)
                }
            }
        }
    }
}

@Composable
private fun LoginMethodSelector(useQr: Boolean, enabled: Boolean, onSelect: (Boolean) -> Unit) {
    val labelSize = MaterialTheme.typography.labelLarge.fontSize
    val textSize = with(LocalDensity.current) { labelSize.toDp() }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val showIcons = maxWidth >= 120.dp + textSize * 8
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            repeat(2) { index ->
                val qr = index == 1
                SegmentedButton(
                    selected = qr == useQr,
                    onClick = { onSelect(qr) },
                    enabled = enabled,
                    shape = SegmentedButtonDefaults.itemShape(index, 2),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        activeBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                    icon = {
                        if (showIcons) {
                            Icon(
                                if (qr) MaterialSymbols.OutlinedFilled.Qr_code_scanner else MaterialSymbols.OutlinedFilled.Sms,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                ) {
                    Text(if (qr) "扫码登录" else "短信登录")
                }
            }
        }
    }
}

@Composable
private fun LoginNotice(useQr: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                MaterialSymbols.OutlinedFilled.Verified_user,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("登录说明", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = if (useQr) {
                        "登录二维码仅供本人使用，请勿分享给他人。请通过 GitHub 下载本应用。"
                    } else {
                        "手机号仅用于向哔哩哔哩官方接口请求登录，登录信息保存在本机。请通过 GitHub 下载本应用。"
                    },
                    style = MaterialTheme.typography.bodySmall.let { it.copy(lineHeight = it.fontSize * 1.5f) },
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}
