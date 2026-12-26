package com.dhs0319.bills.feature.auth.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Add
import com.composables.icons.materialsymbols.outlinedfilled.Check_circle
import com.composables.icons.materialsymbols.outlinedfilled.Delete
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.component.AvatarImage
import com.dhs0319.bills.core.designsystem.component.CollapsingTopBarScaffold
import com.dhs0319.bills.core.auth.AccountProfile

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
    var pendingRemoveAccount by remember { mutableStateOf<Long?>(null) }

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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            accounts.forEach { (mid, user) ->
                key(mid) {
                    AccountCard(
                        mid = mid,
                        isCurrent = mid == currentMid,
                        userInfo = user,
                        onSwitch = { onSwitch(mid) },
                        onRemove = { pendingRemoveAccount = mid }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            GuestCard(
                isCurrent = currentMid == 0L,
                onSwitch = { onSwitch(0L) }
            )

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onAddAccount,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(MaterialSymbols.OutlinedFilled.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("添加账号")
            }
        }
    }

    pendingRemoveAccount?.takeIf { accounts?.containsKey(it) == true }?.let { mid ->
        val isCurrent = mid == currentMid
        AlertDialog(
            onDismissRequest = { pendingRemoveAccount = null },
            title = { Text(if (isCurrent) "退出当前账号" else "删除账号") },
            text = {
                Text(
                    if (isCurrent) {
                        "确认退出并删除当前账号吗？"
                    } else {
                        "确认删除这个账号吗？"
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemoveAccount = null
                        if (isCurrent) {
                            onLogout(mid)
                        } else {
                            onRemove(mid)
                        }
                    }
                ) {
                    Text("确认")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveAccount = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun GuestCard(
    isCurrent: Boolean,
    onSwitch: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = if (isCurrent) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            CardDefaults.cardColors()
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarImage(
                url = null,
                contentDescription = "游客",
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "游客",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                if (isCurrent) {
                    Icon(
                        MaterialSymbols.OutlinedFilled.Check_circle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (!isCurrent) {
                OutlinedButton(
                    onClick = onSwitch,
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    Text("切换", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun AccountCard(
    mid: Long,
    isCurrent: Boolean,
    userInfo: AccountProfile?,
    onSwitch: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = if (isCurrent) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            CardDefaults.cardColors()
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 头像
            AvatarImage(
                url = userInfo?.avatar?.takeIf(String::isNotBlank),
                contentDescription = userInfo?.name ?: "UID: $mid",
                modifier = Modifier.size(56.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = userInfo?.name ?: "UID: $mid",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isCurrent) {
                        Icon(
                            MaterialSymbols.OutlinedFilled.Check_circle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (userInfo != null) {
                    Text(
                        text = "Lv${userInfo.level}  硬币 ${userInfo.coins.toInt()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (userInfo.sign.isNotEmpty()) {
                        Text(
                            text = userInfo.sign,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Text(
                        text = "UID: $mid",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 操作按钮
            if (!isCurrent) {
                OutlinedButton(
                    onClick = onSwitch,
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    Text("切换", style = MaterialTheme.typography.labelSmall)
                }
            }

            IconButton(onClick = onRemove) {
                Icon(
                    MaterialSymbols.OutlinedFilled.Delete,
                    contentDescription = if (isCurrent) "退出登录" else "移除",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
