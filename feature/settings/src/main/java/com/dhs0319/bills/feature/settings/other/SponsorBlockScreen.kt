package com.dhs0319.bills.feature.settings.other

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Dns
import com.composables.icons.materialsymbols.outlined.Info
import com.composables.icons.materialsymbols.outlined.Refresh
import com.composables.icons.materialsymbols.outlinedfilled.Arrow_drop_down
import com.dhs0319.bills.core.designsystem.component.CapsuleGroup
import com.dhs0319.bills.core.designsystem.component.CapsuleListItem
import com.dhs0319.bills.core.designsystem.component.CollapsingTopBarScaffold
import com.dhs0319.bills.core.designsystem.component.SettingsChoiceDialog
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.theme.LocalAnimations
import com.dhs0319.bills.core.model.SegmentCategory
import com.dhs0319.bills.core.model.SkipMode
import com.dhs0319.bills.core.model.SponsorBlockServer
import com.dhs0319.bills.core.playback.SponsorBlockCatalogState
import com.dhs0319.bills.core.playback.SponsorBlockNode
import com.dhs0319.bills.core.settings.SegmentRule
import com.dhs0319.bills.feature.settings.components.SettingColorDialog
import com.dhs0319.bills.feature.settings.components.SettingDropdownMenu
import com.dhs0319.bills.feature.settings.components.SettingSwitch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SponsorBlockScreen(onBack: () -> Unit, viewModel: SponsorBlockViewModel = hiltViewModel()) {
    val config by viewModel.config.collectAsStateWithLifecycle()

    CollapsingTopBarScaffold(
        topBar = { behavior ->
            TopAppBar(
                title = { Text("空降助手") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(MirroredSymbols.ArrowBack, contentDescription = "返回")
                    }
                },
                scrollBehavior = behavior
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).navigationBarsPadding(),
            contentPadding = PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                SettingSwitch(
                    title = "启用空降助手",
                    subtitle = "向社区服务器查询片段",
                    checked = config.enabled,
                    onCheckedChange = viewModel::setEnabled
                )
            }
            item {
                val connection by viewModel.connection.collectAsStateWithLifecycle()
                val servers by viewModel.servers.collectAsStateWithLifecycle()
                CommunityServerCard(
                    server = config.server,
                    connection = connection,
                    catalog = servers,
                    onLoad = viewModel::loadServers,
                    onSelect = viewModel::setServer,
                    onCheck = viewModel::checkConnection
                )
            }
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("片段规则", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "点击类别设置跳过方式，点击色点修改进度条颜色",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item {
                CapsuleGroup(SegmentCategory.entries) { category, _, shape ->
                    SegmentRuleItem(
                        category = category,
                        rule = config.rule(category),
                        shape = shape,
                        onModeChange = { viewModel.setMode(category, it) },
                        onColorChange = { viewModel.setColor(category, it) }
                    )
                }
            }
            item { SponsorBlockAboutCard() }
        }
    }
}

@Composable
internal fun SponsorBlockAboutCard() {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    CapsuleListItem(
        title = "关于空降助手",
        subtitle = "BiliFlashDrop",
        containerColor = CardDefaults.cardColors().containerColor,
        leadingContent = {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(MaterialSymbols.Outlined.Info, contentDescription = null)
            }
        },
        trailingContent = {
            Icon(MirroredSymbols.OpenInNew, contentDescription = "打开 GitHub 仓库", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        onClick = {
            try {
                uriHandler.openUri("https://github.com/BilibiliSponsorBlock/plugin")
            } catch (_: IllegalArgumentException) {
                context.showAppToast("无法打开 GitHub 链接")
            }
        }
    )
}

@Composable
internal fun CommunityServerCard(
    server: SponsorBlockServer,
    connection: ServerConnection,
    catalog: SponsorBlockCatalogState,
    onLoad: (Boolean) -> Unit,
    onSelect: (SponsorBlockServer) -> Unit,
    onCheck: () -> Unit
) {
    var showServers by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val failed = connection == ServerConnection.Failed
    val label = when (connection) {
        ServerConnection.Idle -> "测试连接"
        ServerConnection.Checking -> "测试中"
        is ServerConnection.Connected -> "${connection.latencyMs} ms"
        ServerConnection.Failed -> "重试"
    }
    CapsuleListItem(
        title = "社区服务器",
        subtitle = if (failed) "${server.host} · 连接失败" else server.host,
        containerColor = CardDefaults.cardColors().containerColor,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        leadingContent = {
            Box(
                modifier = Modifier.size(40.dp).background(colors.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(MaterialSymbols.Outlined.Dns, contentDescription = null, tint = colors.onPrimaryContainer)
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(
                    onClick = onCheck,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    colors = if (failed) ButtonDefaults.buttonColors(
                        containerColor = colors.error, contentColor = colors.onError
                    ) else ButtonDefaults.buttonColors()
                ) {
                    if (connection == ServerConnection.Checking && LocalAnimations.current.enabled) {
                        CircularProgressIndicator(Modifier.padding(end = 6.dp).size(16.dp), color = colors.onPrimary, strokeWidth = 2.dp)
                    }
                    Text(label, maxLines = 1)
                }
                Icon(MirroredSymbols.KeyboardArrowRight, contentDescription = "切换服务器", tint = colors.onSurfaceVariant)
            }
        },
        onClick = { showServers = true }
    )
    if (showServers) {
        LaunchedEffect(Unit) { onLoad(false) }
        val nodes = remember(catalog.nodes, server) {
            if (catalog.nodes.any { it.server == server }) catalog.nodes
            else catalog.nodes + SponsorBlockNode(server, server.host, "当前使用 · 未列入节点列表")
        }
        SettingsChoiceDialog(
            title = "选择社区服务器",
            supportingText = when {
                catalog.refreshing -> "刷新中"
                catalog.failed -> "刷新失败"
                else -> "${nodes.size} 个"
            },
            options = nodes,
            selectedKey = server.host,
            optionKey = { it.server.host },
            label = SponsorBlockNode::label,
            description = SponsorBlockNode::description,
            headerAction = {
                IconButton(onClick = { onLoad(true) }, enabled = !catalog.refreshing) {
                    if (catalog.refreshing && LocalAnimations.current.enabled) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(MaterialSymbols.Outlined.Refresh, contentDescription = "刷新节点")
                    }
                }
            },
            onDismiss = { showServers = false },
            onSelect = {
                showServers = false
                onSelect(it.server)
            }
        )
    }
}

private fun SegmentCategory.description() = when (this) {
    SegmentCategory.Sponsor -> "付费推广、赞助和口播广告"
    SegmentCategory.SelfPromo -> "作者推广自己的商品或作品"
    SegmentCategory.Exclusive -> "独家或抢先体验内容，仅作标记"
    SegmentCategory.Interaction -> "点赞、关注和一键三连等提醒"
    SegmentCategory.Highlight -> "精彩时刻，仅作标记"
    SegmentCategory.Intro -> "片头或过场动画"
    SegmentCategory.Outro -> "片尾动画和结束画面"
    SegmentCategory.Preview -> "往期回顾和下期预告"
    SegmentCategory.MusicOfftopic -> "音乐视频中的非音乐部分"
    SegmentCategory.Filler -> "与视频主题无关的闲聊等内容"
}

private val markerModes = listOf(SkipMode.Mark, SkipMode.Off)
private val colorButtonWidth = 28.dp
private val segmentColors = SegmentCategory.entries.map { Color(it.defaultColor) to "${it.title}的默认颜色" }

@Composable
internal fun SegmentRuleItem(
    category: SegmentCategory,
    rule: SegmentRule,
    shape: Shape,
    onModeChange: (SkipMode) -> Unit,
    onColorChange: (Int) -> Unit
) {
    var showColors by rememberSaveable(category) { mutableStateOf(false) }
    SettingDropdownMenu(
        selected = rule.mode,
        options = if (category.markerOnly) markerModes else SkipMode.entries,
        optionLabel = SkipMode::label,
        onSelect = { if (it != rule.mode) onModeChange(it) },
        menuWidth = 232.dp
    ) { openMenu ->
        Card(onClick = openMenu, shape = shape) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 84.dp)
                    .padding(start = 12.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SegmentColorButton(category, rule.color) { showColors = true }
                val typography = MaterialTheme.typography
                // 给标题留出约六个汉字的宽度，不够时将跳过方式放到说明下方。
                val minTitleWidth = with(LocalDensity.current) { typography.titleMedium.fontSize.toDp() * 6 }
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f).widthIn(min = minTitleWidth),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(category.title, style = typography.titleMedium)
                        Text(category.description(), style = typography.bodyMedium)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            rule.mode.label,
                            style = typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(MaterialSymbols.OutlinedFilled.Arrow_drop_down, contentDescription = null)
                    }
                }
            }
        }
    }
    if (showColors) {
        SettingColorDialog(
            title = "进度条颜色",
            colors = segmentColors,
            selected = Color(rule.color),
            onDismiss = { showColors = false },
            onSelect = { onColorChange(it.toArgb()) }
        )
    }
}

@Composable
private fun SegmentColorButton(category: SegmentCategory, color: Int, onClick: () -> Unit) {
    // 只限制色点的横向触摸范围，避免点到右侧间隙时打开调色板。
    val config = LocalViewConfiguration.current
    val colorConfig = remember(config) {
        object : ViewConfiguration by config {
            override val minimumTouchTargetSize = config.minimumTouchTargetSize.copy(width = colorButtonWidth)
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides colorConfig) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(colorButtonWidth).semantics { contentDescription = "${category.title}的进度条颜色" }
        ) {
            Box(Modifier.size(14.dp).background(Color(color), CircleShape))
        }
    }
}
