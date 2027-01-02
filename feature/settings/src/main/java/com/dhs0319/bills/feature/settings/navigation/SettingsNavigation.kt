package com.dhs0319.bills.feature.settings.navigation

import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.dhs0319.bills.core.navigation.billsPage
import com.dhs0319.bills.feature.settings.SettingsScreen
import com.dhs0319.bills.feature.settings.about.AboutScreen
import com.dhs0319.bills.feature.settings.appearance.AppearanceSettingsScreen
import com.dhs0319.bills.feature.settings.audioVideo.AudioVideoSettingsScreen
import com.dhs0319.bills.feature.settings.danmaku.DanmakuSettingsScreen
import com.dhs0319.bills.feature.settings.errorlog.ErrorLogScreen
import com.dhs0319.bills.feature.settings.feed.FeedSettingsScreen
import com.dhs0319.bills.feature.settings.interaction.InteractionSettingsScreen
import com.dhs0319.bills.feature.settings.other.OtherSettingsScreen
import com.dhs0319.bills.feature.settings.other.SponsorBlockScreen
import com.dhs0319.bills.feature.settings.performance.PerformanceSettingsScreen
import com.dhs0319.bills.feature.settings.privacy.PrivacySettingsScreen

const val SETTINGS_ROUTE = "settings"
const val APPEARANCE_ROUTE = "settings/appearance"
const val PERFORMANCE_ROUTE = "settings/performance"
const val OTHER_SETTINGS_ROUTE = "settings/other"
const val SPONSOR_BLOCK_ROUTE = "settings/other/sponsor_block"
const val PRIVACY_ROUTE = "settings/privacy"
const val FEED_SETTINGS_ROUTE = "settings/feed"
const val AUDIO_VIDEO_ROUTE = "settings/audio_video"
const val DANMAKU_SETTINGS_ROUTE = "settings/danmaku"
const val INTERACTION_ROUTE = "settings/interaction"
const val ERROR_LOG_ROUTE = "settings/error_log"
const val ABOUT_ROUTE = "settings/about"
const val HOME_INTEREST_ROUTE = "home/interest"

fun NavGraphBuilder.settingsScreen(
    navController: NavHostController
) {
    billsPage(SETTINGS_ROUTE) {
        SettingsScreen(
            onBack = { navController.popBackStack() },
            onNavigateToAppearance = { navController.navigate(APPEARANCE_ROUTE) },
            onNavigateToPerformance = { navController.navigate(PERFORMANCE_ROUTE) },
            onNavigateToOther = { navController.navigate(OTHER_SETTINGS_ROUTE) },
            onNavigateToSponsorBlock = { navController.navigate(SPONSOR_BLOCK_ROUTE) },
            onNavigateToFeed = { navController.navigate(FEED_SETTINGS_ROUTE) },
            onNavigateToAudioVideo = { navController.navigate(AUDIO_VIDEO_ROUTE) },
            onNavigateToDanmaku = { navController.navigate(DANMAKU_SETTINGS_ROUTE) },
            onNavigateToInteraction = { navController.navigate(INTERACTION_ROUTE) },
            onNavigateToPrivacy = { navController.navigate(PRIVACY_ROUTE) },
            onNavigateToAbout = { navController.navigate(ABOUT_ROUTE) }
        )
    }

    billsPage(APPEARANCE_ROUTE) {
        AppearanceSettingsScreen(onBack = { navController.popBackStack() })
    }

    billsPage(PERFORMANCE_ROUTE) {
        PerformanceSettingsScreen(onBack = { navController.popBackStack() })
    }

    billsPage(OTHER_SETTINGS_ROUTE) {
        OtherSettingsScreen(
            onBack = { navController.popBackStack() },
            onNavigateToSponsorBlock = { navController.navigate(SPONSOR_BLOCK_ROUTE) }
        )
    }

    billsPage(SPONSOR_BLOCK_ROUTE) {
        SponsorBlockScreen(onBack = { navController.popBackStack() })
    }

    billsPage(AUDIO_VIDEO_ROUTE) {
        AudioVideoSettingsScreen(onBack = { navController.popBackStack() })
    }

    billsPage(DANMAKU_SETTINGS_ROUTE) {
        DanmakuSettingsScreen(onBack = { navController.popBackStack() })
    }

    billsPage(INTERACTION_ROUTE) {
        InteractionSettingsScreen(onBack = { navController.popBackStack() })
    }

    billsPage(PRIVACY_ROUTE) {
        PrivacySettingsScreen(onBack = { navController.popBackStack() })
    }

    billsPage(FEED_SETTINGS_ROUTE) {
        FeedSettingsScreen(
            onBack = { navController.popBackStack() },
            onNavigateToInterest = { navController.navigate(HOME_INTEREST_ROUTE) }
        )
    }

    billsPage(ERROR_LOG_ROUTE) {
        ErrorLogScreen(onBack = { navController.popBackStack() })
    }

    billsPage(ABOUT_ROUTE) {
        val context = LocalContext.current
        val versionName = remember(context) {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
        }
        AboutScreen(
            onBack = { navController.popBackStack() },
            onNavigateToErrorLog = { navController.navigate(ERROR_LOG_ROUTE) },
            versionName = versionName
        )
    }
}
