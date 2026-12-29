package com.dhs0319.bills.feature.auth.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.dhs0319.bills.core.auth.AccountProfile
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AccountScreenTest {
    @get:Rule val compose = createComposeRule()
    private val saved = mapOf(42L to AccountProfile("测试账号", "", "", 5, 20.0))
    private var accounts by mutableStateOf<Map<Long, AccountProfile?>?>(null)
    private var currentMid by mutableStateOf(42L)
    private var loginRequests = 0

    private fun show() {
        compose.setContent {
            BiliTheme {
                AccountContent(
                    accounts = accounts,
                    currentMid = currentMid,
                    onBack = {},
                    onAddAccount = { loginRequests++ },
                    onSwitch = { currentMid = it },
                    onRemove = { accounts = accounts.orEmpty() - it },
                    onLogout = { error("切换到游客后不应退出其他账号") }
                )
            }
        }
    }

    @Test
    fun firstLoadDoesNotFlashGuestOnlyLayout() {
        show()
        compose.onNodeWithText("账号管理").assertIsDisplayed()
        compose.onNodeWithText("游客").assertDoesNotExist()
        compose.onNodeWithText("添加账号").assertDoesNotExist()
        compose.runOnIdle { accounts = saved }
        compose.onNodeWithText("测试账号").assertIsDisplayed()
        compose.onNodeWithText("游客").assertIsDisplayed()
        compose.onNodeWithText("添加账号").assertIsDisplayed()
    }

    @Test
    fun expiredAccountDisappearsAndGuestCanAddAnAccount() {
        accounts = saved
        show()
        compose.onNodeWithContentDescription("退出登录").performClick()
        compose.onNodeWithText("退出当前账号").assertIsDisplayed()
        compose.runOnIdle {
            accounts = emptyMap()
            currentMid = 0L
        }
        compose.onNodeWithText("退出当前账号").assertDoesNotExist()
        compose.onNodeWithText("测试账号").assertDoesNotExist()
        compose.onNodeWithText("游客").assertIsDisplayed()
        compose.onNodeWithText("添加账号").performClick()
        compose.runOnIdle { assertEquals(1, loginRequests) }
    }

    @Test
    fun cachedListSupportsSwitchAndRemovingLastSavedAccount() {
        accounts = saved
        show()
        compose.onNodeWithText("测试账号").assertIsDisplayed()
        compose.onNodeWithText("切换").performClick()
        compose.runOnIdle { assertEquals(0L, currentMid) }
        compose.onNodeWithContentDescription("移除").performClick()
        compose.onNodeWithText("确认").performClick()
        compose.onNodeWithText("测试账号").assertDoesNotExist()
        compose.onNodeWithText("游客").assertIsDisplayed()
        compose.onNodeWithText("添加账号").assertIsDisplayed()
    }
}
