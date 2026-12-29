package com.dhs0319.bills.feature.dynamic

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Dynamic_feed
import com.dhs0319.bills.core.designsystem.component.BiliPullToRefreshBox
import com.dhs0319.bills.core.designsystem.component.LoadFailedState
import com.dhs0319.bills.core.designsystem.component.LoginRequiredState
import com.dhs0319.bills.core.designsystem.component.PageState
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.designsystem.theme.LocalTopLevelNavSpace
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.dynamic.feed.DynamicFeed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DynamicScreen(
    onOpenVideo: (VideoTarget) -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    onOpenLive: (LiveRoute) -> Unit,
    onOpenDynamic: (String) -> Unit,
    onLogin: () -> Unit,
    refreshRequest: Int = 0,
    viewModel: DynamicViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val gridState = key(state.currentMid) { rememberLazyStaggeredGridState() }
    val topLevelNavSpace = LocalTopLevelNavSpace.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshVisitedUps()
    }
    var handledRefresh by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(refreshRequest) {
        if (handledRefresh == refreshRequest) return@LaunchedEffect
        handledRefresh = refreshRequest
        if (refreshRequest > 0) {
            if (state.items.isNotEmpty()) {
                gridState.scrollToItem(0)
            }
            viewModel.refresh()
        }
    }

    LaunchedEffect(actionMessage) {
        actionMessage?.let { message ->
            context.showAppToast(message)
            viewModel.consumeActionMessage()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("动态") }
            )
        }
    ) { padding ->
        if (!state.isLoggedIn) {
            LoginRequiredState(
                description = "登录后，查看你关注的 UP 主动态",
                onLogin = onLogin,
                modifier = Modifier.padding(padding).padding(bottom = topLevelNavSpace)
            )
            return@Scaffold
        }
        BiliPullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                state.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }

                state.errorMessage != null && state.items.isEmpty() -> {
                    LoadFailedState(
                        description = state.errorMessage.orEmpty().ifBlank { "加载动态失败" },
                        onRetry = viewModel::refresh,
                        modifier = Modifier.padding(bottom = topLevelNavSpace)
                    )
                }

                state.items.isEmpty() -> {
                    PageState(
                        icon = MaterialSymbols.Outlined.Dynamic_feed,
                        title = "暂无动态",
                        description = "关注 UP 主后，新的动态会出现在这里",
                        modifier = Modifier.padding(bottom = topLevelNavSpace)
                    )
                }

                else -> {
                    DynamicFeed(
                        state = state,
                        gridState = gridState,
                        onRetryRefresh = viewModel::refresh,
                        onLoadMore = viewModel::loadMore,
                        onOpenVideo = onOpenVideo,
                        onOpenSpace = onOpenSpace,
                        onVisitUp = viewModel::visitUp,
                        onOpenLive = onOpenLive,
                        onOpenDynamic = onOpenDynamic,
                        onAddToWatchLater = viewModel::addToWatchLater,
                        onUnfollow = viewModel::unfollow
                    )
                }
            }
        }
    }
}
