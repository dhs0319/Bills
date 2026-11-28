package com.dhs0319.bills.feature.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.search.landing.SearchLandingPanel
import com.dhs0319.bills.feature.search.result.SearchResultsContent
import com.dhs0319.bills.feature.search.suggestion.SearchSuggestionsPanel

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onOpenLive: (LiveRoute) -> Unit,
    onOpenArticle: (String, Int) -> Unit,
    viewModel: SearchViewModel = hiltViewModel()
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    var filtersExpanded by remember(viewModel.keyword, viewModel.category) { mutableStateOf(false) }
    val clearFocus = {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        Unit
    }
    val handleBack = {
        clearFocus()
        if (filtersExpanded) {
            filtersExpanded = false
        } else if (!viewModel.consumeBack()) {
            onBack()
        }
    }

    BackHandler(onBack = handleBack)

    LaunchedEffect(viewModel, context) {
        viewModel.watchLaterFeedback.collect { context.showAppToast(it) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            SearchTopBar(
                text = viewModel.input,
                placeholder = viewModel.defaultWord?.display ?: "搜索 B 站",
                autoFocus = viewModel.keyword.isBlank() && viewModel.input.isBlank(),
                onTextChange = viewModel::updateInput,
                onInputFocus = {
                    filtersExpanded = false
                    viewModel.showInputSuggestions()
                },
                onBack = handleBack,
                onSearch = {
                    filtersExpanded = false
                    viewModel.submitSearch()
                },
                onOpenSpace = { uid ->
                    clearFocus()
                    onOpenSpace(SpaceRoute(mid = uid))
                }
            )
        }
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            if (viewModel.keyword.isBlank()) {
                val histories by viewModel.histories.collectAsStateWithLifecycle()
                SearchLandingPanel(
                    state = viewModel.landingState,
                    histories = histories,
                    onSearch = { keyword ->
                        clearFocus()
                        viewModel.submitSearch(keyword)
                    },
                    onDeleteHistory = viewModel::deleteHistory,
                    onClearHistory = viewModel::clearHistory,
                    onRetry = { viewModel.loadLanding(forceRefresh = true) },
                    onRefreshDiscovery = viewModel::refreshDiscovery
                )
            } else {
                key(viewModel.keyword) {
                    SearchResultsContent(
                        viewModel = viewModel,
                        filtersExpanded = filtersExpanded,
                        onFiltersExpandedChange = { filtersExpanded = it },
                        onOpenSpace = onOpenSpace,
                        onOpenVideo = onOpenVideo,
                        onOpenLive = onOpenLive,
                        onOpenArticle = onOpenArticle
                    )
                }
            }
            if (viewModel.suggestions.isVisible) {
                Surface(Modifier.fillMaxSize()) {
                    SearchSuggestionsPanel(
                        query = viewModel.suggestions.query,
                        suggestions = viewModel.suggestions.items,
                        onSearch = { suggestion ->
                            clearFocus()
                            viewModel.submitSearch(suggestion)
                        }
                    )
                }
            }
        }
    }
}
