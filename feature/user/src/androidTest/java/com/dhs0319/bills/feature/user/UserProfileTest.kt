package com.dhs0319.bills.feature.user

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.auth.MineProfile
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.designsystem.theme.ThemeConfig
import com.dhs0319.bills.core.designsystem.theme.ThemeMode
import com.dhs0319.bills.core.model.User
import com.dhs0319.bills.feature.user.collage.UserCollageSection
import com.dhs0319.bills.feature.user.collage.rememberUserCollagePalette
import com.dhs0319.bills.feature.user.component.AccountExpiredDialog
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class UserProfileTest {
    @get:Rule val compose = createComposeRule()
    private var state by mutableStateOf(UserUiState())
    private var openedAccount = false

    private fun show(mode: ThemeMode) {
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = mode)) {
                UserScreen(
                    state = state,
                    onNavigateToAccount = { openedAccount = true },
                    onNavigateToSettings = {},
                    onNavigate = {},
                    onNavigateToDownload = {},
                    themeMode = mode,
                    onThemeModeChange = {},
                    onOpenSpace = {}
                )
            }
        }
    }

    @Test
    fun accountFallbackDoesNotShowLoginAndSwitchingToGuestClearsIt() {
        val user = User(42, "测试账号", "", following = 12)
        state = UserUiState(MineProfile(mid = user.mid))
        show(ThemeMode.DARK)
        compose.onNodeWithText("点击登录").assertDoesNotExist()
        compose.onNodeWithText("UID: 42").assertIsDisplayed()
        compose.runOnIdle { state = UserUiState(MineProfile(user)) }
        compose.onNodeWithText(user.name).assertIsDisplayed()
        compose.onNodeWithText("账号已过期，请重新登录").assertDoesNotExist()
        compose.onNodeWithText("硬币 0.0", substring = true).assertIsDisplayed()
        compose.onAllNodesWithText("--").assertCountEquals(3)
        compose.runOnIdle { state = UserUiState(MineProfile(user, hasStats = true)) }
        compose.onNodeWithText("12").assertIsDisplayed()
        compose.runOnIdle { state = UserUiState() }
        compose.onNodeWithText(user.name).assertDoesNotExist()
        compose.onNodeWithText("点击登录").performClick()
        compose.runOnIdle { assertTrue(openedAccount) }
    }

    @Test
    fun shortLandscapeWithLargeTextKeepsBothColumnsReachable() {
        val user = User(42, "横屏测试账号", "", following = 123)
        compose.setContent {
            BiliTheme {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 1.5f)) {
                    Box(Modifier.size(720.dp, 180.dp)) {
                        UserCollageSection(
                            profile = MineProfile(user, hasStats = true),
                            onNavigateToAccount = {},
                            onOpenSpace = {},
                            onNavigate = {},
                            onNavigateToDownload = {},
                            palette = rememberUserCollagePalette()
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("123").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("稍后再看").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun expiredDialogOnlyNeedsAcknowledgement() {
        state = UserUiState(MineProfile(expired = true))
        compose.setContent {
            BiliTheme {
                if (state.showAccountExpiredDialog) {
                    AccountExpiredDialog { state = state.copy(showAccountExpiredDialog = false) }
                }
            }
        }
        compose.onNodeWithText("账号已过期，请重新登录").assertIsDisplayed()
        compose.onNodeWithText("重新登录").assertDoesNotExist()
        compose.onNodeWithText("知道了").performClick()
        compose.onNodeWithText("账号已过期，请重新登录").assertDoesNotExist()
    }

    @Test
    fun expiredDialogSupportsLargeTextInDarkMode() {
        var visible by mutableStateOf(true)
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = ThemeMode.DARK)) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                    if (visible) AccountExpiredDialog { visible = false }
                }
            }
        }
        val message = compose.onNodeWithText("账号已过期，请重新登录").assertIsDisplayed()
        val button = compose.onNodeWithText("知道了").assertIsDisplayed()
        val bounds = button.fetchSemanticsNode().boundsInRoot
        assertTrue(message.fetchSemanticsNode().boundsInRoot.bottom <= bounds.top)
        assertTrue(bounds.height >= button.fetchSemanticsNode().size.height - 1f)
        button.performTouchInput { click(center) }
        message.assertDoesNotExist()
    }
}
