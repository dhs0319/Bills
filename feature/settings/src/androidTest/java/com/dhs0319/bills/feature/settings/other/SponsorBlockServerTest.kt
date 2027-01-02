package com.dhs0319.bills.feature.settings.other

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.dhs0319.bills.core.model.SponsorBlockServer
import com.dhs0319.bills.core.playback.SponsorBlockCatalogState
import com.dhs0319.bills.core.playback.SponsorBlockNode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SponsorBlockServerTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun retryAndSwitchHaveSeparateTargetsAndDialogTracksSelection() {
        val server = mutableStateOf(SponsorBlockServer.Primary)
        val connection = mutableStateOf<ServerConnection>(ServerConnection.Failed)
        val checks = mutableListOf<SponsorBlockServer>()
        val catalog = SponsorBlockCatalogState()
        compose.setContent {
            MaterialTheme {
                CommunityServerCard(
                    server.value, connection.value, catalog, onLoad = {},
                    onSelect = { server.value = it; connection.value = ServerConnection.Idle },
                    onCheck = { checks += server.value }
                )
            }
        }
        compose.onNodeWithText("重试").performTouchInput { click() }
        compose.onNodeWithText("选择社区服务器").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(SponsorBlockServer.Primary), checks) }
        compose.onNodeWithText("社区服务器").performClick()
        compose.onNodeWithText(catalog.nodes[0].label).assertIsSelected()
        compose.onNodeWithText(catalog.nodes[1].label).performClick()
        compose.onNodeWithText("选择社区服务器").assertDoesNotExist()
        compose.onNodeWithText(SponsorBlockServer.Cloudflare.host).assertIsDisplayed()
        compose.onNodeWithText("测试连接").performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(SponsorBlockServer.Primary, SponsorBlockServer.Cloudflare), checks) }
        compose.onNodeWithText("社区服务器").performClick()
        compose.onNodeWithText(catalog.nodes[1].label).assertIsSelected()
        compose.onNodeWithContentDescription("关闭选择社区服务器").performClick()
        compose.onNodeWithText("选择社区服务器").assertDoesNotExist()
        compose.runOnIdle { assertEquals(SponsorBlockServer.Cloudflare, server.value) }
    }

    @Test
    fun loadsOnlyOnOpenAndKeepsSelectionWhenRefreshFails() {
        val current = requireNotNull(SponsorBlockServer.fromHost("saved.example.org"))
        val catalog = mutableStateOf(SponsorBlockCatalogState())
        val loads = mutableListOf<Boolean>()
        var selected: SponsorBlockServer? = null
        compose.setContent {
            MaterialTheme {
                CommunityServerCard(
                    current, ServerConnection.Idle, catalog.value,
                    onLoad = { loads += it }, onSelect = { selected = it }, onCheck = {}
                )
            }
        }
        compose.runOnIdle { assertEquals(emptyList<Boolean>(), loads) }
        compose.onNodeWithText("社区服务器").performClick()
        compose.onNodeWithText("当前使用 · 未列入节点列表").assertIsSelected()
        compose.runOnIdle {
            assertEquals(listOf(false), loads)
            val mirrors = (1..20).map { index ->
                val server = requireNotNull(SponsorBlockServer.fromHost("mirror$index.example.org"))
                SponsorBlockNode(server, server.host, "HK · 镜像 · 用户$index")
            }
            val saved = SponsorBlockNode(current, current.host, "SG · 镜像 · 已选节点")
            catalog.value = SponsorBlockCatalogState(catalog.value.nodes + mirrors + saved)
        }
        compose.onNodeWithText("SG · 镜像 · 已选节点").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithContentDescription("刷新节点").performClick()
        compose.runOnIdle {
            assertEquals(listOf(false, true), loads)
            catalog.value = catalog.value.copy(failed = true)
        }
        compose.onNodeWithText("刷新失败").assertIsDisplayed()
        compose.onNodeWithText("mirror20.example.org").performClick()
        compose.runOnIdle { assertEquals("mirror20.example.org", selected?.host) }
    }
}
