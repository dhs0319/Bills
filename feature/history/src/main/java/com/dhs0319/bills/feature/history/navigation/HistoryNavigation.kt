package com.dhs0319.bills.feature.history.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.dhs0319.bills.core.model.HistoryTab
import com.dhs0319.bills.core.model.HistoryTarget
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab
import com.dhs0319.bills.core.navigation.billsPage
import com.dhs0319.bills.feature.history.HistoryScreen
import com.dhs0319.bills.feature.history.search.HistorySearchScreen
import com.dhs0319.bills.feature.history.watchlater.WatchLaterScreen

const val HISTORY_ROUTE = "history"
const val HISTORY_SEARCH_ROUTE = "history_search"
const val WATCH_LATER_ROUTE = "watch_later"
private const val HISTORY_SEARCH_TAB_ARG = "tab"

fun NavController.navigateToHistory() {
    navigate(HISTORY_ROUTE)
}

fun NavController.navigateToHistorySearch(tab: HistoryTab) {
    navigate("$HISTORY_SEARCH_ROUTE/${tab.business}") {
        launchSingleTop = true
    }
}

fun NavController.navigateToWatchLater() {
    navigate(WATCH_LATER_ROUTE)
}

fun NavGraphBuilder.historyScreen(
    onBack: () -> Unit,
    onSearch: (HistoryTab) -> Unit,
    onOpenHistoryTarget: (HistoryTarget?) -> Unit,
    onLogin: () -> Unit
) {
    billsPage(HISTORY_ROUTE) {
        HistoryScreen(
            onBack = onBack,
            onSearch = onSearch,
            onOpenHistoryTarget = onOpenHistoryTarget,
            onLogin = onLogin
        )
    }
}

fun NavGraphBuilder.historySearchScreen(
    onBack: () -> Unit,
    onOpenHistoryTarget: (HistoryTarget?) -> Unit
) {
    billsPage(
        route = "$HISTORY_SEARCH_ROUTE/{$HISTORY_SEARCH_TAB_ARG}",
        arguments = listOf(
            navArgument(HISTORY_SEARCH_TAB_ARG) {
                type = NavType.StringType
            }
        )
    ) {
        HistorySearchScreen(
            onBack = onBack,
            onOpenHistoryTarget = onOpenHistoryTarget
        )
    }
}

fun NavGraphBuilder.watchLaterScreen(
    onBack: () -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onPlayAll: (WatchLaterTab, Boolean, WatchLaterPage) -> Unit,
    onLogin: () -> Unit
) {
    billsPage(WATCH_LATER_ROUTE) {
        WatchLaterScreen(
            onBack = onBack,
            onOpenVideo = onOpenVideo,
            onPlayAll = onPlayAll,
            onLogin = onLogin
        )
    }
}
