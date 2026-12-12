package com.dhs0319.bills.navigation

import android.content.res.Configuration
import android.os.Bundle
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.Stable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import com.dhs0319.bills.core.designsystem.theme.LocalTopLevelNavSpace
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.os.bundleOf
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Search
import com.dhs0319.bills.core.designsystem.component.roundScreenSafePadding
import com.dhs0319.bills.core.designsystem.component.AvatarImage
import com.dhs0319.bills.core.designsystem.theme.ThemeConfig
import com.dhs0319.bills.core.designsystem.theme.ThemeMode
import com.dhs0319.bills.core.designsystem.theme.buildNavTransitions
import com.dhs0319.bills.core.model.FavoriteContentTarget
import com.dhs0319.bills.core.model.HistoryTarget
import com.dhs0319.bills.core.model.ImSessionItem
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.SearchDefaultWord
import com.dhs0319.bills.core.model.StreamPlaybackTarget
import com.dhs0319.bills.core.model.VideoSrc
import com.dhs0319.bills.core.model.VideoTarget

import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.core.model.WebLinkTarget
import com.dhs0319.bills.feature.dynamic.DynamicScreen
import com.dhs0319.bills.feature.dynamic.navigation.dynamicDetailScreen
import com.dhs0319.bills.feature.dynamic.navigation.navigateToDynamicDetail
import com.dhs0319.bills.feature.auth.navigation.ACCOUNT_ROUTE
import com.dhs0319.bills.feature.auth.navigation.LOGIN_ROUTE
import com.dhs0319.bills.feature.auth.navigation.SMS_LOGIN_ROUTE
import com.dhs0319.bills.feature.auth.navigation.accountScreen
import com.dhs0319.bills.feature.auth.navigation.loginScreen
import com.dhs0319.bills.feature.auth.navigation.smsLoginScreen
import com.dhs0319.bills.feature.download.navigation.downloadScreen
import com.dhs0319.bills.feature.download.navigation.navigateToDownload
import com.dhs0319.bills.feature.favorite.navigation.favoriteScreen
import com.dhs0319.bills.feature.favorite.navigation.navigateToFavorite
import com.dhs0319.bills.feature.favorite.navigation.navigateToFavoriteFolder
import com.dhs0319.bills.feature.history.navigation.historyScreen
import com.dhs0319.bills.feature.history.navigation.historySearchScreen
import com.dhs0319.bills.feature.history.navigation.navigateToHistory
import com.dhs0319.bills.feature.history.navigation.navigateToHistorySearch
import com.dhs0319.bills.feature.history.navigation.navigateToWatchLater
import com.dhs0319.bills.feature.history.navigation.watchLaterScreen
import com.dhs0319.bills.feature.home.HomeScreen
import com.dhs0319.bills.feature.im.ImScreen
import com.dhs0319.bills.feature.im.navigation.imConversationScreen
import com.dhs0319.bills.feature.im.navigation.imMsgFeedScreen
import com.dhs0319.bills.feature.im.navigation.imNewFollowersScreen
import com.dhs0319.bills.feature.im.navigation.imReceivedLikesScreen
import com.dhs0319.bills.feature.im.navigation.navigateToImConversation
import com.dhs0319.bills.feature.im.navigation.navigateToMsgFeed
import com.dhs0319.bills.feature.im.navigation.navigateToNewFollowers
import com.dhs0319.bills.feature.im.navigation.navigateToReceivedLikes
import com.dhs0319.bills.feature.listen.navigation.audioOnlyDetailScreen
import com.dhs0319.bills.feature.listen.navigation.AUDIO_ONLY_DETAIL_ROUTE
import com.dhs0319.bills.feature.listen.navigation.listenDetailScreen
import com.dhs0319.bills.feature.listen.navigation.LISTEN_DETAIL_ROUTE
import com.dhs0319.bills.feature.listen.navigation.navigateToAudioOnlyDetail
import com.dhs0319.bills.feature.listen.navigation.navigateToListenDetail
import com.dhs0319.bills.feature.listen.playback.ListenPlaybackTarget
import com.dhs0319.bills.feature.live.LiveViewModel
import com.dhs0319.bills.feature.search.navigation.navigateToSearch
import com.dhs0319.bills.feature.search.navigation.searchScreen
import com.dhs0319.bills.feature.space.navigation.navigateToSpace
import com.dhs0319.bills.feature.space.navigation.spaceScreen
import com.dhs0319.bills.feature.space.navigation.spaceRelationScreen
import com.dhs0319.bills.feature.space.navigation.navigateToSpaceRelation
import com.dhs0319.bills.feature.home.interest.InterestScreen
import com.dhs0319.bills.feature.settings.SettingsViewModel
import com.dhs0319.bills.feature.settings.navigation.HOME_INTEREST_ROUTE
import com.dhs0319.bills.feature.settings.navigation.SETTINGS_ROUTE
import com.dhs0319.bills.feature.settings.navigation.settingsScreen
import com.dhs0319.bills.feature.download.DownloadViewModel
import com.dhs0319.bills.feature.user.UserScreen
import com.dhs0319.bills.feature.user.UserDest
import com.dhs0319.bills.feature.user.UserViewModel
import com.dhs0319.bills.feature.video.VideoViewModel
import com.dhs0319.bills.playback.PlaybackHost
import com.dhs0319.bills.playback.PlaybackHostViewModel
import com.dhs0319.bills.playback.PlaybackHostMode
import com.dhs0319.bills.playback.AudioPlaybackHost
import kotlinx.coroutines.flow.Flow
import kotlin.math.sqrt

private const val MAIN_ROUTE = "main"
private const val PENDING_CONVERSATION_KEY = "pending_conversation"
private val topLevelNavEdgePadding = 4.dp
private val topLevelNavGap = 8.dp
private val topLevelNavScrollThreshold = 72.dp
private const val topLevelNavAnimationDurationMillis = 220
private const val floatingNavSelectionDurationMillis = 140
@Composable
fun AppNavHost(
    themeConfig: ThemeConfig = ThemeConfig(),
    appLink: WebLinkTarget? = null,
    onAppLinkConsumed: () -> Unit = {}
) {
    val rootNavController = rememberNavController()
    val navigationViewModel: AppNavigationViewModel = hiltViewModel()
    val openLogin: () -> Unit = {
        rootNavController.navigate(SMS_LOGIN_ROUTE) { launchSingleTop = true }
    }
    val openConversation: (ImSessionItem) -> Unit = openConversation@{ item ->
        val talkerId = item.talkerId ?: return@openConversation
        val sessionType = item.sessionType ?: return@openConversation
        if (navigationViewModel.isLoggedIn) {
            rootNavController.navigateToImConversation(item)
        } else {
            openLogin()
            // Keep the destination with this login entry so cancelling login discards it.
            rootNavController.currentBackStackEntry?.savedStateHandle?.set(
                PENDING_CONVERSATION_KEY,
                bundleOf(
                    "talkerId" to talkerId,
                    "sessionType" to sessionType,
                    "name" to item.name,
                    "avatar" to item.avatar,
                    "autoReply" to item.latestMessageIsAutoReply
                )
            )
        }
    }
    val completeLogin: () -> Unit = {
        val pending = rootNavController.currentBackStackEntry?.savedStateHandle
            ?.remove<Bundle>(PENDING_CONVERSATION_KEY)
        rootNavController.popBackStack()
        if (pending != null && navigationViewModel.isLoggedIn) {
            val talkerId = pending.getLong("talkerId")
            rootNavController.navigateToImConversation(
                ImSessionItem(
                    key = "login:$talkerId",
                    talkerId = talkerId,
                    sessionType = pending.getInt("sessionType"),
                    name = pending.getString("name").orEmpty(),
                    avatar = pending.getString("avatar"),
                    latestMessageIsAutoReply = pending.getBoolean("autoReply")
                )
            )
        }
    }
    val switchLoginMethod: (String, String) -> Unit = { fromRoute, toRoute ->
        val pending = rootNavController.currentBackStackEntry?.savedStateHandle
            ?.get<Bundle>(PENDING_CONVERSATION_KEY)
        rootNavController.navigate(toRoute) {
            popUpTo(fromRoute) { inclusive = true }
        }
        if (pending != null) {
            rootNavController.currentBackStackEntry?.savedStateHandle
                ?.set(PENDING_CONVERSATION_KEY, pending)
        }
    }
    val roundSafePadding = roundScreenSafePadding(themeConfig.roundScreenSafePaddingScale)
    var currentTab by rememberSaveable { mutableStateOf(TopLevelRoute.HOME) }
    val downloadViewModel: DownloadViewModel = hiltViewModel()
    val playbackHostViewModel: PlaybackHostViewModel = hiltViewModel()
    val videoViewModel: VideoViewModel = hiltViewModel()
    val liveViewModel: LiveViewModel = hiltViewModel()
    val hostMode = playbackHostViewModel.hostMode
    val closeVideoHost: () -> Unit = {
        playbackHostViewModel.close()
    }
    val dismissPlaybackHost: () -> Unit = {
        if (playbackHostViewModel.miniPlayerAvailable.value) {
            playbackHostViewModel.minimize()
        } else {
            when (playbackHostViewModel.currentTarget.value) {
                is StreamPlaybackTarget.Video -> closeVideoHost()
                is StreamPlaybackTarget.Live, null -> playbackHostViewModel.close()
            }
        }
    }
    val goHomeFromVideo: () -> Unit = {
        dismissPlaybackHost()
        rootNavController.popBackStack(MAIN_ROUTE, false)
        currentTab = TopLevelRoute.HOME
    }
    val openVideo: (VideoTarget) -> Unit = { target ->
        playbackHostViewModel.hide()
        rootNavController.navigateToVideo(target)
    }
    val openLive: (LiveRoute) -> Unit = { route ->
        liveViewModel.openRoute(route)
        playbackHostViewModel.openLive(route)
        playbackHostViewModel.expand()
    }
    val openHistoryTarget: (HistoryTarget?) -> Unit = { target ->
        when (target) {
            is HistoryTarget.Video -> openVideo(target.target)
            is HistoryTarget.Live -> openLive(target.route)
            is HistoryTarget.Article -> rootNavController.navigateToDynamicDetail(target.opusId,1)
            null -> Unit
        }
    }
    val openListenDetail: (Long, Int, Long, String, String, String) -> Unit = {
        oid,
        itemType,
        subId,
        title,
        author,
        cover ->
        playbackHostViewModel.close()
        rootNavController.navigateToListenDetail(oid, itemType, subId, title, author, cover)
    }
    val openAudioOnlyDetail: (String, String, String) -> Unit = { title, author, cover ->
        rootNavController.navigateToAudioOnlyDetail(title, author, cover)
    }
    val openArticle: (String, Int) -> Unit = { opusId, opusType ->
        playbackHostViewModel.minimize()
        rootNavController.navigateToDynamicDetail(opusId, opusType)
    }
    val transitions = remember(themeConfig.transitionStyle, themeConfig.animationSpeed) {
        buildNavTransitions<NavBackStackEntry>(
            themeConfig.transitionStyle,
            themeConfig.animationSpeed
        )
    }

    LaunchedEffect(appLink) {
        when (val target = appLink ?: return@LaunchedEffect) {
            is WebLinkTarget.ToVideo -> openVideo(target.target)
            is WebLinkTarget.ToSpace -> rootNavController.navigateToSpace(
                SpaceRoute(mid = target.mid)
            )
            is WebLinkTarget.ToLive -> openLive(
                LiveRoute(roomId = target.roomId)
            )
            is WebLinkTarget.External,
            is WebLinkTarget.Stay -> Unit
        }
        onAppLinkConsumed()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            modifier = Modifier
                .fillMaxSize()
                .padding(roundSafePadding),
            navController = rootNavController,
            startDestination = MAIN_ROUTE,
            enterTransition = { transitions.enter(this) },
            exitTransition = { transitions.exit(this) },
            popEnterTransition = { transitions.popEnter(this) },
            popExitTransition = { transitions.popExit(this) }
        ) {
            composable(MAIN_ROUTE) {
                MainTabsScaffold(
                    currentTab = currentTab,
                    themeMode = themeConfig.themeMode,
                    onTabChange = { currentTab = it },
                    onNavigateToSearch = { rootNavController.navigateToSearch() },
                    onNavigateToSearchWithDefaultWord = { defaultWord ->
                        rootNavController.navigateToSearch(defaultWord)
                    },
                    onNavigateToSettings = { rootNavController.navigate(SETTINGS_ROUTE) },
                    onNavigateToAccount = { rootNavController.navigate(ACCOUNT_ROUTE) },
                    onNavigateToLogin = openLogin,
                    onNavigateFromUser = { dest ->
                        when (dest) {
                            UserDest.History -> rootNavController.navigateToHistory()
                            UserDest.Favorite -> rootNavController.navigateToFavorite()
                            UserDest.WatchLater -> rootNavController.navigateToWatchLater()
                        }
                    },
                    onNavigateToDownload = { rootNavController.navigateToDownload() },
                    onNavigateToVideo = openVideo,
                    onNavigateToSpace = rootNavController::navigateToSpace,
                    onNavigateToLive = openLive,
                    onNavigateToArticle = openArticle,
                    onNavigateToDynamicDetail = rootNavController::navigateToDynamicDetail,
                    onNavigateToListenDetail = openListenDetail,
                    onNavigateToMsgFeed = { rootNavController.navigateToMsgFeed() },
                    onNavigateToReceivedLikes = { rootNavController.navigateToReceivedLikes() },
                    onNavigateToNewFollowers = { rootNavController.navigateToNewFollowers() },
                    onNavigateToImConversation = openConversation
                )
            }

            videoScreen(
                videoViewModel = videoViewModel,
                playbackHostViewModel = playbackHostViewModel,
                onBack = {
                    if (rootNavController.popBackStack()) {
                        dismissPlaybackHost()
                    }
                },
                onGoHome = goHomeFromVideo,
                onOpenSpace = rootNavController::navigateToSpace,
                onSearchTag = { tag -> rootNavController.navigateToSearch(keyword = tag) },
                onOpenDownloadCache = rootNavController::navigateToDownload,
                onStartDownload = downloadViewModel::enqueueDownload,
                onOpenAudioOnly = openAudioOnlyDetail,
            )

            loginScreen(
                onLoginSuccess = completeLogin,
                onBack = { rootNavController.popBackStack() },
                onSwitchToSms = {
                    switchLoginMethod(LOGIN_ROUTE, SMS_LOGIN_ROUTE)
                }
            )

            smsLoginScreen(
                onLoginSuccess = completeLogin,
                onBack = { rootNavController.popBackStack() },
                onSwitchToQr = {
                    switchLoginMethod(SMS_LOGIN_ROUTE, LOGIN_ROUTE)
                }
            )

            accountScreen(
                onBack = { rootNavController.popBackStack() },
                onAddAccount = { rootNavController.navigate(SMS_LOGIN_ROUTE) },
                onSwitched = { rootNavController.popBackStack() }
            )

            settingsScreen(rootNavController)
            searchScreen(
                onBack = { rootNavController.popBackStack() },
                onOpenSpace = rootNavController::navigateToSpace,
                onOpenVideo = openVideo,
                onOpenLive = openLive,
                onOpenArticle = openArticle
            )
            historyScreen(
                onBack = { rootNavController.popBackStack() },
                onSearch = { tab -> rootNavController.navigateToHistorySearch(tab) },
                onOpenHistoryTarget = openHistoryTarget,
                onLogin = openLogin
            )
            historySearchScreen(
                onBack = { rootNavController.popBackStack() },
                onOpenHistoryTarget = openHistoryTarget
            )
            watchLaterScreen(
                onBack = { rootNavController.popBackStack() },
                onOpenVideo = openVideo,
                onPlayAll = { tab, asc, page ->
                    videoViewModel.playWatchLater(tab, asc, page)?.let { target ->
                        playbackHostViewModel.hide()
                        rootNavController.navigateToVideo(target, expandWatchLater = true)
                    }
                },
                onLogin = openLogin
            )
            favoriteScreen(
                onBack = { rootNavController.popBackStack() },
                onOpenContent = { target ->
                    when (target) {
                        is FavoriteContentTarget.Video -> openVideo(target.target)
                        is FavoriteContentTarget.DynamicDetail -> {
                            rootNavController.navigateToDynamicDetail(target.opusId)
                        }
                    }
                },
                onOpenFolder = { folder ->
                    rootNavController.navigateToFavoriteFolder(folder)
                },
                onLogin = openLogin
            )
            composable(HOME_INTEREST_ROUTE) {
                InterestScreen(
                    onBack = { rootNavController.popBackStack() },
                    onLogin = openLogin
                )
            }
            spaceScreen(
                onBack = { rootNavController.popBackStack() },
                onOpenVideo = openVideo,
                onOpenDynamic = { opusId ->
                    rootNavController.navigateToDynamicDetail(opusId)
                },
                onOpenLive = openLive,
                onOpenIm = { mid, name, avatar ->
                    openConversation(
                        ImSessionItem(
                            key = "space:$mid",
                            talkerId = mid,
                            sessionType = 1,
                            name = name,
                            avatar = avatar
                        )
                    )
                },
                onOpenRelation = { vmid, initialTab ->
                    rootNavController.navigateToSpaceRelation(vmid, initialTab)
                }
            )
            spaceRelationScreen(
                onBack = { rootNavController.popBackStack() },
                onOpenSpace = rootNavController::navigateToSpace
            )
            downloadScreen(
                navController = rootNavController,
                onBack = { rootNavController.popBackStack() },
                viewModel = downloadViewModel,
                closePlaybackHost = closeVideoHost
            )

            dynamicDetailScreen(
                onBack = { rootNavController.popBackStack() },
                onOpenSpace = { route ->
                    rootNavController.popBackStack()
                    rootNavController.navigateToSpace(route)
                }
            )

            listenDetailScreen(
                onBack = { rootNavController.popBackStack() }
            )
            audioOnlyDetailScreen(
                onBack = { rootNavController.popBackStack() }
            )

            imConversationScreen(
                onBack = { rootNavController.popBackStack() },
                onOpenSpace = rootNavController::navigateToSpace,
                onOpenVideo = openVideo
            )

            imReceivedLikesScreen(
                onBack = { rootNavController.popBackStack() },
                onOpenSpace = rootNavController::navigateToSpace,
                onOpenVideoDetail = openVideo,
                onOpenDynamicDetail = rootNavController::navigateToDynamicDetail,
                onOpenLiveDetail = openLive
            )

            imNewFollowersScreen(
                onBack = { rootNavController.popBackStack() },
                onOpenSpace = rootNavController::navigateToSpace
            )

            imMsgFeedScreen(
                onBack = { rootNavController.popBackStack() },
                onOpenSpace = rootNavController::navigateToSpace,
                onOpenVideoDetail = openVideo,
                onOpenDynamicDetail = rootNavController::navigateToDynamicDetail,
                onOpenLiveDetail = openLive
            )
        }

        PlaybackHost(
            mode = hostMode,
            playbackHostViewModel = playbackHostViewModel,
            onExpand = {
                when (val target = playbackHostViewModel.currentTarget.value) {
                    is StreamPlaybackTarget.Video -> openVideo(target.target)
                    is StreamPlaybackTarget.Live -> playbackHostViewModel.expand()
                    null -> Unit
                }
            },
            onTogglePlay = playbackHostViewModel::togglePlayPause,
            onClose = {
                when (playbackHostViewModel.currentTarget.value) {
                    is StreamPlaybackTarget.Video -> closeVideoHost()
                    is StreamPlaybackTarget.Live -> playbackHostViewModel.close()
                    null -> Unit
                }
            },
            onDismissExpanded = dismissPlaybackHost,
            liveViewModel = liveViewModel
        )
        AudioPlaybackOverlay(
            navController = rootNavController,
            backgroundAudioPlaybackEnabled = navigationViewModel.backgroundAudioPlaybackEnabled,
            hostMode = hostMode,
            modifier = Modifier.padding(roundSafePadding)
        )
    }
}

@Composable
private fun AudioPlaybackOverlay(
    navController: NavHostController,
    backgroundAudioPlaybackEnabled: Flow<Boolean>,
    hostMode: PlaybackHostMode,
    modifier: Modifier = Modifier
) {
    if (hostMode == PlaybackHostMode.Expanded) return
    val enabled by backgroundAudioPlaybackEnabled.collectAsStateWithLifecycle(initialValue = false)
    if (!enabled) return
    val currentEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentEntry?.destination?.route
    if (currentRoute?.startsWith("$LISTEN_DETAIL_ROUTE/") == true ||
        currentRoute?.startsWith("$AUDIO_ONLY_DETAIL_ROUTE/") == true
    ) return
    AudioPlaybackHost(
        viewModel = hiltViewModel(),
        modifier = modifier,
        onOpenDetails = { metadata ->
            val target = ListenPlaybackTarget.from(metadata)
            if (target != null) {
                navController.navigateToListenDetail(
                    target.oid, target.itemType, target.subId, target.title, target.author, target.cover
                )
            } else {
                navController.navigateToAudioOnlyDetail(
                    metadata.title?.toString().orEmpty(),
                    metadata.artist?.toString().orEmpty(),
                    metadata.artworkUri?.toString().orEmpty()
                )
            }
        }
    )
}

@Composable
private fun MainTabsScaffold(
    currentTab: TopLevelRoute,
    themeMode: ThemeMode,
    onTabChange: (TopLevelRoute) -> Unit,
    onNavigateToSearch: () -> Unit,
    onNavigateToSearchWithDefaultWord: (SearchDefaultWord?) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToLogin: () -> Unit,
    onNavigateFromUser: (UserDest) -> Unit,
    onNavigateToDownload: () -> Unit,
    onNavigateToVideo: (VideoTarget) -> Unit,
    onNavigateToSpace: (SpaceRoute) -> Unit,
    onNavigateToLive: (LiveRoute) -> Unit,
    onNavigateToArticle: (String, Int) -> Unit,
    onNavigateToDynamicDetail: (String) -> Unit,
    onNavigateToListenDetail: (Long, Int, Long, String, String, String) -> Unit,
    onNavigateToMsgFeed: () -> Unit,
    onNavigateToReceivedLikes: () -> Unit,
    onNavigateToNewFollowers: () -> Unit,
    onNavigateToImConversation: (ImSessionItem) -> Unit
) {
    val saveableStateHolder = rememberSaveableStateHolder()
    var homeRefreshRequest by remember { mutableIntStateOf(0) }
    var dynamicRefreshRequest by remember { mutableIntStateOf(0) }
    var messageRefreshRequest by remember { mutableIntStateOf(0) }
    val messageUnreadViewModel: MessageUnreadViewModel = hiltViewModel()
    val dynamicUnreadViewModel: DynamicUnreadViewModel = hiltViewModel()
    val selectTab: (TopLevelRoute) -> Unit = { tab ->
        if (tab == TopLevelRoute.MESSAGE) {
            messageUnreadViewModel.dismissBadge()
        }
        if (tab != currentTab) {
            when (currentTab) {
                TopLevelRoute.HOME -> homeRefreshRequest = 0
                TopLevelRoute.DYNAMIC -> dynamicRefreshRequest = 0
                TopLevelRoute.MESSAGE -> messageRefreshRequest = 0
                TopLevelRoute.PROFILE -> Unit
            }
            onTabChange(tab)
        } else {
            when (tab) {
                TopLevelRoute.HOME -> homeRefreshRequest++
                TopLevelRoute.DYNAMIC -> dynamicRefreshRequest++
                TopLevelRoute.MESSAGE -> messageRefreshRequest++
                TopLevelRoute.PROFILE -> Unit
            }
        }
    }
    val userViewModel: UserViewModel = hiltViewModel()
    val userState by userViewModel.uiState.collectAsStateWithLifecycle()
    val messageUnreadBadge = messageUnreadViewModel.badge.collectAsStateWithLifecycle()
    val dynamicUnreadBadge = dynamicUnreadViewModel.badge.collectAsStateWithLifecycle()
    val unreadBadges = remember(dynamicUnreadBadge, messageUnreadBadge) {
        TopLevelUnreadBadges(dynamic = dynamicUnreadBadge, message = messageUnreadBadge)
    }
    LifecycleStartEffect(messageUnreadViewModel) {
        messageUnreadViewModel.setActive(true)
        onStopOrDispose { messageUnreadViewModel.setActive(false) }
    }
    val isDynamicSelected = currentTab == TopLevelRoute.DYNAMIC
    LifecycleStartEffect(dynamicUnreadViewModel, isDynamicSelected) {
        dynamicUnreadViewModel.setActive(!isDynamicSelected)
        if (isDynamicSelected) dynamicUnreadViewModel.dismissBadge()
        onStopOrDispose { dynamicUnreadViewModel.setActive(false) }
    }
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val tappableInsets = WindowInsets.tappableElement
    val hasTappableNavigationBar = tappableInsets.getBottom(density) > 0 ||
        tappableInsets.getLeft(density, layoutDirection) > 0 ||
        tappableInsets.getRight(density, layoutDirection) > 0
    val navigationBarPadding = if (hasTappableNavigationBar) {
        WindowInsets.navigationBars
    } else {
        WindowInsets(0)
    }
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val fixBottomBar by settingsViewModel.fixBottomBar.collectAsStateWithLifecycle()
    val useBottomMenu by settingsViewModel.useBottomMenu.collectAsStateWithLifecycle()
    val navVisibilityController = rememberTopLevelNavVisibilityController(fixBottomBar)
    // Keep the measured portrait menu height available when returning from landscape.
    var topLevelNavSpace by remember(useBottomMenu) { mutableStateOf(0.dp) }
    // A rotation changes the layout immediately; only menu visibility changes should animate.
    val bottomContentPadding = key(isLandscape) {
        animateDpAsState(
            targetValue = if (!isLandscape && useBottomMenu && !navVisibilityController.hidden) {
                topLevelNavSpace
            } else {
                0.dp
            },
            animationSpec = tween(durationMillis = topLevelNavAnimationDurationMillis),
            label = "bottom menu content padding"
        )
    }
    // Read the animation in layout, without recomposing the entire tab scaffold each frame.
    val contentPadding = remember(bottomContentPadding) {
        object : PaddingValues {
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
            override fun calculateTopPadding() = 0.dp
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
            override fun calculateBottomPadding() = bottomContentPadding.value
        }
    }

    val tabContent: @Composable () -> Unit = {
        TopLevelRoute.entries.forEach { tab ->
            if (currentTab == tab) {
                saveableStateHolder.SaveableStateProvider(tab.route) {
                    when (tab) {
                        TopLevelRoute.HOME -> HomeScreen(
                            onNavigateToSearch = onNavigateToSearch,
                            onNavigateToSearchWithDefaultWord = onNavigateToSearchWithDefaultWord,
                            onNavigateToProfile = { selectTab(TopLevelRoute.PROFILE) },
                            profileAvatar = userState.user?.avatar,
                            showTopActions = !isLandscape,
                            onOpenVideo = onNavigateToVideo,
                            onOpenLive = onNavigateToLive,
                            onOpenDynamic = onNavigateToDynamicDetail,
                            onOpenArticle = onNavigateToArticle,
                            onOpenListenItem = onNavigateToListenDetail,
                            refreshRequest = homeRefreshRequest
                        )
                        TopLevelRoute.DYNAMIC -> DynamicScreen(
                            onOpenVideo = onNavigateToVideo,
                            onOpenSpace = onNavigateToSpace,
                            onOpenLive = onNavigateToLive,
                            onOpenDynamic = onNavigateToDynamicDetail,
                            onLogin = onNavigateToLogin,
                            refreshRequest = dynamicRefreshRequest
                        )
                        TopLevelRoute.MESSAGE -> ImScreen(
                            onOpenConversation = onNavigateToImConversation,
                            onLogin = onNavigateToLogin,
                            onOpenMsgFeed = onNavigateToMsgFeed,
                            onOpenReceivedLikes = onNavigateToReceivedLikes,
                            onOpenNewFollowers = onNavigateToNewFollowers,
                            refreshRequest = messageRefreshRequest
                        )
                        TopLevelRoute.PROFILE -> UserScreen(
                            onNavigateToAccount = onNavigateToAccount,
                            onNavigateToSettings = onNavigateToSettings,
                            onNavigate = onNavigateFromUser,
                            onNavigateToDownload = onNavigateToDownload,
                            themeMode = themeMode,
                            onThemeModeChange = settingsViewModel::updateThemeMode,
                            onOpenSpace = onNavigateToSpace
                        )
                    }
                }
            }
        }
    }

    // Keep tab content at the same composition location so rotation preserves its state and effects.
    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(
                navigationBarPadding.only(
                    WindowInsetsSides.Bottom + if (isLandscape) {
                        WindowInsetsSides.End
                    } else {
                        WindowInsetsSides.Horizontal
                    }
                )
            )
            .then(if (isLandscape) Modifier else Modifier.nestedScroll(navVisibilityController.connection))
    ) {
        if (isLandscape) {
            TopLevelSideNavigation(
                currentTab = currentTab,
                unreadBadges = unreadBadges,
                profileAvatar = userState.user?.avatar,
                onTabChange = selectTab,
                onNavigateToSearch = onNavigateToSearch
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            CompositionLocalProvider(
                LocalTopLevelNavSpace provides if (!isLandscape && !useBottomMenu) topLevelNavSpace else 0.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                        .consumeWindowInsets(contentPadding)
                        .clipToBounds()
                ) {
                    tabContent()
                }
            }
            if (!isLandscape) {
                if (useBottomMenu) {
                    TopLevelBottomNavigation(
                        modifier = Modifier.align(Alignment.BottomCenter).zIndex(1f),
                        currentTab = currentTab,
                        unreadBadges = unreadBadges,
                        hidden = navVisibilityController.hidden,
                        onTabChange = selectTab,
                        onHeightChanged = { topLevelNavSpace = it }
                    )
                } else {
                    TopLevelFloatingNavigation(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .zIndex(1f),
                        currentTab = currentTab,
                        unreadBadges = unreadBadges,
                        visibilityController = navVisibilityController,
                        onTabChange = selectTab,
                        onNavigateToSearch = onNavigateToSearch,
                        onHeightChanged = { topLevelNavSpace = it }
                    )
                }
            }
        }
    }
}

@Composable
private fun TopLevelSideNavigation(
    currentTab: TopLevelRoute,
    unreadBadges: TopLevelUnreadBadges,
    profileAvatar: String?,
    onTabChange: (TopLevelRoute) -> Unit,
    onNavigateToSearch: () -> Unit
) {
    val layoutDirection = LocalLayoutDirection.current
    val startSafeInset = WindowInsets.safeDrawing
        .asPaddingValues()
        .calculateStartPadding(layoutDirection)
    val menuScrollState = rememberScrollState()
    val menuCanScroll by remember(menuScrollState) {
        derivedStateOf { menuScrollState.maxValue > 0 }
    }
    Surface(
        modifier = Modifier
            .widthIn(min = 100.dp + startSafeInset)
            .width(IntrinsicSize.Max)
            .fillMaxHeight(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Start + WindowInsetsSides.Top
                    )
                )
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconButton(onClick = { onTabChange(TopLevelRoute.PROFILE) }) {
                AvatarImage(
                    url = profileAvatar,
                    contentDescription = TopLevelRoute.PROFILE.label,
                    modifier = Modifier.size(36.dp)
                )
            }
            IconButton(onClick = onNavigateToSearch) {
                Icon(
                    imageVector = MaterialSymbols.OutlinedFilled.Search,
                    contentDescription = "搜索",
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(
                        state = menuScrollState,
                        overscrollEffect = null,
                        enabled = menuCanScroll
                    )
                    .selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
            ) {
                TopLevelRoute.entries.forEach { tab ->
                    TopLevelSideNavigationItem(
                        tab = tab,
                        selected = currentTab == tab,
                        unreadBadges = unreadBadges,
                        onClick = { onTabChange(tab) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TopLevelSideNavigationItem(
    tab: TopLevelRoute,
    selected: Boolean,
    unreadBadges: TopLevelUnreadBadges,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val contentColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
    val indicatorAlpha = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(durationMillis = topLevelNavAnimationDurationMillis),
        label = "side menu selection"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(MaterialTheme.shapes.large)
            .drawBehind {
                drawRect(color = colors.secondaryContainer, alpha = indicatorAlpha.value)
            }
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TopLevelNavigationIcon(
            tab = tab,
            selected = selected,
            unreadBadges = unreadBadges,
            modifier = Modifier.size(24.dp),
            contentDescription = null,
            tint = contentColor
        )
        Text(
            text = tab.label,
            color = contentColor,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TopLevelFloatingNavigation(
    modifier: Modifier = Modifier,
    currentTab: TopLevelRoute,
    unreadBadges: TopLevelUnreadBadges,
    visibilityController: TopLevelNavVisibilityController,
    onTabChange: (TopLevelRoute) -> Unit,
    onNavigateToSearch: () -> Unit,
    onHeightChanged: (Dp) -> Unit = {}
) {
    val useWideLayout = LocalConfiguration.current.screenWidthDp >= 600
    val containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.95f)
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    val containerBorder = remember(borderColor) { BorderStroke(1.dp, borderColor) }
    val density = LocalDensity.current
    var hiddenDistancePx by remember { mutableFloatStateOf(0f) }
    val animatedOffsetPx by animateFloatAsState(
        targetValue = if (visibilityController.hidden) hiddenDistancePx else 0f,
        animationSpec = tween(durationMillis = topLevelNavAnimationDurationMillis),
        label = "top level nav offset"
    )
    val animatedModifier = modifier
        .onSizeChanged { size ->
            hiddenDistancePx = size.height.toFloat()
            onHeightChanged(with(density) { size.height.toDp() })
        }
        .graphicsLayer {
            translationY = animatedOffsetPx
        }
        .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
        .padding(bottom = topLevelNavEdgePadding)

    Row(
        modifier = if (useWideLayout) {
            animatedModifier.fillMaxWidth(2f / 3f)
        } else {
            animatedModifier.widthIn(max = 312.dp)
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.weight(1f),
            shape = CircleShape,
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            border = containerBorder
        ) {
            Row(
                modifier = Modifier
                    .selectableGroup()
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TopLevelRoute.entries.forEach { tab ->
                    TopLevelFloatingNavigationItem(
                        tab = tab,
                        selected = currentTab == tab,
                        unreadBadges = unreadBadges,
                        onClick = { onTabChange(tab) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(topLevelNavGap))
        Surface(
            onClick = onNavigateToSearch,
            modifier = Modifier.size(68.dp),
            shape = CircleShape,
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            border = containerBorder
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = MaterialSymbols.OutlinedFilled.Search,
                    contentDescription = null
                )
                Text(
                    text = "搜索",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TopLevelFloatingNavigationItem(
    tab: TopLevelRoute,
    selected: Boolean,
    unreadBadges: TopLevelUnreadBadges,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedColor = MaterialTheme.colorScheme.primary
    val unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val selectionProgress = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(durationMillis = floatingNavSelectionDurationMillis),
        label = "floating nav selection"
    )
    // Read the animation in drawing for the background, vector icon and label.
    val contentColor = remember(selectionProgress, unselectedColor, selectedColor) {
        val interpolatedColor = derivedStateOf {
            lerp(unselectedColor, selectedColor, selectionProgress.value)
        }
        ColorProducer { interpolatedColor.value }
    }
    Column(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(CircleShape)
            .drawBehind {
                val progress = selectionProgress.value
                if (progress > 0f) {
                    // Keep the early frames narrow and make the thin background visible.
                    val widthProgress = progress * progress
                    val indicatorWidth = size.width * widthProgress
                    val cornerRadius = minOf(indicatorWidth, size.height) / 2f
                    drawRoundRect(
                        color = selectedColor.copy(alpha = 0.12f * sqrt(progress)),
                        topLeft = Offset((size.width - indicatorWidth) / 2f, 0f),
                        size = Size(indicatorWidth, size.height),
                        cornerRadius = CornerRadius(cornerRadius)
                    )
                }
            }
            .selectable(
                selected = selected,
                interactionSource = null,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        TopLevelNavigationIcon(
            tab = tab,
            selected = selected,
            unreadBadges = unreadBadges,
            contentDescription = null,
            animatedTint = contentColor
        )
        BasicText(
            text = tab.label,
            color = contentColor,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Stable
private class TopLevelNavVisibilityController(
    thresholdPx: Float,
    initialHidden: Boolean = false,
    private val fixBottomBar: Boolean = false
) {
    private val triggerThresholdPx = thresholdPx
    private var accumulatedScroll = 0f

    var hidden by mutableStateOf(initialHidden)
        private set

    val connection = object : NestedScrollConnection {
        @Suppress("SameReturnValue")
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (fixBottomBar) return Offset.Zero
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            if (available.y == 0f) return Offset.Zero
            if (kotlin.math.abs(available.y) < kotlin.math.abs(available.x)) return Offset.Zero
            updateVisibility(available.y)
            return Offset.Zero
        }
    }

    private fun updateVisibility(deltaY: Float) {
        if (deltaY == 0f) return
        if ((deltaY < 0f && accumulatedScroll > 0f) || (deltaY > 0f && accumulatedScroll < 0f)) {
            accumulatedScroll = 0f
        }
        accumulatedScroll += deltaY
        when {
            accumulatedScroll <= -triggerThresholdPx -> {
                if (!hidden) {
                    hidden = true
                }
                accumulatedScroll = 0f
            }
            accumulatedScroll >= triggerThresholdPx -> {
                if (hidden) {
                    hidden = false
                }
                accumulatedScroll = 0f
            }
        }
    }
}

@Composable
private fun rememberTopLevelNavVisibilityController(
    fixBottomBar: Boolean = false
): TopLevelNavVisibilityController {
    val thresholdPx = with(LocalDensity.current) { topLevelNavScrollThreshold.toPx() }
    return remember(thresholdPx, fixBottomBar) {
        TopLevelNavVisibilityController(thresholdPx = thresholdPx, fixBottomBar = fixBottomBar)
    }
}
