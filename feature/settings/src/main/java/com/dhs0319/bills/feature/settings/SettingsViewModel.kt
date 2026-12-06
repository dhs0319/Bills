package com.dhs0319.bills.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.settings.AppSettings
import com.dhs0319.bills.core.designsystem.theme.AnimationSpeed
import com.dhs0319.bills.core.designsystem.theme.CornerStyle
import com.dhs0319.bills.core.designsystem.theme.FrameRateMode
import com.dhs0319.bills.core.designsystem.theme.ThemeConfig
import com.dhs0319.bills.core.designsystem.theme.ThemeMode
import com.dhs0319.bills.core.designsystem.theme.TransitionStyle
import com.dhs0319.bills.core.model.PlayerSettingsState
import com.dhs0319.bills.core.model.DanmakuCanvasMode
import androidx.compose.ui.graphics.Color
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val appSettings: AppSettings,
    private val authRepo: AuthRepository
) : ViewModel() {

    val hdFeedAvailable = MutableStateFlow(false)

    val themeConfig = appSettings.themeConfig.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        ThemeConfig()
    )

    val hdFeed = appSettings.hdFeed.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )

    val personalizedRcmd = appSettings.personalizedRcmd.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        true
    )

    val lessonsMode = appSettings.lessonsMode.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )

    val teenagersMode = appSettings.teenagersMode.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )

    val teenagersAge = appSettings.teenagersAge.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        16
    )

    val enableHdrAnd8k = appSettings.enableHdrAnd8k.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )

    val defaultVideoQuality = appSettings.defaultVideoQuality.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        64
    )

    val defaultAudioQuality = appSettings.defaultAudioQuality.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        0
    )

    val forceHost = appSettings.forceHost.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        0
    )

    val needTrial = appSettings.needTrial.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )

    val preferredCodec = appSettings.preferredCodec.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        2
    )

    val enableWebPlayback = appSettings.enableWebPlayback.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )

    val playerSettings = appSettings.state.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        PlayerSettingsState()
    )

    val useSystemDns = appSettings.useSystemDns.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )

    val fixBottomBar = appSettings.fixBottomBar.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        true
    )

    val useBottomMenu = appSettings.useBottomMenu.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            appSettings.updateThemeMode(mode)
        }
    }

    fun updateSeedColor(color: Color) {
        viewModelScope.launch {
            appSettings.updateSeedColor(color)
        }
    }

    fun updateUseDynamicColor(use: Boolean) {
        viewModelScope.launch {
            appSettings.updateUseDynamicColor(use)
        }
    }

    fun updateFontScale(scale: Float) {
        viewModelScope.launch {
            appSettings.updateFontScale(scale)
        }
    }

    fun updateUiScale(scale: Float) {
        viewModelScope.launch {
            appSettings.updateUiScale(scale)
        }
    }

    fun updateRoundScreenSafePaddingScale(scale: Float) {
        viewModelScope.launch {
            appSettings.updateRoundScreenSafePaddingScale(scale)
        }
    }

    fun updatePullRefreshDistance(distanceDp: Float) {
        viewModelScope.launch {
            appSettings.updatePullRefreshDistance(distanceDp)
        }
    }

    fun updateAnimationSpeed(speed: AnimationSpeed) {
        viewModelScope.launch {
            appSettings.updateAnimationSpeed(speed)
        }
    }

    fun updateTransitionStyle(style: TransitionStyle) {
        viewModelScope.launch {
            appSettings.updateTransitionStyle(style)
        }
    }

    fun updateFrameRateMode(mode: FrameRateMode) {
        viewModelScope.launch {
            appSettings.updateFrameRateMode(mode)
        }
    }

    fun updateCornerStyle(style: CornerStyle) {
        viewModelScope.launch {
            appSettings.updateCornerStyle(style)
        }
    }

    fun updateHdFeed(enabled: Boolean) {
        viewModelScope.launch {
            refreshHdFeedAvailable()
            if (enabled && !hdFeedAvailable.value) {
                appSettings.updateHdFeed(false)
            } else {
                appSettings.updateHdFeed(enabled)
            }
        }
    }

    fun updatePersonalizedRcmd(enabled: Boolean) {
        viewModelScope.launch {
            appSettings.updatePersonalizedRcmd(enabled)
        }
    }

    fun updateLessonsMode(enabled: Boolean) {
        viewModelScope.launch {
            appSettings.updateLessonsMode(enabled)
        }
    }

    fun updateTeenagersMode(enabled: Boolean) {
        viewModelScope.launch {
            appSettings.updateTeenagersMode(enabled)
        }
    }

    fun updateTeenagersAge(age: Int) {
        viewModelScope.launch {
            appSettings.updateTeenagersAge(age)
        }
    }

    fun updateEnableHdrAnd8k(enabled: Boolean) {
        viewModelScope.launch {
            appSettings.updateEnableHdrAnd8k(enabled)
        }
    }

    fun updateDefaultVideoQuality(quality: Int) {
        viewModelScope.launch {
            appSettings.updateDefaultVideoQuality(quality)
        }
    }

    fun updateDefaultAudioQuality(quality: Int) {
        viewModelScope.launch {
            appSettings.updateDefaultAudioQuality(quality)
        }
    }

    fun updateForceHost(value: Int) {
        viewModelScope.launch {
            appSettings.updateForceHost(value)
        }
    }

    fun updateNeedTrial(enabled: Boolean) {
        viewModelScope.launch {
            appSettings.updateNeedTrial(enabled)
        }
    }

    fun updatePreferredCodec(codec: Int) {
        viewModelScope.launch {
            appSettings.updatePreferredCodec(codec)
        }
    }

    fun updateEnableWebPlayback(enabled: Boolean) {
        viewModelScope.launch {
            appSettings.updateEnableWebPlayback(enabled)
        }
    }

    fun updateAutoPlay(enabled: Boolean) {
        viewModelScope.launch { appSettings.setAutoPlay(enabled) }
    }

    fun updateAutoPlayNextPart(enabled: Boolean) {
        viewModelScope.launch { appSettings.setAutoPlayNextPart(enabled) }
    }

    fun updateBackgroundPlayback(enabled: Boolean) {
        viewModelScope.launch { appSettings.setBackgroundPlayback(enabled) }
    }

    fun updateBackgroundAudioPlayback(enabled: Boolean) {
        viewModelScope.launch { appSettings.setBackgroundAudioPlayback(enabled) }
    }

    fun updateInAppMiniPlayer(enabled: Boolean) {
        viewModelScope.launch { appSettings.setInAppMiniPlayer(enabled) }
    }

    fun updateReportPlayback(enabled: Boolean) {
        viewModelScope.launch { appSettings.setReportPlayback(enabled) }
    }

    fun updatePlayerOverlayShowTime(enabled: Boolean) {
        viewModelScope.launch { appSettings.setPlayerOverlayShowTime(enabled) }
    }

    fun updatePlayerOverlayShowNetworkSpeed(enabled: Boolean) {
        viewModelScope.launch { appSettings.setPlayerOverlayShowNetworkSpeed(enabled) }
    }

    fun updatePlayerOverlayShowBattery(enabled: Boolean) {
        viewModelScope.launch { appSettings.setPlayerOverlayShowBattery(enabled) }
    }

    fun updatePreferSoftwareDecode(enabled: Boolean) {
        viewModelScope.launch { appSettings.setPreferSoftwareDecode(enabled) }
    }

    fun updateDanmakuCanvasMode(mode: DanmakuCanvasMode) {
        viewModelScope.launch { appSettings.setDanmakuCanvasMode(mode) }
    }

    fun updateDecoderFallback(enabled: Boolean) {
        viewModelScope.launch { appSettings.setDecoderFallback(enabled) }
    }

    fun updateAutoRotateFullscreen(enabled: Boolean) {
        viewModelScope.launch { appSettings.setAutoRotateFullscreen(enabled) }
    }

    fun updateLongPressSpeedEnabled(enabled: Boolean) {
        viewModelScope.launch { appSettings.setLongPressSpeedEnabled(enabled) }
    }

    fun updateBrightnessGestureEnabled(enabled: Boolean) {
        viewModelScope.launch { appSettings.setBrightnessGestureEnabled(enabled) }
    }

    fun updateVolumeGestureEnabled(enabled: Boolean) {
        viewModelScope.launch { appSettings.setVolumeGestureEnabled(enabled) }
    }

    fun updateGestureSpeed(speed: Float) {
        viewModelScope.launch { appSettings.setGestureSpeed(speed) }
    }

    fun updateDoubleTapPlayPause(enabled: Boolean) {
        viewModelScope.launch { appSettings.setDoubleTapPlayPause(enabled) }
    }

    fun updateDoubleTapSeek(enabled: Boolean) {
        viewModelScope.launch { appSettings.setDoubleTapSeek(enabled) }
    }

    fun updateDoubleTapSeekSeconds(seconds: Int) {
        viewModelScope.launch { appSettings.setDoubleTapSeekSeconds(seconds) }
    }

    fun updateUseSystemDns(enabled: Boolean) {
        viewModelScope.launch {
            appSettings.updateUseSystemDns(enabled)
        }
    }

    fun updateFixBottomBar(enabled: Boolean) {
        viewModelScope.launch {
            appSettings.updateFixBottomBar(enabled)
        }
    }

    fun updateUseBottomMenu(enabled: Boolean) {
        viewModelScope.launch {
            appSettings.updateUseBottomMenu(enabled)
        }
    }

    fun refreshHdFeedAvailable() {
        val available = authRepo.hasHdAccessKeyForCurrent()
        hdFeedAvailable.value = available
        if (!available) {
            viewModelScope.launch {
                appSettings.updateHdFeed(false)
            }
        }
    }

    fun resetAllSettings() {
        viewModelScope.launch {
            appSettings.resetAllSettings()
        }
    }
}
