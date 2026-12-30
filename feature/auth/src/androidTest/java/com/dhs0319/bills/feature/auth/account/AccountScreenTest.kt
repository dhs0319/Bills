package com.dhs0319.bills.feature.auth.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.auth.AccountProfile
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.designsystem.theme.ThemeConfig
import com.dhs0319.bills.core.designsystem.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AccountScreenTest {
    @get:Rule val compose = createComposeRule()
    private val saved = mapOf(42L to AccountProfile("测试账号", ""))
    private var accounts by mutableStateOf<Map<Long, AccountProfile?>?>(null)
    private var currentMid by mutableStateOf(42L)
    private var loginRequests = 0

    private fun show(size: DpSize? = null, config: ThemeConfig = ThemeConfig()) {
        val content: @Composable () -> Unit = {
            BiliTheme(config) {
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
        compose.setContent {
            if (size == null) {
                content()
            } else {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size), content)
            }
        }
    }

    @Test
    fun firstLoadDoesNotFlashGuestOnlyLayout() {
        show()
        compose.onNodeWithText("账号管理").assertIsDisplayed()
        compose.onNodeWithText("游客").assertDoesNotExist()
        compose.onNodeWithContentDescription("添加账号").assertDoesNotExist()
        compose.runOnIdle { accounts = saved }
        compose.onNodeWithText("测试账号").assertIsDisplayed()
        compose.onNodeWithText("UID: 42").assertIsDisplayed()
        compose.onNodeWithText("硬币", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Lv5", substring = true).assertDoesNotExist()
        compose.onNodeWithText("游客").assertIsDisplayed()
        compose.onNodeWithContentDescription("添加账号").assertIsDisplayed()
        compose.onNodeWithContentDescription("游客").assertIsDisplayed()
    }

    @Test
    fun narrowScreenShowsUidOnceEvenWithoutProfile() {
        accounts = saved + (1234567890123456L to null)
        show(DpSize(320.dp, 640.dp), ThemeConfig(fontScale = 1.4f))
        val current = compose.onNodeWithText("UID: 42").getUnclippedBoundsInRoot()
        val other = compose.onNodeWithText("UID: 1234567890123456").assertIsDisplayed()
        assertTrue(other.getUnclippedBoundsInRoot().top > current.bottom)
        val add = compose.onNodeWithContentDescription("添加账号").assertIsDisplayed().fetchSemanticsNode()
        val guest = compose.onNodeWithContentDescription("切换到游客").assertIsDisplayed().fetchSemanticsNode()
        assertTrue(guest.boundsInRoot.bottom <= add.boundsInRoot.top)
    }

    @Test
    fun addButtonStaysInCornerAndLastSwitchScrollsAboveIt() {
        accounts = saved + (1L..8L).associateWith { null }
        show(DpSize(360.dp, 640.dp))
        val button = compose.onNodeWithContentDescription("添加账号")
        val before = button.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue(before.left > root.center.x && before.top > root.center.y)
        compose.onNode(hasScrollAction()).performTouchInput { swipeUp() }
        val guest = compose.onNodeWithContentDescription("切换到游客").assertIsDisplayed()
        val after = button.fetchSemanticsNode().boundsInRoot
        assertEquals(before, after)
        assertTrue(guest.fetchSemanticsNode().boundsInRoot.bottom < after.top)
        guest.performClick()
        compose.runOnIdle { assertEquals(0L, currentMid) }
    }

    @Test
    fun landscapeShowsTwoAccountsUnderCurrentCard() {
        accounts = saved + (7L to AccountProfile("备用账号", ""))
        show(DpSize(800.dp, 360.dp))
        assertGridRow("备用账号", "游客")
    }

    @Test
    fun portraitTabletWrapsFourChoicesIntoTwoAlignedRows() {
        accounts = saved + mapOf(
            123456789L to AccountProfile("长昵称".repeat(12), ""),
            52L to AccountProfile("备用账号", ""),
            63L to AccountProfile("第三个账号", "")
        )
        currentMid = 123456789L
        show(DpSize(840.dp, 1100.dp), ThemeConfig(themeMode = ThemeMode.DARK))
        assertGridRow("测试账号", "备用账号")
        assertGridRow("第三个账号", "游客")
        assertTrue(bounds("第三个账号").top > bounds("测试账号").bottom)
        assertEquals(bounds("测试账号").left, bounds("第三个账号").left, 1f)
        compose.onNodeWithText("UID: 123456789").assertIsDisplayed()
    }

    @Test
    fun wideTabletFitsThreeChoicesPerRow() {
        accounts = saved + mapOf(
            7L to AccountProfile("账号 A", ""),
            8L to AccountProfile("账号 B", ""),
            9L to AccountProfile("账号 C", "")
        )
        show(DpSize(1280.dp, 800.dp))
        assertGridRow("账号 A", "账号 B", "账号 C")
        assertTrue(bounds("游客").top > bounds("账号 A").bottom)
        assertEquals(bounds("账号 A").left, bounds("游客").left, 1f)
    }

    private fun bounds(text: String) =
        compose.onNodeWithText(text).assertIsDisplayed().fetchSemanticsNode().boundsInRoot

    private fun assertGridRow(vararg names: String) {
        val heading = bounds("切换账号")
        assertTrue(heading.top >= bounds("当前账号").bottom)
        val cells = names.map { name ->
            compose.onNodeWithContentDescription(name).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        assertTrue(cells.first().top > heading.bottom)
        cells.zipWithNext { left, right ->
            assertTrue(left.right < right.left)
            assertEquals(left.top, right.top, 1f)
        }
        compose.onNodeWithContentDescription("添加账号").assertIsDisplayed()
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
        compose.onNodeWithContentDescription("添加账号").performClick()
        compose.runOnIdle { assertEquals(1, loginRequests) }
    }

    @Test
    fun guestCanSwitchBackToSavedAccount() {
        accounts = saved
        currentMid = 0L
        show()
        compose.onNodeWithContentDescription("游客").assertIsDisplayed()
        compose.onNodeWithContentDescription("切换到账号 42").performClick()
        compose.runOnIdle { assertEquals(42L, currentMid) }
        compose.onNodeWithContentDescription("切换到游客").assertIsDisplayed()
    }

    @Test
    fun cachedListSupportsSwitchAndRemovingLastSavedAccount() {
        accounts = saved
        show()
        compose.onNodeWithText("测试账号").assertIsDisplayed()
        compose.onNodeWithContentDescription("切换到游客").performClick()
        compose.runOnIdle { assertEquals(0L, currentMid) }
        compose.onNodeWithContentDescription("移除").performClick()
        compose.onNodeWithText("确认").performClick()
        compose.onNodeWithText("测试账号").assertDoesNotExist()
        compose.onNodeWithText("游客").assertIsDisplayed()
        compose.onNodeWithContentDescription("添加账号").assertIsDisplayed()
    }
}
