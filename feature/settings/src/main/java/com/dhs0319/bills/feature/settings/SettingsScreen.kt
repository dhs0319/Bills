package com.dhs0319.bills.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Subtitles
import com.composables.icons.materialsymbols.outlined.Tv
import com.composables.icons.materialsymbols.outlinedfilled.Auto_awesome
import com.composables.icons.materialsymbols.outlinedfilled.Info
import com.composables.icons.materialsymbols.outlinedfilled.Lock
import com.composables.icons.materialsymbols.outlinedfilled.Palette
import com.composables.icons.materialsymbols.outlinedfilled.Touch_app
import com.composables.icons.materialsymbols.outlinedfilled.Tune
import com.composables.icons.materialsymbols.outlinedfilled.Video_settings
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.component.CapsuleGroup
import com.dhs0319.bills.core.designsystem.component.CapsuleListItem
import com.dhs0319.bills.core.designsystem.component.CollapsingTopBarScaffold
import com.dhs0319.bills.core.designsystem.component.SearchCapsuleField
import com.dhs0319.bills.feature.settings.components.SettingCategory
import com.dhs0319.bills.feature.settings.navigation.APPEARANCE_ROUTE
import com.dhs0319.bills.feature.settings.navigation.AUDIO_VIDEO_ROUTE
import com.dhs0319.bills.feature.settings.navigation.DANMAKU_SETTINGS_ROUTE
import com.dhs0319.bills.feature.settings.navigation.FEED_SETTINGS_ROUTE
import com.dhs0319.bills.feature.settings.navigation.INTERACTION_ROUTE
import com.dhs0319.bills.feature.settings.navigation.OTHER_SETTINGS_ROUTE
import com.dhs0319.bills.feature.settings.navigation.PERFORMANCE_ROUTE
import com.dhs0319.bills.feature.settings.navigation.PRIVACY_ROUTE
import com.dhs0319.bills.feature.settings.navigation.SPONSOR_BLOCK_ROUTE

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onNavigateToAppearance: () -> Unit,
    onNavigateToPerformance: () -> Unit,
    onNavigateToOther: () -> Unit,
    onNavigateToSponsorBlock: () -> Unit,
    onNavigateToFeed: () -> Unit,
    onNavigateToAudioVideo: () -> Unit,
    onNavigateToDanmaku: () -> Unit,
    onNavigateToInteraction: () -> Unit,
    onNavigateToPrivacy: () -> Unit,
    onNavigateToAbout: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    var query by remember { mutableStateOf("") }
    var showResetDialog by remember { mutableStateOf(false) }
    val shapes = MaterialTheme.shapes

    val routeNav = mapOf(
        APPEARANCE_ROUTE to onNavigateToAppearance,
        PERFORMANCE_ROUTE to onNavigateToPerformance,
        OTHER_SETTINGS_ROUTE to onNavigateToOther,
        SPONSOR_BLOCK_ROUTE to onNavigateToSponsorBlock,
        FEED_SETTINGS_ROUTE to onNavigateToFeed,
        AUDIO_VIDEO_ROUTE to onNavigateToAudioVideo,
        DANMAKU_SETTINGS_ROUTE to onNavigateToDanmaku,
        INTERACTION_ROUTE to onNavigateToInteraction,
        PRIVACY_ROUTE to onNavigateToPrivacy,
    )
    val filtered = remember(query) {
        if (query.isBlank()) {
            emptyList()
        } else {
            allSettingEntries.filter {
                it.title.contains(query, ignoreCase = true) ||
                    it.subtitle.contains(query, ignoreCase = true)
            }
        }
    }
    val homeItems = listOf(
            SettingsHomeItem(
                icon = MaterialSymbols.OutlinedFilled.Palette,
                title = "外观设置",
                subtitle = "主题 颜色 字体",
                onClick = onNavigateToAppearance
            ),
            SettingsHomeItem(
                icon = MaterialSymbols.Outlined.Tv,
                title = "显示设置",
                subtitle = "刷新率和渲染策略",
                onClick = onNavigateToPerformance
            ),
            SettingsHomeItem(
                icon = MaterialSymbols.OutlinedFilled.Video_settings,
                title = "播放器设置",
                subtitle = "画质 音质 和编码格式",
                onClick = onNavigateToAudioVideo
            ),
            SettingsHomeItem(
                icon = MaterialSymbols.Outlined.Subtitles,
                title = "弹幕设置",
                subtitle = "显示样式、密度和绘制方式",
                onClick = onNavigateToDanmaku
            ),
            SettingsHomeItem(
                icon = MaterialSymbols.OutlinedFilled.Touch_app,
                title = "交互设置",
                subtitle = "双击、长按与快进后退",
                onClick = onNavigateToInteraction
            ),
            SettingsHomeItem(
                icon = MaterialSymbols.OutlinedFilled.Auto_awesome,
                title = "内容推荐设置",
                subtitle = "个性化推荐、课堂推荐与内容偏好",
                onClick = onNavigateToFeed
            ),
            SettingsHomeItem(
                icon = MaterialSymbols.OutlinedFilled.Tune,
                title = "其他设置",
                subtitle = "空降助手和网络选项",
                onClick = onNavigateToOther
            ),
            SettingsHomeItem(
                icon = MaterialSymbols.OutlinedFilled.Lock,
                title = "隐私安全",
                subtitle = "历史记录和缓存管理",
                onClick = onNavigateToPrivacy
            ),
            SettingsHomeItem(
                icon = MaterialSymbols.OutlinedFilled.Info,
                title = "关于",
                subtitle = "版本信息和开源许可",
                onClick = onNavigateToAbout
            ),
        )

    CollapsingTopBarScaffold(
        topBar = { scrollBehavior ->
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(MirroredSymbols.ArrowBack, contentDescription = "返回")
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                SearchCapsuleField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索设置",
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (query.isNotBlank()) {
                if (filtered.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("没有匹配结果", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    item {
                        SearchResultGroup(
                            entries = filtered,
                            onEntryClick = { entry -> routeNav[entry.route]?.invoke() }
                        )
                    }
                }
            } else {
                item {
                    SettingsHomeGroup(items = homeItems)
                }
                item {
                    Card(
                        onClick = { showResetDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = shapes.large
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Column {
                                Text(
                                    text = "恢复默认设置",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "一键重置外观 播放器 推荐和隐私等设置",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showResetDialog) {
            AlertDialog(
                onDismissRequest = { showResetDialog = false },
                title = { Text("恢复默认设置") },
                text = {
                    Text("这会把当前各项设置恢复到默认值 不会退出登录")
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.resetAllSettings()
                            showResetDialog = false
                        }
                    ) {
                        Text("确定")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showResetDialog = false }) {
                        Text("取消")
                    }
                }
            )
        }
    }
}

private data class SettingsHomeItem(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val onClick: () -> Unit
)

@Composable
private fun SettingsHomeGroup(
    items: List<SettingsHomeItem>
) {
    CapsuleGroup(
        items = items,
        modifier = Modifier.fillMaxWidth()
    ) { item, _, shape ->
        SettingCategory(
            icon = item.icon,
            title = item.title,
            subtitle = item.subtitle,
            shape = shape,
            onClick = item.onClick
        )
    }
}

@Composable
private fun SearchResultGroup(
    entries: List<SettingEntry>,
    onEntryClick: (SettingEntry) -> Unit
) {
    CapsuleGroup(
        items = entries,
        modifier = Modifier.fillMaxWidth()
    ) { entry, _, shape ->
        CapsuleListItem(
            title = entry.title,
            subtitle = entry.subtitle,
            shape = shape,
            onClick = { onEntryClick(entry) }
        )
    }
}
