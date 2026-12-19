package com.dhs0319.bills.feature.download.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.dhs0319.bills.core.navigation.billsPage
import com.dhs0319.bills.feature.download.DownloadScreen
import com.dhs0319.bills.feature.download.DownloadViewModel
import com.dhs0319.bills.feature.download.player.DownloadPlayerScreen

private const val DOWNLOAD_ROUTE = "download"
private const val TASK_ID_ARG = "taskId"
private const val DOWNLOAD_PLAYER_ROUTE = "download/player/{$TASK_ID_ARG}"

fun NavController.navigateToDownload() {
    navigate(DOWNLOAD_ROUTE)
}

fun NavController.navigateToDownloadPlayer(taskId: Long) {
    navigate("download/player/$taskId")
}

fun NavGraphBuilder.downloadScreen(
    navController: NavController,
    onBack: () -> Unit,
    viewModel: DownloadViewModel,
    closePlaybackHost: () -> Unit = {}
) {
    billsPage(DOWNLOAD_ROUTE) {
        DownloadScreen(
            onBack = onBack,
            onOpenPlayer = { taskId -> navController.navigateToDownloadPlayer(taskId) },
            viewModel = viewModel
        )
    }

    composable(
        route = DOWNLOAD_PLAYER_ROUTE,
        arguments = listOf(
            navArgument(TASK_ID_ARG) { type = NavType.LongType }
        )
    ) { entry ->
        androidx.compose.runtime.LaunchedEffect(entry) {
            closePlaybackHost()
        }
        DownloadPlayerScreen(onBack = onBack)
    }
}
