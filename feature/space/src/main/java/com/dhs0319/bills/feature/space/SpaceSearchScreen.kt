package com.dhs0319.bills.feature.space

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dhs0319.bills.core.designsystem.component.PageLoading
import com.dhs0319.bills.core.designsystem.component.SearchCapsuleField
import com.dhs0319.bills.core.designsystem.component.pageBackgroundTopBarColors
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.dynamic.card.dynamicCards
import com.dhs0319.bills.feature.dynamic.card.dynamicGridLayout

private val searchTabs = SpaceSearchTab.entries.map { it.label }

@Composable
internal fun SpaceSearchScreen(
    onBack: () -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onOpenDynamic: (String) -> Unit,
    onOpenLive: (LiveRoute) -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    viewModel: SpaceSearchViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SpaceSearchContent(
        viewModel.host, state, onBack, onOpenVideo, onOpenDynamic, onOpenLive, onOpenSpace,
        viewModel::submit, viewModel::ensureLoaded, viewModel::load
    )
}

@Composable
internal fun SpaceSearchContent(
    host: SpaceRoute,
    state: SpaceSearchState,
    onBack: () -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onOpenDynamic: (String) -> Unit,
    onOpenLive: (LiveRoute) -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    onSubmit: (String, SpaceSearchTab) -> Unit,
    onEnsureLoaded: (SpaceSearchTab) -> Unit,
    onLoad: (SpaceSearchTab) -> Unit
) {
    val pager = rememberPagerState { searchTabs.size }
    val selected = SpaceSearchTab.entries[pager.settledPage]
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        SpaceSearchBar(host.name, state.query, onBack) { onSubmit(it, selected) }
        if (state.query.isBlank()) return@Column

        LaunchedEffect(selected, state.query) {
            onEnsureLoaded(selected)
        }
        val safe = WindowInsets.safeDrawing.asPaddingValues()
        val direction = LocalLayoutDirection.current
        val side = maxOf(safe.calculateLeftPadding(direction), safe.calculateRightPadding(direction))
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val layout = dynamicGridLayout(maxWidth, side)
            val videos = key(state.query) { rememberLazyStaggeredGridState() }
            val dynamics = key(state.query) { rememberLazyStaggeredGridState() }
            Column(Modifier.fillMaxSize()) {
                SpaceTabs(pager, mainTabHeight(), layout.edge, tabs = searchTabs, onReselect = {
                    val grid = if (selected == SpaceSearchTab.VIDEOS) videos else dynamics
                    grid.requestScrollToItem(0)
                })
                HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), overscrollEffect = null) { page ->
                    val tab = SpaceSearchTab.entries[page]
                    val feed = state.feed(tab) ?: return@HorizontalPager
                    if (feed.loading && feed.items.isEmpty()) {
                        key(state.query) {
                            PageLoading(Modifier.padding(bottom = safe.calculateBottomPadding()))
                        }
                        return@HorizontalPager
                    }
                    val dynamic = tab == SpaceSearchTab.DYNAMICS
                    SpaceFeedGrid(
                        grid = if (dynamic) dynamics else videos, layout = layout,
                        feed = feed,
                        dynamic = dynamic, label = tab.label, bottom = safe.calculateBottomPadding(),
                        onLoadMore = if (selected == tab) ({ onLoad(tab) }) else null,
                        onRetry = { onLoad(tab) }, emptyMessage = "没有找到相关${tab.label}"
                    ) {
                        if (dynamic) {
                            dynamicCards(
                                state.dynamics?.items.orEmpty(), layout, host, null,
                                onOpenDynamic, onOpenLive, onOpenVideo, onOpenSpace
                            )
                        } else {
                            submissionRows(layout, state.videos?.items.orEmpty(), null, onOpenDynamic, onOpenVideo)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpaceSearchBar(name: String?, query: String, onBack: () -> Unit, onSubmit: (String) -> Unit) {
    var input by rememberSaveable { mutableStateOf(query) }
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (query.isBlank()) {
            withFrameNanos { }
            focus.requestFocus()
            keyboard?.show()
        }
    }
    fun dismiss() {
        manager.clearFocus()
        keyboard?.hide()
    }
    fun submit() {
        if (input.isBlank()) return
        dismiss()
        input = input.trim()
        onSubmit(input)
    }
    TopAppBar(
        title = {
            SearchCapsuleField(
                value = input,
                onValueChange = {
                    input = it
                    if (it.isBlank() && query.isNotEmpty()) onSubmit("")
                },
                placeholder = if (name.isNullOrBlank()) "搜索该空间" else "搜索 $name 的空间",
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() })
            )
        },
        navigationIcon = {
            IconButton(onClick = {
                dismiss()
                onBack()
            }) { Icon(MirroredSymbols.ArrowBack, "返回") }
        },
        actions = {
            TextButton(onClick = { submit() }, enabled = input.isNotBlank()) { Text("搜索") }
        },
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        colors = pageBackgroundTopBarColors()
    )
}
