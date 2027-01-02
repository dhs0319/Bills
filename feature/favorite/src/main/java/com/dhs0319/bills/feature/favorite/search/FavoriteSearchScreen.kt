package com.dhs0319.bills.feature.favorite.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Cloud_off
import com.composables.icons.materialsymbols.outlined.Folder_open
import com.composables.icons.materialsymbols.outlinedfilled.Search
import com.dhs0319.bills.core.designsystem.component.CoverImage
import com.dhs0319.bills.core.designsystem.component.PageLoading
import com.dhs0319.bills.core.designsystem.component.PageState
import com.dhs0319.bills.core.designsystem.component.SearchCapsuleField
import com.dhs0319.bills.core.designsystem.component.pageBackgroundTopBarColors
import com.dhs0319.bills.core.designsystem.component.rememberHorizontalVideoCardColumnCount
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.model.FavoriteContentTarget
import com.dhs0319.bills.core.model.FavoriteFolder
import com.dhs0319.bills.feature.favorite.FavoriteTab
import com.dhs0319.bills.feature.favorite.item.FavoriteContentGrid
import com.dhs0319.bills.feature.favorite.item.FavoriteContentList

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FavoriteSearchScreen(
    onBack: () -> Unit,
    loadedFolders: () -> List<FavoriteFolder>?,
    foldersForSearch: suspend () -> List<FavoriteFolder>,
    onOpenContent: (FavoriteContentTarget) -> Unit,
    onOpenFolder: (FavoriteFolder) -> Unit,
    viewModel: FavoriteSearchViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (state.invalidated) {
        LaunchedEffect(lifecycle) { lifecycle.withResumed { onBack() } }
        return
    }
    val searchContent = viewModel.tab == FavoriteTab.CONTENT
    val placeholder = when {
        viewModel.inFolder -> "搜索当前收藏夹"
        searchContent -> "搜索收藏内容"
        else -> "搜索收藏夹名称"
    }
    if (!searchContent) {
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            loadedFolders()?.let(viewModel::syncFolders)
        }
    }
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    val submit = {
        manager.clearFocus()
        viewModel.submit(foldersForSearch)
    }
    LaunchedEffect(Unit) {
        if (state.query.isEmpty()) {
            withFrameNanos { }
            focus.requestFocus()
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    SearchCapsuleField(
                        value = state.input,
                        onValueChange = viewModel::updateInput,
                        placeholder = placeholder,
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() })
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(MirroredSymbols.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(onClick = submit, enabled = state.input.isNotBlank() && !state.loading) {
                        Text("搜索")
                    }
                },
                colors = pageBackgroundTopBarColors()
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            key(state.query) {
                when {
                    state.query.isEmpty() -> PageState(
                        icon = MaterialSymbols.OutlinedFilled.Search,
                        title = if (searchContent) "输入关键词$placeholder" else "输入收藏夹名称"
                    )
                    state.items.isNotEmpty() -> FavoriteContentList(
                        items = state.items,
                        isLoadingMore = state.loading,
                        errorMessage = state.error,
                        errorOnLoadMore = state.error != null,
                        hasMore = state.hasMore,
                        canLoadMore = state.hasMore && !state.loading,
                        onLoadMore = viewModel::loadMore,
                        onRetry = viewModel::loadMore,
                        onOpenContent = onOpenContent,
                        gridState = rememberLazyStaggeredGridState()
                    )
                    state.loading -> PageLoading()
                    state.error != null -> PageState(
                        icon = MaterialSymbols.Outlined.Cloud_off,
                        title = "搜索失败",
                        description = state.error,
                        actionText = "重试",
                        onAction = submit
                    )
                    state.folders.isNotEmpty() -> FolderMatches(state.folders, onOpenFolder)
                    else -> PageState(
                        icon = MaterialSymbols.OutlinedFilled.Search,
                        title = when {
                            viewModel.inFolder -> "当前收藏夹中没有找到相关内容"
                            searchContent -> "没有找到相关收藏"
                            else -> "没有找到相关收藏夹"
                        },
                        description = "换个关键词试试"
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderMatches(folders: List<FavoriteFolder>, onOpenFolder: (FavoriteFolder) -> Unit) {
    FavoriteContentGrid(columns = rememberHorizontalVideoCardColumnCount()) {
        items(folders, key = { it.fid }) { folder ->
            ListItem(
                modifier = Modifier.clickable { onOpenFolder(folder) },
                headlineContent = { Text(folder.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text("${folder.mediaCount}个内容") },
                leadingContent = {
                    CoverImage(
                        url = folder.cover,
                        modifier = Modifier.size(80.dp, 45.dp),
                        shape = MaterialTheme.shapes.small,
                        fallbackContent = { Icon(MaterialSymbols.Outlined.Folder_open, contentDescription = null) }
                    )
                },
                trailingContent = { Icon(MirroredSymbols.KeyboardArrowRight, contentDescription = null) }
            )
        }
    }
}
