package com.dhs0319.bills.feature.auth.login

import android.os.SystemClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.designsystem.theme.ThemeConfig
import com.dhs0319.bills.core.designsystem.theme.ThemeMode
import com.dhs0319.bills.core.model.CountryCode
import com.dhs0319.bills.core.model.SmsLoginState
import com.dhs0319.bills.feature.auth.sms.CountryPicker
import com.dhs0319.bills.feature.auth.sms.SendCodeButton
import com.dhs0319.bills.feature.auth.sms.SmsLoginForm
import com.dhs0319.bills.feature.auth.sms.rememberSmsInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LoginScreenTest {
    @get:Rule val compose = createComposeRule()

    private var useQr by mutableStateOf(false)
    private var smsState by mutableStateOf<SmsLoginState>(SmsLoginState.Idle)
    private var resendTimer by mutableStateOf<LoginCountdown?>(null)
    private var country by mutableStateOf(86)
    private var qrState by mutableStateOf<QrUiState>(QrUiState.Loading)
    private var submitted = false
    private var windowSize by mutableStateOf(DpSize(390.dp, 820.dp))

    private fun show(
        size: DpSize = windowSize,
        config: ThemeConfig = ThemeConfig()
    ) {
        windowSize = size
        compose.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(windowSize)) {
                BiliTheme(config) {
                    val input = rememberSmsInput(country)
                    LoginContent(
                        useQr = useQr,
                        canSwitch = !loginBusy(smsState, qrState),
                        onSelect = { useQr = it },
                        onBack = {},
                        smsContent = {
                            SmsLoginForm(
                                input = input,
                                state = smsState,
                                countryCode = country,
                                onCountryClick = { country = 1 },
                                onPhoneChanged = { smsState = SmsLoginState.Idle },
                                onLogin = { phone, code ->
                                    submitted = phone == "0".repeat(11) && code == "123456"
                                },
                                sendCode = { phone ->
                                    SendCodeButton(phone, country, smsState, resendTimer) {
                                        smsState = SmsLoginState.SmsSent
                                        resendTimer = LoginCountdown(SystemClock.elapsedRealtime(), 60L)
                                    }
                                }
                            )
                        },
                        qrContent = { compact ->
                            QrLoginPanel(qrState, compact) { qrState = QrUiState.Loading }
                        }
                    )
                }
            }
        }
    }

    private fun showCode() {
        qrState = QrUiState.Active(generateQrCode("test-only"), LoginCountdown(SystemClock.elapsedRealtime(), 180L))
        useQr = true
    }

    @Test
    fun switchingBackKeepsInputAndCurrentCountdown() {
        show()
        compose.onNodeWithText("短信登录").assertIsSelected()
        compose.onNodeWithText("+86").assertIsDisplayed()
        compose.onNodeWithText("获取验证码").assertIsNotEnabled()
        compose.onNodeWithText("手机号").performTextInput("0".repeat(11))
        compose.onAllNodes(hasSetTextAction())[0].performImeAction()
        compose.onAllNodes(hasSetTextAction())[1].assertIsFocused()
        compose.onNodeWithText("获取验证码").performClick()
        compose.onNodeWithText("验证码").performTextInput("123456")
        compose.onNodeWithText("扫码登录").performClick()
        compose.onNodeWithText("正在获取二维码…").assertIsDisplayed()
        val timer = hasClickAction() and hasText("s", substring = true)
        compose.onNode(timer).assertDoesNotExist()
        compose.onNodeWithText("短信登录").performClick()
        compose.onNode(timer).assertIsNotEnabled()
        compose.onNode(hasText("登录") and hasClickAction()).performClick()
        compose.runOnIdle { assertTrue(submitted) }
    }

    @Test
    fun expiredCooldownAllowsResendingWhenSwitchingBack() {
        show()
        compose.onNodeWithText("手机号").performTextInput("0".repeat(11))
        compose.onNodeWithText("获取验证码").performClick()
        compose.onNodeWithText("扫码登录").performClick()
        compose.runOnIdle { resendTimer = LoginCountdown(SystemClock.elapsedRealtime() - 60_000L, 60L) }
        compose.onNodeWithText("短信登录").performClick()
        compose.onNodeWithText("重新发送").assertIsEnabled().performClick()
        compose.onNode(hasClickAction() and hasText("s", substring = true)).assertIsNotEnabled()
    }

    @Test
    fun pausedSmsButtonSkipsTicksAndCatchesUpOnResume() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        val timer = LoginCountdown(SystemClock.elapsedRealtime(), 2L)
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                SendCodeButton("0".repeat(11), 86, SmsLoginState.SmsSent, timer) {}
            }
        }
        val button = compose.onNode(hasClickAction()).assertIsNotEnabled()
        compose.waitUntil(4_000) { timer.remainingMillis(SystemClock.elapsedRealtime()) == 0L }
        button.assertIsNotEnabled()
        compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.onNodeWithText("重新发送").assertIsEnabled()
    }

    @Test
    fun resizingFromSingleToSplitLayoutKeepsPhoneAndCode() {
        show()
        compose.onNodeWithText("手机号").performTextInput("0".repeat(11))
        compose.onNodeWithText("获取验证码").performClick()
        compose.onNodeWithText("验证码").performTextInput("123456")
        compose.runOnIdle { windowSize = DpSize(800.dp, 360.dp) }
        compose.onNode(hasText("登录") and hasClickAction()).performScrollTo().performClick()
        compose.runOnIdle { assertTrue(submitted) }
    }

    @Test
    fun changingCountryClearsCodeAndSubmittingLocksSelector() {
        show(DpSize(320.dp, 640.dp), ThemeConfig(fontScale = 1.4f))
        compose.onNodeWithText("验证码").performTextInput("123")
        compose.onNodeWithContentDescription("选择国家码").performClick()
        compose.onNodeWithText("+1").assertIsDisplayed()
        compose.onNodeWithText("123").assertDoesNotExist()
        compose.runOnIdle {
            smsState = SmsLoginState.Logging
        }
        compose.onNodeWithText("扫码登录").assertIsNotEnabled()
        compose.onNodeWithText("登录中…").assertIsDisplayed()
    }

    @Test
    fun countryPickerCanRetryAndSelectRegionsSharingACode() {
        var countries by mutableStateOf(emptyList<CountryCode>())
        var chosen: CountryCode? = null
        compose.setContent {
            BiliTheme {
                CountryPicker(
                    countries = countries,
                    loading = false,
                    onRetry = { countries = listOf(CountryCode(1, "美国"), CountryCode(1, "加拿大")) },
                    onSelect = { chosen = it },
                    onDismiss = {}
                )
            }
        }
        compose.onNodeWithText("加载失败，点击重试").performClick()
        compose.onNodeWithText("加拿大").performClick()
        compose.runOnIdle { assertEquals("加拿大", chosen?.cname) }
    }

    @Test
    fun qrConfirmationLocksMethodAndRemovesCode() {
        showCode()
        show()
        compose.onNodeWithText("保存到相册").assertIsDisplayed()
        compose.runOnIdle { qrState = QrUiState.SigningIn }
        compose.onNodeWithText("短信登录").assertIsNotEnabled()
        compose.onNodeWithContentDescription("哔哩哔哩登录二维码").assertDoesNotExist()
        compose.onNodeWithText("正在验证账号…").assertIsDisplayed()
    }

    @Test
    fun landscapeKeepsQrActionsReachableAndCanRetry() {
        showCode()
        show(DpSize(800.dp, 360.dp))
        val qr = compose.onNodeWithContentDescription("哔哩哔哩登录二维码").assertIsDisplayed()
        val selector = compose.onNodeWithText("扫码登录").assertIsSelected()
        assertTrue(qr.fetchSemanticsNode().boundsInRoot.left > selector.fetchSemanticsNode().boundsInRoot.right)
        compose.onNodeWithText("保存到相册").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { qrState = QrUiState.Error("二维码已过期，请刷新") }
        compose.onNodeWithText("二维码已过期，请刷新").assertIsDisplayed()
        compose.onNodeWithText("刷新二维码").performClick()
        compose.runOnIdle { assertEquals(QrUiState.Loading, qrState) }
    }

    @Test
    fun smallLandscapeShowsWholeQrCode() {
        showCode()
        show(DpSize(640.dp, 320.dp))
        val qr = compose.onNodeWithContentDescription("哔哩哔哩登录二维码")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(qr.width, qr.height, 2f)
        compose.onNodeWithText("保存到相册").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun portraitTabletCentersCodeAndKeepsInstructionsBelow() {
        showCode()
        show(DpSize(840.dp, 1100.dp), ThemeConfig(themeMode = ThemeMode.DARK))
        val qr = compose.onNodeWithContentDescription("哔哩哔哩登录二维码").fetchSemanticsNode().boundsInRoot
        assertEquals(compose.onRoot().fetchSemanticsNode().boundsInRoot.center.x, qr.center.x, 2f)
        assertTrue(compose.onNodeWithText("登录说明").fetchSemanticsNode().boundsInRoot.top > qr.bottom)
    }

    @Test
    fun landscapeTabletShowsInstructionsNextToForm() {
        show(DpSize(1280.dp, 800.dp))
        val notice = compose.onNodeWithText("登录说明").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val phone = compose.onNodeWithText("手机号").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(notice.right < phone.left)
    }
}
