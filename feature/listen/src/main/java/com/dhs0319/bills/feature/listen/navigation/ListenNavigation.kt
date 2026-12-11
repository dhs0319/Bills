package com.dhs0319.bills.feature.listen.navigation

import android.net.Uri
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.dhs0319.bills.feature.listen.detail.ListenDetailScreen

const val LISTEN_DETAIL_ROUTE = "listen_detail"
const val AUDIO_ONLY_DETAIL_ROUTE = "audio_only_detail"

fun NavController.navigateToListenDetail(
    oid: Long,
    itemType: Int,
    subId: Long,
    title: String,
    author: String,
    cover: String
) {
    val encodedTitle = Uri.encode(title)
    val encodedAuthor = Uri.encode(author)
    val encodedCover = Uri.encode(cover)
    navigate("$LISTEN_DETAIL_ROUTE/$oid/$itemType/$subId/$encodedTitle/$encodedAuthor/$encodedCover")
}

fun NavController.navigateToAudioOnlyDetail(title: String, author: String, cover: String) {
    navigate(
        "$AUDIO_ONLY_DETAIL_ROUTE/${Uri.encode(title)}/${Uri.encode(author)}/${Uri.encode(cover)}"
    )
}

fun NavGraphBuilder.listenDetailScreen(
    onBack: () -> Unit
) {
    composable(
        route = "$LISTEN_DETAIL_ROUTE/{oid}/{itemType}/{subId}/{title}/{author}/{cover}",
        arguments = listOf(
            navArgument("oid") { type = NavType.LongType },
            navArgument("itemType") { type = NavType.IntType },
            navArgument("subId") { type = NavType.LongType },
            navArgument("title") { type = NavType.StringType },
            navArgument("author") { type = NavType.StringType },
            navArgument("cover") { type = NavType.StringType }
        )
    ) { backStackEntry ->
        val oid = backStackEntry.arguments?.getLong("oid") ?: 0L
        val itemType = backStackEntry.arguments?.getInt("itemType") ?: 0
        val subId = backStackEntry.arguments?.getLong("subId") ?: 0L
        val title = backStackEntry.arguments?.getString("title")?.let { Uri.decode(it) } ?: ""
        val author = backStackEntry.arguments?.getString("author")?.let { Uri.decode(it) } ?: ""
        val cover = backStackEntry.arguments?.getString("cover")?.let { Uri.decode(it) } ?: ""
        ListenDetailScreen(
            oid = oid,
            itemType = itemType,
            subId = subId,
            title = title,
            author = author,
            cover = cover,
            onBack = onBack
        )
    }
}

fun NavGraphBuilder.audioOnlyDetailScreen(onBack: () -> Unit) {
    composable(
        route = "$AUDIO_ONLY_DETAIL_ROUTE/{title}/{author}/{cover}",
        arguments = listOf(
            navArgument("title") { type = NavType.StringType },
            navArgument("author") { type = NavType.StringType },
            navArgument("cover") { type = NavType.StringType }
        )
    ) { backStackEntry ->
        val title = backStackEntry.arguments?.getString("title")?.let { Uri.decode(it) }.orEmpty()
        val author = backStackEntry.arguments?.getString("author")?.let { Uri.decode(it) }.orEmpty()
        val cover = backStackEntry.arguments?.getString("cover")?.let { Uri.decode(it) }.orEmpty()
        ListenDetailScreen(
            oid = 0L,
            itemType = 0,
            subId = 0L,
            title = title,
            author = author,
            cover = cover,
            onBack = onBack,
            audioOnlySource = true
        )
    }
}
