package com.dhs0319.bills.feature.im.navigation

import android.net.Uri
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.dhs0319.bills.core.model.ImSessionItem
import com.dhs0319.bills.core.navigation.billsPage
import com.dhs0319.bills.feature.im.conversation.ImConversationScreen
import com.dhs0319.bills.feature.im.feed.MsgFeedScreen
import com.dhs0319.bills.feature.im.followers.NewFollowersScreen
import com.dhs0319.bills.feature.im.likes.ReceivedLikesScreen
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoTarget

const val IM_ROUTE = "im"

private const val TALKER_ID_ARG = "talkerId"
private const val SESSION_TYPE_ARG = "sessionType"
private const val TITLE_ARG = "title"
private const val AVATAR_ARG = "avatar"
private const val AUTO_REPLY_ARG = "autoReply"
private const val IM_CONVERSATION_ROUTE =
    "im/conversation/{$TALKER_ID_ARG}/{$SESSION_TYPE_ARG}?$TITLE_ARG={$TITLE_ARG}&$AVATAR_ARG={$AVATAR_ARG}&$AUTO_REPLY_ARG={$AUTO_REPLY_ARG}"

const val IM_MSG_FEED_ROUTE = "im/msg_feed"
const val IM_RECEIVED_LIKES_ROUTE = "im/received_likes"
const val IM_NEW_FOLLOWERS_ROUTE = "im/new_followers"

fun NavController.navigateToNewFollowers() {
    navigate(IM_NEW_FOLLOWERS_ROUTE) { launchSingleTop = true }
}

fun NavGraphBuilder.imNewFollowersScreen(
    onBack: () -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit
) {
    billsPage(route = IM_NEW_FOLLOWERS_ROUTE) {
        NewFollowersScreen(
            onBack = onBack,
            onOpenSpace = onOpenSpace
        )
    }
}

fun NavController.navigateToReceivedLikes() {
    navigate(IM_RECEIVED_LIKES_ROUTE) { launchSingleTop = true }
}

fun NavGraphBuilder.imReceivedLikesScreen(
    onBack: () -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    onOpenVideoDetail: (VideoTarget) -> Unit,
    onOpenDynamicDetail: (String) -> Unit,
    onOpenLiveDetail: (LiveRoute) -> Unit
) {
    billsPage(route = IM_RECEIVED_LIKES_ROUTE) {
        ReceivedLikesScreen(
            onBack = onBack,
            onOpenSpace = onOpenSpace,
            onOpenVideoDetail = onOpenVideoDetail,
            onOpenDynamicDetail = onOpenDynamicDetail,
            onOpenLiveDetail = onOpenLiveDetail
        )
    }
}

fun NavController.navigateToImConversation(
    item: ImSessionItem
) {
    val talkerId = item.talkerId ?: return
    val sessionType = item.sessionType ?: return
    navigate(
        "im/conversation/$talkerId/$sessionType?title=${Uri.encode(item.name)}" +
            "&avatar=${Uri.encode(item.avatar.orEmpty())}" +
            "&$AUTO_REPLY_ARG=${item.latestMessageIsAutoReply}"
    )
}

fun NavGraphBuilder.imConversationScreen(
    onBack: () -> Unit,
    onOpenSpace: ((SpaceRoute) -> Unit)? = null,
    onOpenVideo: ((VideoTarget) -> Unit)? = null
) {
    composable(
        route = IM_CONVERSATION_ROUTE,
        arguments = listOf(
            navArgument(TALKER_ID_ARG) { type = NavType.LongType },
            navArgument(SESSION_TYPE_ARG) { type = NavType.IntType },
            navArgument(TITLE_ARG) {
                type = NavType.StringType
                defaultValue = ""
            },
            navArgument(AVATAR_ARG) {
                type = NavType.StringType
                defaultValue = ""
            },
            navArgument(AUTO_REPLY_ARG) {
                type = NavType.BoolType
                defaultValue = false
            }
        )
    ) {
        ImConversationScreen(
            onBack = onBack,
            onOpenSpace = onOpenSpace,
            onOpenVideo = onOpenVideo
        )
    }
}

fun NavController.navigateToMsgFeed() {
    navigate(IM_MSG_FEED_ROUTE)
}

fun NavGraphBuilder.imMsgFeedScreen(
    onBack: () -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit = {},
    onOpenVideoDetail: (VideoTarget) -> Unit = {},
    onOpenDynamicDetail: (String) -> Unit = {},
    onOpenLiveDetail: (LiveRoute) -> Unit = {}
) {
    billsPage(route = IM_MSG_FEED_ROUTE) {
        MsgFeedScreen(
            onBack = onBack,
            onOpenSpace = onOpenSpace,
            onOpenVideoDetail = onOpenVideoDetail,
            onOpenDynamicDetail = onOpenDynamicDetail,
            onOpenLiveDetail = onOpenLiveDetail
        )
    }
}
