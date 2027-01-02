package com.dhs0319.bills.feature.favorite.navigation

import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.navArgument
import com.dhs0319.bills.core.model.FavoriteContentTarget
import com.dhs0319.bills.core.model.FavoriteFolder
import com.dhs0319.bills.core.navigation.billsPage
import com.dhs0319.bills.feature.favorite.FavoriteScreen
import com.dhs0319.bills.feature.favorite.FavoriteTab
import com.dhs0319.bills.feature.favorite.FavoriteViewModel
import com.dhs0319.bills.feature.favorite.folder.FavoriteFolderEditorScreen
import com.dhs0319.bills.feature.favorite.folderdetail.FavoriteFolderDetailScreen
import com.dhs0319.bills.feature.favorite.folderdetail.FavoriteFolderDetailViewModel
import com.dhs0319.bills.feature.favorite.search.FavoriteSearchScreen

const val FAVORITE_ROUTE = "favorite"
internal const val FAVORITE_SEARCH_TAB = "tab"
private const val FAVORITE_SEARCH_ROUTE = "favorite/search"
private const val FAVORITE_CREATE_ROUTE = "favorite/create"
private const val CREATED_FOLDER_RESULT = "favorite.createdFolder"
private const val FAVORITE_EDIT_ROUTE = "favorite/edit"
internal const val FAVORITE_FOLDER_FID_ARG = "fid"
internal const val FAVORITE_FOLDER_TITLE_ARG = "title"
internal const val FAVORITE_FOLDER_COUNT_ARG = "mediaCount"
internal const val FAVORITE_FOLDER_PUBLIC_ARG = "isPublic"
internal const val FAVORITE_FOLDER_CREATED_AT_ARG = "createdAtSec"
private const val FAVORITE_FOLDER_DETAIL_ROUTE =
    "favorite/folder/{$FAVORITE_FOLDER_FID_ARG}" +
        "?$FAVORITE_FOLDER_TITLE_ARG={$FAVORITE_FOLDER_TITLE_ARG}" +
        "&$FAVORITE_FOLDER_COUNT_ARG={$FAVORITE_FOLDER_COUNT_ARG}" +
        "&$FAVORITE_FOLDER_PUBLIC_ARG={$FAVORITE_FOLDER_PUBLIC_ARG}" +
        "&$FAVORITE_FOLDER_CREATED_AT_ARG={$FAVORITE_FOLDER_CREATED_AT_ARG}"

fun NavController.navigateToFavorite() {
    navigate(FAVORITE_ROUTE)
}

fun NavController.navigateToCreateFavoriteFolder() {
    navigate(FAVORITE_CREATE_ROUTE) { launchSingleTop = true }
}

fun NavBackStackEntry.consumeCreatedFavoriteFolder(onCreated: (Long?, String) -> Unit) {
    val result = savedStateHandle.remove<Bundle>(CREATED_FOLDER_RESULT) ?: return
    val id = result.getLong(FAVORITE_FOLDER_FID_ARG).takeIf { it > 0L }
    onCreated(id, result.getString(FAVORITE_FOLDER_TITLE_ARG).orEmpty())
}

fun NavController.navigateToFavoriteFolder(folder: FavoriteFolder) {
    navigate(
        "favorite/folder/${folder.fid}" +
            "?$FAVORITE_FOLDER_TITLE_ARG=${Uri.encode(folder.title)}" +
            "&$FAVORITE_FOLDER_COUNT_ARG=${folder.mediaCount}" +
            "&$FAVORITE_FOLDER_PUBLIC_ARG=${folder.isPublic?.toString().orEmpty()}" +
            "&$FAVORITE_FOLDER_CREATED_AT_ARG=${folder.createdAtSec}"
    )
}

fun NavGraphBuilder.favoriteScreen(
    navController: NavController,
    onBack: () -> Unit,
    onOpenContent: (FavoriteContentTarget) -> Unit,
    onOpenFolder: (FavoriteFolder) -> Unit,
    onLogin: () -> Unit
) {
    billsPage(FAVORITE_ROUTE) {
        FavoriteScreen(
            onBack = onBack,
            onSearch = { tab ->
                navController.navigate("$FAVORITE_SEARCH_ROUTE/${tab.name}") { launchSingleTop = true }
            },
            onCreateFolder = navController::navigateToCreateFavoriteFolder,
            onOpenContent = onOpenContent,
            onOpenFolder = onOpenFolder,
            onLogin = onLogin
        )
    }
    billsPage(
        route = "$FAVORITE_SEARCH_ROUTE/{$FAVORITE_SEARCH_TAB}?$FAVORITE_FOLDER_FID_ARG={$FAVORITE_FOLDER_FID_ARG}",
        arguments = listOf(
            navArgument(FAVORITE_SEARCH_TAB) { type = NavType.StringType },
            navArgument(FAVORITE_FOLDER_FID_ARG) {
                type = NavType.LongType
                defaultValue = 0L
            }
        )
    ) { entry ->
        val parent = remember(entry) { navController.getBackStackEntry(FAVORITE_ROUTE) }
        val favorites = hiltViewModel<FavoriteViewModel>(parent)
        FavoriteSearchScreen(
            onBack = onBack,
            loadedFolders = favorites::loadedFolders,
            foldersForSearch = favorites::foldersForSearch,
            onOpenContent = onOpenContent,
            onOpenFolder = onOpenFolder
        )
    }
    billsPage(FAVORITE_CREATE_ROUTE) { entry ->
        // 视频页可以直接新建，也可能是从收藏首页打开的视频。
        val parent = remember(entry) {
            navController.navigatorProvider.getNavigator(ComposeNavigator::class.java)
                .backStack.value.lastOrNull { it.destination.route == FAVORITE_ROUTE }
        }
        val favorites = parent?.let { hiltViewModel<FavoriteViewModel>(it) }
        FavoriteFolderEditorScreen(
            onBack = onBack,
            onSaved = { info ->
                if (navController.currentBackStackEntry === entry) {
                    favorites?.onFolderCreated()
                    val caller = navController.previousBackStackEntry
                    if (caller != null && caller !== parent) {
                        caller.savedStateHandle[CREATED_FOLDER_RESULT] = Bundle().apply {
                            putLong(FAVORITE_FOLDER_FID_ARG, info.mediaId ?: 0L)
                            putString(FAVORITE_FOLDER_TITLE_ARG, info.title)
                        }
                    }
                    onBack()
                }
            }
        )
    }
    billsPage(
        route = "$FAVORITE_EDIT_ROUTE/{$FAVORITE_FOLDER_FID_ARG}",
        arguments = listOf(navArgument(FAVORITE_FOLDER_FID_ARG) { type = NavType.LongType })
    ) { entry ->
        val parent = remember(entry) { navController.getBackStackEntry(FAVORITE_ROUTE) }
        val detail = remember(entry) { navController.getBackStackEntry(FAVORITE_FOLDER_DETAIL_ROUTE) }
        val favorites = hiltViewModel<FavoriteViewModel>(parent)
        val folder = hiltViewModel<FavoriteFolderDetailViewModel>(detail)
        FavoriteFolderEditorScreen(
            onBack = onBack,
            loadInfo = folder::infoForEdit,
            onSaved = { info ->
                if (navController.currentBackStackEntry === entry) {
                    val fid = requireNotNull(entry.arguments).getLong(FAVORITE_FOLDER_FID_ARG)
                    folder.onFolderEdited(info)
                    favorites.onFolderEdited(fid, info)
                    onBack()
                }
            }
        )
    }
    billsPage(
        route = FAVORITE_FOLDER_DETAIL_ROUTE,
        arguments = listOf(
            navArgument(FAVORITE_FOLDER_FID_ARG) { type = NavType.LongType },
            navArgument(FAVORITE_FOLDER_TITLE_ARG) {
                type = NavType.StringType
                defaultValue = ""
            },
            navArgument(FAVORITE_FOLDER_COUNT_ARG) {
                type = NavType.IntType
                defaultValue = 0
            },
            navArgument(FAVORITE_FOLDER_PUBLIC_ARG) {
                type = NavType.StringType
                defaultValue = ""
            },
            navArgument(FAVORITE_FOLDER_CREATED_AT_ARG) {
                type = NavType.LongType
                defaultValue = 0L
            }
        )
    ) { entry ->
        val fid = requireNotNull(entry.arguments).getLong(FAVORITE_FOLDER_FID_ARG)
        val parent = remember(entry) { navController.getBackStackEntry(FAVORITE_ROUTE) }
        val favorites = hiltViewModel<FavoriteViewModel>(parent)
        FavoriteFolderDetailScreen(
            onBack = onBack,
            onSearch = {
                navController.navigate(
                    "$FAVORITE_SEARCH_ROUTE/${FavoriteTab.CONTENT.name}?$FAVORITE_FOLDER_FID_ARG=$fid"
                ) { launchSingleTop = true }
            },
            onEdit = {
                navController.navigate("$FAVORITE_EDIT_ROUTE/$fid") { launchSingleTop = true }
            },
            onDeleted = { hadItems ->
                if (navController.currentBackStackEntry === entry) {
                    favorites.onFolderDeleted(fid, hadItems)
                    onBack()
                }
            },
            onOpenContent = onOpenContent
        )
    }
}
