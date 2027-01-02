package com.dhs0319.bills.feature.favorite.folderdetail

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Cloud_off
import com.composables.icons.materialsymbols.outlined.Folder_open
import com.composables.icons.materialsymbols.outlined.More_vert
import com.composables.icons.materialsymbols.outlinedfilled.Search
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.component.BiliPullToRefreshBox
import com.dhs0319.bills.core.designsystem.component.CollapsingTopBarScaffold
import com.dhs0319.bills.core.designsystem.component.PageLoading
import com.dhs0319.bills.core.designsystem.component.pageBackgroundTopBarColors
import com.dhs0319.bills.core.model.FavoriteContentTarget
import com.dhs0319.bills.feature.favorite.item.FavoriteContentList
import com.dhs0319.bills.feature.favorite.item.GRID_INSET
import com.dhs0319.bills.feature.favorite.item.GRID_SPACING

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoriteFolderDetailScreen(
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onEdit: () -> Unit,
    onDeleted: (hadItems: Boolean) -> Unit,
    onOpenContent: (FavoriteContentTarget) -> Unit,
    viewModel: FavoriteFolderDetailViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    if (state.invalidated || state.deleted) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle, state.deleted) {
            lifecycle.withResumed {
                if (state.deleted) {
                    context.showAppToast("收藏夹已删除")
                    onDeleted(state.totalCount > 0 || state.items.isNotEmpty())
                } else {
                    onBack()
                }
            }
        }
        return
    }
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    LaunchedEffect(actionMessage) {
        actionMessage?.let { message ->
            context.showAppToast(message)
            viewModel.consumeActionMessage()
        }
    }
    val onRemoveContent = remember(viewModel) { viewModel::removeItem }
    val gridState = rememberLazyStaggeredGridState()

    CollapsingTopBarScaffold(
        topBar = { scrollBehavior ->
            TopAppBar(
                title = { Text("收藏夹") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = MirroredSymbols.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onSearch) {
                        Icon(MaterialSymbols.OutlinedFilled.Search, contentDescription = "搜索当前收藏夹")
                    }
                    FolderActions(
                        title = state.title,
                        canDelete = state.isDefault == false,
                        deleting = state.deleting,
                        onExpand = viewModel::ensureFolderInfo,
                        onEdit = onEdit,
                        onDelete = viewModel::deleteFolder
                    )
                },
                colors = pageBackgroundTopBarColors(),
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        BiliPullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.items.isEmpty()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    FavoriteFolderHeader(
                        title = state.title,
                        countAndVisibility = state.countAndVisibility,
                        createdAtSec = state.createdAtSec,
                        modifier = Modifier.padding(
                            start = GRID_INSET,
                            end = GRID_INSET,
                            bottom = GRID_SPACING
                        )
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when {
                            state.isLoading -> PageLoading()
                            state.isRefreshing -> Unit

                            state.errorMessage != null -> {
                                FavoriteFolderStatus(
                                    icon = MaterialSymbols.Outlined.Cloud_off,
                                    title = "暂时无法加载",
                                    description = state.errorMessage.orEmpty().ifBlank { "请稍后重试" },
                                    onRetry = viewModel::refresh
                                )
                            }

                            else -> {
                                FavoriteFolderStatus(
                                    icon = MaterialSymbols.Outlined.Folder_open,
                                    title = if (state.hasInvalid) "暂无可用内容" else "还没有收藏内容",
                                    description = if (state.hasInvalid) {
                                        "收藏夹中的内容暂时无法查看"
                                    } else {
                                        "收藏喜欢的内容后，会在这里展示"
                                    }
                                )
                            }
                        }
                    }
                }
            } else {
                FavoriteContentList(
                    items = state.items,
                    isLoadingMore = state.isLoadingMore,
                    errorMessage = state.errorMessage,
                    errorOnLoadMore = state.errorOnLoadMore,
                    hasMore = state.hasMore,
                    canLoadMore = state.canLoadMore,
                    onLoadMore = viewModel::loadMore,
                    onRetry = if (state.errorOnLoadMore) viewModel::loadMore else viewModel::refresh,
                    onOpenContent = onOpenContent,
                    onRemoveContent = onRemoveContent,
                    gridState = gridState,
                    header = {
                        FavoriteFolderHeader(
                            title = state.title,
                            countAndVisibility = state.countAndVisibility,
                            createdAtSec = state.createdAtSec
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun FolderActions(
    title: String,
    canDelete: Boolean,
    deleting: Boolean,
    onExpand: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = {
            expanded = true
            onExpand()
        }) {
            Icon(MaterialSymbols.Outlined.More_vert, contentDescription = "更多操作")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("编辑信息") },
                onClick = {
                    expanded = false
                    onEdit()
                }
            )
            if (canDelete) {
                DropdownMenuItem(
                    text = { Text("删除收藏夹", color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        expanded = false
                        confirmDelete = true
                    }
                )
            }
        }
    }
    if (confirmDelete || deleting) {
        AlertDialog(
            onDismissRequest = { if (!deleting) confirmDelete = false },
            title = { Text("删除收藏夹") },
            text = { Text("确定删除「$title」吗？删除后无法恢复。") },
            confirmButton = {
                TextButton(
                    enabled = canDelete && !deleting,
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    }
                ) {
                    if (deleting) Text("删除中…") else Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(enabled = !deleting, onClick = { confirmDelete = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun FavoriteFolderStatus(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 24.dp)
                .widthIn(max = 320.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (onRetry != null) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.padding(top = 12.dp)
                ) {
                    Text("重试")
                }
            }
        }
    }
}

@Composable
private fun FavoriteFolderHeader(
    title: String,
    countAndVisibility: String,
    createdAtSec: Long,
    modifier: Modifier = Modifier
) {
    val createdAtText = remember(createdAtSec) {
        createdAtSec.takeIf { it > 0L }?.let {
            DateFormat.format("yyyy-MM-dd HH:mm", it * 1000L).toString()
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = countAndVisibility,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        createdAtText?.let { time ->
            Text(
                text = "创建时间：$time",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
