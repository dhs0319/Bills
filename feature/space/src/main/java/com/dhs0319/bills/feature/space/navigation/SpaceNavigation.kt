package com.dhs0319.bills.feature.space.navigation

import android.net.Uri
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.SpacePlaylist
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.SpaceRouteTool
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.navigation.billsPage
import com.dhs0319.bills.feature.space.SpaceScreen
import com.dhs0319.bills.feature.space.SpaceSearchScreen

const val SPACE_MID_ARG = "mid"
const val SPACE_NAME_ARG = "name"
const val SPACE_FROM_ARG = "from"
const val SPACE_FROM_VIEW_AID_ARG = "fromViewAid"

private const val SPACE_ROUTE =
    "space/{$SPACE_MID_ARG}" +
            "?$SPACE_NAME_ARG={$SPACE_NAME_ARG}" +
            "&$SPACE_FROM_ARG={$SPACE_FROM_ARG}" +
            "&$SPACE_FROM_VIEW_AID_ARG={$SPACE_FROM_VIEW_AID_ARG}"

fun NavController.navigateToSpace(route: SpaceRoute) {
    navigate(
        "space/${route.mid}" +
                "?$SPACE_NAME_ARG=${Uri.encode(route.name.orEmpty())}" +
                "&$SPACE_FROM_ARG=${route.from}" +
                "&$SPACE_FROM_VIEW_AID_ARG=${route.fromViewAid ?: -1L}"
    )
}

fun NavController.navigateToSpaceSearch(host: SpaceRoute) {
    navigate("space_search/${host.mid}?$SPACE_NAME_ARG=${Uri.encode(host.name.orEmpty())}")
}

fun NavGraphBuilder.spaceScreen(
    onBack: () -> Unit,
    onSearch: (SpaceRoute) -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onPlayAll: (SpacePlaylist) -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    onOpenDynamic: (String) -> Unit = {},
    onOpenLive: (LiveRoute) -> Unit = {},
    onOpenIm: ((Long, String, String?) -> Unit)? = null,
    onOpenRelation: (Long, Int) -> Unit = { _, _ -> }
) {
    billsPage(
        route = SPACE_ROUTE,
        arguments = listOf(
            navArgument(SPACE_MID_ARG) {
                type = NavType.LongType
                defaultValue = 0L
            },
            navArgument(SPACE_NAME_ARG) {
                type = NavType.StringType
                defaultValue = ""
            },
            navArgument(SPACE_FROM_ARG) {
                type = NavType.IntType
                defaultValue = SpaceRouteTool.FROM_DEFAULT
            },
            navArgument(SPACE_FROM_VIEW_AID_ARG) {
                type = NavType.LongType
                defaultValue = -1L
            }
        )
    ) {
        SpaceScreen(
            onBack = onBack,
            onSearch = onSearch,
            onOpenVideo = onOpenVideo,
            onPlayAll = onPlayAll,
            onOpenSpace = onOpenSpace,
            onOpenDynamic = onOpenDynamic,
            onOpenLive = onOpenLive,
            onOpenIm = onOpenIm,
            onOpenRelation = onOpenRelation
        )
    }
    billsPage(
        route = "space_search/{$SPACE_MID_ARG}?$SPACE_NAME_ARG={$SPACE_NAME_ARG}",
        arguments = listOf(
            navArgument(SPACE_MID_ARG) { type = NavType.LongType },
            navArgument(SPACE_NAME_ARG) { type = NavType.StringType; defaultValue = "" }
        )
    ) {
        SpaceSearchScreen(onBack, onOpenVideo, onOpenDynamic, onOpenLive, onOpenSpace)
    }
}

fun NavController.navigateToSpaceRelation(vmid: Long, initialTab: Int) {
    navigate("space_relation/$vmid?initialTab=$initialTab")
}

fun NavGraphBuilder.spaceRelationScreen(
    onBack: () -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit
) {
    billsPage(
        route = "space_relation/{vmid}?initialTab={initialTab}",
        arguments = listOf(
            navArgument("vmid") {
                type = NavType.LongType
                defaultValue = 0L
            },
            navArgument("initialTab") {
                type = NavType.IntType
                defaultValue = 0
            }
        )
    ) {
        com.dhs0319.bills.feature.space.relation.RelationScreen(
            onBack = onBack,
            onOpenSpace = onOpenSpace
        )
    }
}
