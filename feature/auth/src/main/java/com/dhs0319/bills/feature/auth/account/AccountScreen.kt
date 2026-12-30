package com.dhs0319.bills.feature.auth.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Add
import com.composables.icons.materialsymbols.outlinedfilled.Check_circle
import com.composables.icons.materialsymbols.outlinedfilled.Delete
import com.composables.icons.materialsymbols.outlinedfilled.Swap_horiz
import com.dhs0319.bills.core.auth.AccountProfile
import com.dhs0319.bills.core.designsystem.component.AvatarImage
import com.dhs0319.bills.core.designsystem.component.CollapsingTopBarScaffold
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols

private val AddButtonSize = 56.dp
private val AddButtonMargin = 16.dp
private val MaxGridWidth = 1200.dp
private val TwoColumnWidth = 568.dp

@Composable
fun AccountScreen(
    viewModel: AccountViewModel = hiltViewModel(),
    onBack: () -> Unit = {},
    onAddAccount: () -> Unit = {},
    onSwitched: () -> Unit = {}
) {
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val currentMid by viewModel.currentMid.collectAsStateWithLifecycle()
    AccountContent(
        accounts = accounts,
        currentMid = currentMid,
        onBack = onBack,
        onAddAccount = onAddAccount,
        onSwitch = { mid ->
            if (mid == 0L) viewModel.switchToGuest() else viewModel.switchAccount(mid)
            onSwitched()
        },
        onRemove = viewModel::removeAccount,
        onLogout = viewModel::logout
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountContent(
    accounts: Map<Long, AccountProfile?>?,
    currentMid: Long,
    onBack: () -> Unit,
    onAddAccount: () -> Unit,
    onSwitch: (Long) -> Unit,
    onRemove: (Long) -> Unit,
    onLogout: (Long) -> Unit
) {
    var pendingRemoveAccount by remember(currentMid) { mutableStateOf<Long?>(null) }

    CollapsingTopBarScaffold(
        topBar = { scrollBehavior ->
            TopAppBar(
                title = { Text("账号管理") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(MirroredSymbols.ArrowBack, contentDescription = "返回")
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        // 首次读取完成前不提前摆放游客卡片和按钮，避免账号出现时整体下移。
        if (accounts == null) return@CollapsingTopBarScaffold
        val switchableMids = remember(accounts.keys, currentMid) {
            buildList {
                accounts.keys.filterTo(this) { it != currentMid }
                if (currentMid != 0L) add(0L)
            }
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            // 顶栏偏移只在网格布局阶段处理，收起顶栏时不重新计算列数。
            val shortLandscape = maxHeight < 480.dp && maxWidth >= TwoColumnWidth
            val compact = shortLandscape || maxWidth < 300.dp
            // 矮屏给加号留出侧边空间，避免遮住第一排最右侧的操作。
            val endSpace = if (shortLandscape) AddButtonSize + AddButtonMargin else 0.dp
            val gridWidth = (maxWidth - endSpace).coerceAtMost(MaxGridWidth)
            val spacing = if (shortLandscape) 8.dp else 12.dp
            val columns = when {
                gridWidth >= 1000.dp && gridWidth > maxHeight -> 3
                maxWidth >= TwoColumnWidth -> 2
                else -> 1
            }.coerceAtMost(switchableMids.size.coerceAtLeast(1))
            val cellWidth = (gridWidth - spacing * (columns - 1)) / columns
            val fontSize = MaterialTheme.typography.bodySmall.fontSize
            val textSize = with(LocalDensity.current) { fontSize.toDp() }
            // 同一排采用相同的操作布局。单列游客没有移除按钮，可以更紧凑。
            val stackActions = cellWidth < 184.dp + textSize * 11
            val stackGuest = if (columns == 1) cellWidth < 148.dp + textSize * 4 else stackActions
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier
                    .padding(padding)
                    .padding(end = endSpace)
                    .widthIn(max = MaxGridWidth)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    top = if (compact) 6.dp else 16.dp,
                    bottom = if (shortLandscape) 12.dp else AddButtonSize + AddButtonMargin * 2
                ),
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalArrangement = Arrangement.spacedBy(spacing)
            ) {
                if (currentMid == 0L || currentMid in accounts) {
                    item(key = "current", span = { GridItemSpan(maxLineSpan) }, contentType = "current") {
                        CurrentAccountCard(currentMid, accounts[currentMid], compact, shortLandscape) {
                            pendingRemoveAccount = currentMid
                        }
                    }
                }
                if (switchableMids.isNotEmpty()) {
                    item(key = "switcher", span = { GridItemSpan(maxLineSpan) }, contentType = "heading") {
                        Text(
                            text = "切换账号",
                            modifier = Modifier.padding(start = 4.dp, top = if (compact) 0.dp else 8.dp),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    items(switchableMids, key = { it }, contentType = { "account" }) { mid ->
                        SwitchAccountCard(
                            mid = mid,
                            profile = accounts[mid],
                            stackActions = if (mid == 0L) stackGuest else stackActions,
                            onSwitch = onSwitch,
                            onRemove = { pendingRemoveAccount = it }
                        )
                    }
                }
            }
            FloatingActionButton(
                onClick = onAddAccount,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = AddButtonMargin)
                    .size(AddButtonSize),
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(
                    MaterialSymbols.OutlinedFilled.Add,
                    contentDescription = "添加账号",
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }

    val mid = pendingRemoveAccount ?: return
    if (accounts?.containsKey(mid) != true) return
    val isCurrent = mid == currentMid
    val dismiss = { pendingRemoveAccount = null }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (isCurrent) "退出当前账号" else "删除账号") },
        text = { Text(if (isCurrent) "确认退出并删除当前账号吗？" else "确认删除这个账号吗？") },
        confirmButton = {
            TextButton(onClick = {
                dismiss()
                if (isCurrent) onLogout(mid) else onRemove(mid)
            }) { Text("确认") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } }
    )
}

@Composable
private fun CurrentAccountCard(
    mid: Long,
    profile: AccountProfile?,
    compact: Boolean,
    shortLandscape: Boolean,
    onLogout: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer
    ) {
        val background = Modifier
            .fillMaxWidth()
            .drawBehind {
                val center = Offset(size.width, size.height * 1.2f)
                drawCircle(colors.primary.copy(alpha = 0.05f), 136.dp.toPx(), center)
                drawCircle(colors.primary.copy(alpha = 0.07f), 96.dp.toPx(), center)
            }
        val status: @Composable () -> Unit = {
            Row(
                modifier = Modifier.heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    MaterialSymbols.OutlinedFilled.Check_circle,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "当前账号",
                    modifier = if (shortLandscape) Modifier else Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary
                )
                if (mid != 0L) {
                    IconButton(onClick = onLogout) {
                        Icon(MirroredSymbols.ExitToApp, contentDescription = "退出登录")
                    }
                }
            }
        }
        if (shortLandscape) {
            Row(
                modifier = background.padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AccountIdentity(mid, profile, isCurrent = true, modifier = Modifier.weight(1f), compact = true)
                status()
            }
        } else {
            Column(
                modifier = background.padding(
                    start = 20.dp,
                    end = 12.dp,
                    top = if (compact) 0.dp else 8.dp,
                    bottom = if (compact) 12.dp else 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 8.dp)
            ) {
                status()
                AccountIdentity(
                    mid = mid,
                    profile = profile,
                    isCurrent = true,
                    modifier = Modifier.padding(end = 8.dp),
                    compact = compact
                )
            }
        }
    }
}

@Composable
private fun SwitchAccountCard(
    mid: Long,
    profile: AccountProfile?,
    stackActions: Boolean,
    onSwitch: (Long) -> Unit,
    onRemove: (Long) -> Unit
) {
    val actions: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = { onSwitch(mid) }) {
                Icon(
                    MaterialSymbols.OutlinedFilled.Swap_horiz,
                    contentDescription = if (mid == 0L) "切换到游客" else "切换到账号 $mid"
                )
            }
            if (mid != 0L) {
                IconButton(onClick = { onRemove(mid) }) {
                    Icon(
                        MaterialSymbols.OutlinedFilled.Delete,
                        contentDescription = "移除",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f))
    ) {
        val padding = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = if (mid == 0L) 12.dp else 4.dp, top = 12.dp, bottom = 12.dp)
        if (stackActions) {
            Column(
                modifier = padding,
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AccountIdentity(mid, profile, isCurrent = false, modifier = Modifier.fillMaxWidth())
                actions()
            }
        } else {
            Row(
                modifier = padding,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AccountIdentity(mid, profile, isCurrent = false, modifier = Modifier.weight(1f))
                actions()
            }
        }
    }
}

@Composable
private fun AccountIdentity(
    mid: Long,
    profile: AccountProfile?,
    isCurrent: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val guest = mid == 0L
    val name = if (guest) "游客" else profile?.name?.takeIf(String::isNotBlank) ?: "已保存账号"
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isCurrent) 16.dp else 12.dp)
    ) {
        val avatar = if (isCurrent) {
            Modifier
                .size(if (compact) 56.dp else 68.dp)
                .background(colors.onPrimaryContainer.copy(alpha = 0.18f), CircleShape)
                .padding(3.dp)
        } else {
            Modifier.size(48.dp)
        }
        AvatarImage(url = profile?.avatar, contentDescription = name, modifier = avatar)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = name,
                style = if (isCurrent) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (guest) "未登录" else "UID: $mid",
                style = if (isCurrent) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                color = if (isCurrent) colors.onPrimaryContainer else colors.onSurfaceVariant
            )
        }
    }
}
