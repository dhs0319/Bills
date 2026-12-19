package com.dhs0319.bills.core.settings

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.dhs0319.bills.core.designsystem.theme.AnimationSpeed
import com.dhs0319.bills.core.designsystem.theme.DEFAULT_PULL_REFRESH_DISTANCE_DP
import com.dhs0319.bills.core.designsystem.theme.FrameRateMode
import com.dhs0319.bills.core.designsystem.theme.ThemeConfig
import com.dhs0319.bills.core.designsystem.theme.ThemeMode
import com.dhs0319.bills.core.designsystem.theme.TransitionStyle
import com.dhs0319.bills.core.model.DanmakuConfig
import com.dhs0319.bills.core.model.DanmakuCanvasMode
import com.dhs0319.bills.core.model.PlayerBufferProfile
import com.dhs0319.bills.core.model.PlayerBufferSettings
import com.dhs0319.bills.core.model.PlayerInteractionPrefs
import com.dhs0319.bills.core.model.PlayerOverlayPrefs
import com.dhs0319.bills.core.model.PlayerPlaybackPrefs
import com.dhs0319.bills.core.model.PlayerSettingsState
import com.dhs0319.bills.core.model.VideoCdnMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class FeedRequestSettings(
    val hdFeed: Boolean,
    val personalizedRcmd: Boolean,
    val lessonsMode: Boolean,
    val teenagersMode: Boolean,
    val teenagersAge: Int
)

@Singleton
class AppSettings @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val defaultThemeConfig = ThemeConfig()
    private val defaultPlayerSettings = PlayerSettingsState()
    private val defaultBufferSettings = defaultPlayerSettings.buffer
    private val defaultPlaybackPrefs = defaultPlayerSettings.playback
    private val defaultInteractionPrefs = defaultPlayerSettings.interaction
    private val defaultOverlayPrefs = defaultPlayerSettings.overlay
    private val defaultDanmakuConfig = defaultPlayerSettings.danmaku

    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val seedColorKey = intPreferencesKey("seed_color")
    private val useDynamicColorKey = booleanPreferencesKey("use_dynamic_color")
    private val fontScaleKey = floatPreferencesKey("font_scale")
    private val uiScaleKey = floatPreferencesKey("ui_scale")
    private val roundScreenSafePaddingScaleKey = floatPreferencesKey("round_screen_safe_padding_scale")
    private val pullRefreshDistanceKey = floatPreferencesKey("pull_refresh_distance")
    private val animationSpeedKey = stringPreferencesKey("animation_speed")
    private val transitionStyleKey = stringPreferencesKey("transition_style")
    private val frameRateModeKey = stringPreferencesKey("frame_rate_mode")
    private val hdFeedKey = booleanPreferencesKey("hd_feed")
    private val personalizedRcmdKey = booleanPreferencesKey("personalized_rcmd")
    private val lessonsModeKey = booleanPreferencesKey("lessons_mode")
    private val teenagersModeKey = booleanPreferencesKey("teenagers_mode")
    private val teenagersAgeKey = intPreferencesKey("teenagers_age")
    private val autoCheckUpdateKey = booleanPreferencesKey("auto_check_update")
    private val lastAutoUpdateCheckAtKey = longPreferencesKey("last_auto_update_check_at")
    private val useSystemDnsKey = booleanPreferencesKey("use_system_dns")
    private val fixBottomBarKey = booleanPreferencesKey("fix_bottom_bar")
    private val useBottomMenuKey = booleanPreferencesKey("use_bottom_menu")

    val themeConfig: Flow<ThemeConfig> = context.appSettingsDataStore.data.map { prefs ->
        ThemeConfig(
            themeMode = prefs[themeModeKey]?.let { ThemeMode.valueOf(it) }
                ?: defaultThemeConfig.themeMode,
            seedColor = Color(prefs[seedColorKey] ?: defaultThemeConfig.seedColor.toArgb()),
            useDynamicColor = prefs[useDynamicColorKey] ?: defaultThemeConfig.useDynamicColor,
            fontScale = prefs[fontScaleKey] ?: defaultThemeConfig.fontScale,
            uiScale = prefs[uiScaleKey] ?: defaultThemeConfig.uiScale,
            roundScreenSafePaddingScale = prefs[roundScreenSafePaddingScaleKey]
                ?: defaultThemeConfig.roundScreenSafePaddingScale,
            pullRefreshDistanceDp = prefs[pullRefreshDistanceKey]
                ?: defaultThemeConfig.pullRefreshDistanceDp,
            animationSpeed = prefs[animationSpeedKey]?.let { AnimationSpeed.valueOf(it) }
                ?: defaultThemeConfig.animationSpeed,
            transitionStyle = prefs[transitionStyleKey].toTransitionStyleOrDefault(),
            preferredFrameRate = prefs[frameRateModeKey]?.let { FrameRateMode.valueOf(it) }
                ?: defaultThemeConfig.preferredFrameRate
        )
    }.distinctUntilChanged()

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.appSettingsDataStore.edit { it[themeModeKey] = mode.name }
    }

    suspend fun updateSeedColor(color: Color) {
        context.appSettingsDataStore.edit { it[seedColorKey] = color.toArgb() }
    }

    suspend fun updateUseDynamicColor(use: Boolean) {
        context.appSettingsDataStore.edit { it[useDynamicColorKey] = use }
    }

    suspend fun updateFontScale(scale: Float) {
        context.appSettingsDataStore.edit { it[fontScaleKey] = scale }
    }

    suspend fun updateUiScale(scale: Float) {
        context.appSettingsDataStore.edit { it[uiScaleKey] = scale }
    }

    suspend fun updateRoundScreenSafePaddingScale(scale: Float) {
        context.appSettingsDataStore.edit { it[roundScreenSafePaddingScaleKey] = scale }
    }

    suspend fun updatePullRefreshDistance(distanceDp: Float) {
        context.appSettingsDataStore.edit { it[pullRefreshDistanceKey] = distanceDp }
    }

    suspend fun updateAnimationSpeed(speed: AnimationSpeed) {
        context.appSettingsDataStore.edit { it[animationSpeedKey] = speed.name }
    }

    suspend fun updateTransitionStyle(style: TransitionStyle) {
        context.appSettingsDataStore.edit { it[transitionStyleKey] = style.name }
    }

    suspend fun updateFrameRateMode(mode: FrameRateMode) {
        context.appSettingsDataStore.edit { it[frameRateModeKey] = mode.name }
    }

    val hdFeed: Flow<Boolean> = context.appSettingsDataStore.data.map { it[hdFeedKey] ?: false }

    val personalizedRcmd: Flow<Boolean> = context.appSettingsDataStore.data.map { it[personalizedRcmdKey] ?: true }

    val lessonsMode: Flow<Boolean> = context.appSettingsDataStore.data.map { it[lessonsModeKey] ?: false }

    val teenagersMode: Flow<Boolean> = context.appSettingsDataStore.data.map { it[teenagersModeKey] ?: false }

    val teenagersAge: Flow<Int> = context.appSettingsDataStore.data.map {
        (it[teenagersAgeKey] ?: DEFAULT_TEENAGERS_AGE).coerceIn(MIN_TEENAGERS_AGE, MAX_TEENAGERS_AGE)
    }

    val feedRequestSettings: Flow<FeedRequestSettings> = context.appSettingsDataStore.data.map { prefs ->
        FeedRequestSettings(
            hdFeed = prefs[hdFeedKey] ?: false,
            personalizedRcmd = prefs[personalizedRcmdKey] ?: true,
            lessonsMode = prefs[lessonsModeKey] ?: false,
            teenagersMode = prefs[teenagersModeKey] ?: false,
            teenagersAge = (prefs[teenagersAgeKey] ?: DEFAULT_TEENAGERS_AGE)
                .coerceIn(MIN_TEENAGERS_AGE, MAX_TEENAGERS_AGE)
        )
    }

    val autoCheckUpdate: Flow<Boolean> = context.appSettingsDataStore.data.map { it[autoCheckUpdateKey] ?: true }
    val useSystemDns: Flow<Boolean> = context.appSettingsDataStore.data.map { it[useSystemDnsKey] ?: false }
    val fixBottomBar: Flow<Boolean> = context.appSettingsDataStore.data.map { it[fixBottomBarKey] ?: true }
    val useBottomMenu: Flow<Boolean> = context.appSettingsDataStore.data.map {
        it[useBottomMenuKey] ?: false
    }.distinctUntilChanged()

    private val interestDoneKey = booleanPreferencesKey("interest_done")
    val interestDone: Flow<Boolean> = context.appSettingsDataStore.data.map { it[interestDoneKey] ?: false }

    suspend fun updateHdFeed(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[hdFeedKey] = enabled }
    }

    suspend fun updatePersonalizedRcmd(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[personalizedRcmdKey] = enabled }
    }

    suspend fun updateLessonsMode(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[lessonsModeKey] = enabled }
    }

    suspend fun updateTeenagersMode(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[teenagersModeKey] = enabled }
    }

    suspend fun updateTeenagersAge(age: Int) {
        context.appSettingsDataStore.edit { it[teenagersAgeKey] = age.coerceIn(MIN_TEENAGERS_AGE, MAX_TEENAGERS_AGE) }
    }

    suspend fun updateAutoCheckEnabled(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[autoCheckUpdateKey] = enabled }
    }

    suspend fun tryBeginAutomaticUpdateCheck(nowMillis: Long = System.currentTimeMillis()): Boolean {
        var shouldCheck = false
        context.appSettingsDataStore.edit { preferences ->
            val lastCheckAt = preferences[lastAutoUpdateCheckAtKey] ?: 0L
            val elapsed = nowMillis - lastCheckAt
            if (lastCheckAt == 0L || elapsed < 0L || elapsed >= AUTO_UPDATE_CHECK_INTERVAL_MS) {
                preferences[lastAutoUpdateCheckAtKey] = nowMillis
                shouldCheck = true
            }
        }
        return shouldCheck
    }

    suspend fun updateUseSystemDns(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[useSystemDnsKey] = enabled }
    }

    suspend fun updateFixBottomBar(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[fixBottomBarKey] = enabled }
    }

    suspend fun updateUseBottomMenu(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[useBottomMenuKey] = enabled }
    }

    suspend fun markInterestDone() {
        context.appSettingsDataStore.edit { it[interestDoneKey] = true }
    }

    private val blockGaiaKey = booleanPreferencesKey("block_gaia")
    val blockGaia: Flow<Boolean> = context.appSettingsDataStore.data.map { it[blockGaiaKey] ?: false }

    suspend fun updateBlockGaia(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[blockGaiaKey] = enabled }
    }

    private val enableHdrAnd8kKey = booleanPreferencesKey("enable_hdr_8k")
    private val defaultVideoQualityKey = intPreferencesKey("default_video_quality")
    private val defaultAudioQualityKey = intPreferencesKey("default_audio_quality")
    private val forceHostKey = intPreferencesKey("force_host")
    private val needTrialKey = booleanPreferencesKey("need_trial")
    private val preferredCodecKey = intPreferencesKey("preferred_codec_qn")
    private val enableWebPlaybackKey = booleanPreferencesKey("enable_web_playback")
    private val playerBufferProfileKey = intPreferencesKey("player_buffer_profile")
    private val preferSoftDecKey = booleanPreferencesKey("prefer_soft_dec")
    private val decFallbackKey = booleanPreferencesKey("dec_fallback")
    private val autoPlayKey = booleanPreferencesKey("auto_play")
    private val autoPlayNextPartKey = booleanPreferencesKey("auto_play_next_part")
    private val bgPlayKey = booleanPreferencesKey("bg_play")
    private val bgAudioPlayKey = booleanPreferencesKey("bg_audio_play")
    private val inAppMiniPlayerKey = booleanPreferencesKey("in_app_mini_player")
    private val autoRotateFullscreenKey = booleanPreferencesKey("auto_rotate_fullscreen")
    private val gestureSpeedKey = floatPreferencesKey("gesture_speed")
    private val longPressSpeedEnabledKey = booleanPreferencesKey("long_press_speed_enabled")
    private val brightnessGestureEnabledKey = booleanPreferencesKey("brightness_gesture_enabled")
    private val volumeGestureEnabledKey = booleanPreferencesKey("volume_gesture_enabled")
    private val doubleTapPlayPauseKey = booleanPreferencesKey("double_tap_play_pause")
    private val doubleTapSeekKey = booleanPreferencesKey("double_tap_seek")
    private val doubleTapSeekSecondsKey = intPreferencesKey("double_tap_seek_seconds")
    private val videoCdnModeKey = stringPreferencesKey("video_cdn_mode")
    private val reportPlaybackKey = booleanPreferencesKey("report_playback")
    private val playerOverlayShowTimeKey = booleanPreferencesKey("player_overlay_show_time")
    private val playerOverlayShowNetworkSpeedKey = booleanPreferencesKey("player_overlay_show_network_speed")
    private val playerOverlayShowBatteryKey = booleanPreferencesKey("player_overlay_show_battery")
    private val danmakuEnabledKey = booleanPreferencesKey("danmaku_enabled")
    private val danmakuCanvasModeKey = stringPreferencesKey("danmaku_canvas_mode")
    private val legacyDanmakuCanvasModeKey = stringPreferencesKey("danmaku_canvas_mode_experiment")
    private val danmakuAreaPercentKey = intPreferencesKey("danmaku_area_percent")
    private val danmakuOpacityKey = floatPreferencesKey("danmaku_opacity")
    private val danmakuTextScaleKey = floatPreferencesKey("danmaku_text_scale")
    private val danmakuFontWeightKey = intPreferencesKey("danmaku_font_weight")
    private val danmakuSpeedKey = floatPreferencesKey("danmaku_speed")
    private val danmakuDensityKey = intPreferencesKey("danmaku_density")
    private val danmakuWeightFilterLevelKey = intPreferencesKey("danmaku_weight_filter_level")
    private val danmakuMergeDuplicatesKey = booleanPreferencesKey("danmaku_merge_duplicates")
    private val danmakuShowTopKey = booleanPreferencesKey("danmaku_show_top")
    private val danmakuShowBottomKey = booleanPreferencesKey("danmaku_show_bottom")
    private val danmakuShowScrollRlKey = booleanPreferencesKey("danmaku_show_scroll_rl")

    val enableHdrAnd8k: Flow<Boolean> = context.appSettingsDataStore.data.map { it[enableHdrAnd8kKey] ?: false }
    private val Preferences.videoQuality get() = this[defaultVideoQualityKey] ?: 64
    private val Preferences.audioQuality get() = this[defaultAudioQualityKey] ?: 0
    val defaultVideoQuality: Flow<Int> = context.appSettingsDataStore.data.map { it.videoQuality }
    val defaultAudioQuality: Flow<Int> = context.appSettingsDataStore.data.map { it.audioQuality }
    val defaultStreamQualities = context.appSettingsDataStore.data.map { it.videoQuality to it.audioQuality }
    val forceHost: Flow<Int> = context.appSettingsDataStore.data.map { it[forceHostKey] ?: 0 }
    val needTrial: Flow<Boolean> = context.appSettingsDataStore.data.map { it[needTrialKey] ?: false }
    val preferredCodec: Flow<Int> = context.appSettingsDataStore.data.map { it[preferredCodecKey] ?: 2 }
    val enableWebPlayback: Flow<Boolean> = context.appSettingsDataStore.data.map { it[enableWebPlaybackKey] ?: false }
    val playbackApiSettings: Flow<PlaybackApiSettings> = context.appSettingsDataStore.data.map { prefs ->
        PlaybackApiSettings(
            enableHdrAnd8k = prefs[enableHdrAnd8kKey] ?: false,
            needTrial = prefs[needTrialKey] ?: false,
            preferredCodec = prefs[preferredCodecKey] ?: 2,
            forceHost = prefs[forceHostKey] ?: 0,
            enableWebPlayback = prefs[enableWebPlaybackKey] ?: false
        )
    }
    private val Preferences.autoPlay get() = this[autoPlayKey] ?: defaultPlaybackPrefs.autoPlay
    private val Preferences.autoPlayNextPart get() = this[autoPlayNextPartKey] ?: defaultPlaybackPrefs.autoPlayNextPart
    private val Preferences.backgroundAudio get() = this[bgAudioPlayKey] ?: defaultPlaybackPrefs.backgroundAudioPlayback
    private val Preferences.reportPlayback get() = this[reportPlaybackKey] ?: defaultPlaybackPrefs.reportPlayback
    private val Preferences.cdnMode
        get() = this[videoCdnModeKey]?.let(VideoCdnMode::valueOf) ?: defaultPlaybackPrefs.videoCdnMode

    private fun Preferences.playbackPrefs() = PlayerPlaybackPrefs(
        autoPlay = autoPlay,
        autoPlayNextPart = autoPlayNextPart,
        backgroundPlayback = this[bgPlayKey] ?: defaultPlaybackPrefs.backgroundPlayback,
        backgroundAudioPlayback = backgroundAudio,
        inAppMiniPlayer = this[inAppMiniPlayerKey] ?: defaultPlaybackPrefs.inAppMiniPlayer,
        reportPlayback = reportPlayback,
        preferSoftwareDecode = this[preferSoftDecKey] ?: defaultPlaybackPrefs.preferSoftwareDecode,
        decoderFallback = this[decFallbackKey] ?: defaultPlaybackPrefs.decoderFallback,
        autoRotateFullscreen = this[autoRotateFullscreenKey] ?: defaultPlaybackPrefs.autoRotateFullscreen,
        gestureSpeed = (this[gestureSpeedKey] ?: defaultPlaybackPrefs.gestureSpeed).coerceIn(0.25f, 3f),
        videoCdnMode = cdnMode
    )

    private fun <T> playbackSetting(read: (Preferences) -> T): Flow<T> =
        context.appSettingsDataStore.data.map { read(it) }.distinctUntilChanged()

    val autoPlay = playbackSetting { it.autoPlay }
    val autoPlayNextPart = playbackSetting { it.autoPlayNextPart }
    val backgroundAudioPlayback = playbackSetting { it.backgroundAudio }
    val reportPlayback = playbackSetting { it.reportPlayback }
    val videoCdnMode = playbackSetting { it.cdnMode }
    val playbackPrefs = playbackSetting { it.playbackPrefs() }

    // 播放偏好和外观 推荐等设置一样都属于持久偏好，不在这里做会话态缓存
    val state: Flow<PlayerSettingsState> = context.appSettingsDataStore.data.map { prefs ->
        PlayerSettingsState(
            buffer = PlayerBufferSettings(
                profile = prefs[playerBufferProfileKey]
                    .toPlayerBufferProfile(defaultBufferSettings.profile)
            ),
            playback = prefs.playbackPrefs(),
            interaction = PlayerInteractionPrefs(
                longPressSpeedEnabled = prefs[longPressSpeedEnabledKey]
                    ?: defaultInteractionPrefs.longPressSpeedEnabled,
                brightnessGestureEnabled = prefs[brightnessGestureEnabledKey]
                    ?: defaultInteractionPrefs.brightnessGestureEnabled,
                volumeGestureEnabled = prefs[volumeGestureEnabledKey]
                    ?: defaultInteractionPrefs.volumeGestureEnabled,
                doubleTapPlayPause = prefs[doubleTapPlayPauseKey]
                    ?: defaultInteractionPrefs.doubleTapPlayPause,
                doubleTapSeek = prefs[doubleTapSeekKey] ?: defaultInteractionPrefs.doubleTapSeek,
                doubleTapSeekSeconds = (prefs[doubleTapSeekSecondsKey]
                    ?: defaultInteractionPrefs.doubleTapSeekSeconds).coerceIn(
                    PlayerInteractionPrefs.MIN_SEEK_SECONDS,
                    PlayerInteractionPrefs.MAX_SEEK_SECONDS
                )
            ),
            overlay = PlayerOverlayPrefs(
                showTime = prefs[playerOverlayShowTimeKey] ?: defaultOverlayPrefs.showTime,
                showNetworkSpeed = prefs[playerOverlayShowNetworkSpeedKey]
                    ?: defaultOverlayPrefs.showNetworkSpeed,
                showBattery = prefs[playerOverlayShowBatteryKey] ?: defaultOverlayPrefs.showBattery
            ),
            danmakuCanvasMode = DanmakuCanvasMode.fromStoredValue(
                prefs[danmakuCanvasModeKey] ?: prefs[legacyDanmakuCanvasModeKey]
            ).supportedOn(android.os.Build.VERSION.SDK_INT),
            danmaku = DanmakuConfig(
                enabled = prefs[danmakuEnabledKey] ?: defaultDanmakuConfig.enabled,
                areaPercent = prefs[danmakuAreaPercentKey] ?: defaultDanmakuConfig.areaPercent,
                opacity = prefs[danmakuOpacityKey] ?: defaultDanmakuConfig.opacity,
                textScale = prefs[danmakuTextScaleKey] ?: defaultDanmakuConfig.textScale,
                fontWeight = (
                    prefs[danmakuFontWeightKey] ?: defaultDanmakuConfig.fontWeight
                ).coerceIn(300, 700),
                speed = prefs[danmakuSpeedKey] ?: defaultDanmakuConfig.speed,
                densityLevel = prefs[danmakuDensityKey] ?: defaultDanmakuConfig.densityLevel,
                weightFilterLevel = (
                    prefs[danmakuWeightFilterLevelKey] ?: defaultDanmakuConfig.weightFilterLevel
                ).coerceIn(0, 10),
                mergeDuplicates = prefs[danmakuMergeDuplicatesKey]
                    ?: defaultDanmakuConfig.mergeDuplicates,
                showTop = prefs[danmakuShowTopKey] ?: defaultDanmakuConfig.showTop,
                showBottom = prefs[danmakuShowBottomKey] ?: defaultDanmakuConfig.showBottom,
                showScrollRl = prefs[danmakuShowScrollRlKey] ?: defaultDanmakuConfig.showScrollRl
            )
        )
    }.distinctUntilChanged()

    suspend fun updateEnableHdrAnd8k(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[enableHdrAnd8kKey] = enabled }
    }

    suspend fun updateDefaultVideoQuality(quality: Int) {
        context.appSettingsDataStore.edit { it[defaultVideoQualityKey] = quality }
    }

    suspend fun updateDefaultAudioQuality(quality: Int) {
        context.appSettingsDataStore.edit { it[defaultAudioQualityKey] = quality }
    }

    suspend fun updateForceHost(value: Int) {
        context.appSettingsDataStore.edit { it[forceHostKey] = value }
    }

    suspend fun updateNeedTrial(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[needTrialKey] = enabled }
    }

    suspend fun updatePreferredCodec(codec: Int) {
        context.appSettingsDataStore.edit { it[preferredCodecKey] = codec }
    }

    suspend fun updateEnableWebPlayback(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[enableWebPlaybackKey] = enabled }
    }

    suspend fun setBufferProfile(profile: PlayerBufferProfile) {
        context.appSettingsDataStore.edit { it[playerBufferProfileKey] = profile.ordinal }
    }

    suspend fun setAutoPlay(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[autoPlayKey] = enabled }
    }

    suspend fun setAutoPlayNextPart(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[autoPlayNextPartKey] = enabled }
    }

    suspend fun setBackgroundPlayback(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[bgPlayKey] = enabled }
    }

    suspend fun setBackgroundAudioPlayback(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[bgAudioPlayKey] = enabled }
    }

    suspend fun setInAppMiniPlayer(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[inAppMiniPlayerKey] = enabled }
    }

    suspend fun setReportPlayback(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[reportPlaybackKey] = enabled }
    }

    suspend fun setPlayerOverlayShowTime(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[playerOverlayShowTimeKey] = enabled }
    }

    suspend fun setPlayerOverlayShowNetworkSpeed(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[playerOverlayShowNetworkSpeedKey] = enabled }
    }

    suspend fun setPlayerOverlayShowBattery(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[playerOverlayShowBatteryKey] = enabled }
    }

    suspend fun setPreferSoftwareDecode(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[preferSoftDecKey] = enabled }
    }

    suspend fun setDecoderFallback(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[decFallbackKey] = enabled }
    }

    suspend fun setAutoRotateFullscreen(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[autoRotateFullscreenKey] = enabled }
    }

    suspend fun setGestureSpeed(speed: Float) {
        context.appSettingsDataStore.edit { it[gestureSpeedKey] = speed.coerceIn(0.25f, 3f) }
    }

    suspend fun setLongPressSpeedEnabled(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[longPressSpeedEnabledKey] = enabled }
    }

    suspend fun setBrightnessGestureEnabled(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[brightnessGestureEnabledKey] = enabled }
    }

    suspend fun setVolumeGestureEnabled(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[volumeGestureEnabledKey] = enabled }
    }

    suspend fun setDoubleTapPlayPause(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[doubleTapPlayPauseKey] = enabled }
    }

    suspend fun setDoubleTapSeek(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[doubleTapSeekKey] = enabled }
    }

    suspend fun setDoubleTapSeekSeconds(seconds: Int) {
        context.appSettingsDataStore.edit {
            it[doubleTapSeekSecondsKey] = seconds.coerceIn(
                PlayerInteractionPrefs.MIN_SEEK_SECONDS,
                PlayerInteractionPrefs.MAX_SEEK_SECONDS
            )
        }
    }

    suspend fun setVideoCdnMode(mode: VideoCdnMode) {
        context.appSettingsDataStore.edit { it[videoCdnModeKey] = mode.name }
    }

    suspend fun setDanmakuCanvasMode(mode: DanmakuCanvasMode) {
        context.appSettingsDataStore.edit {
            it[danmakuCanvasModeKey] = mode.supportedOn(android.os.Build.VERSION.SDK_INT).name
            it.remove(legacyDanmakuCanvasModeKey)
        }
    }

    suspend fun setDanmaku(config: DanmakuConfig) {
        context.appSettingsDataStore.edit {
            it[danmakuEnabledKey] = config.enabled
            it[danmakuAreaPercentKey] = config.areaPercent.coerceIn(25, 100)
            it[danmakuOpacityKey] = config.opacity.coerceIn(0.1f, 1f)
            it[danmakuTextScaleKey] = config.textScale.coerceIn(0.5f, 2f)
            it[danmakuFontWeightKey] = config.fontWeight.coerceIn(300, 700)
            it[danmakuSpeedKey] = config.speed.coerceIn(0.5f, 2f)
            it[danmakuDensityKey] = config.densityLevel.coerceIn(0, 2)
            it[danmakuWeightFilterLevelKey] = config.weightFilterLevel.coerceIn(0, 10)
            it[danmakuMergeDuplicatesKey] = config.mergeDuplicates
            it[danmakuShowTopKey] = config.showTop
            it[danmakuShowBottomKey] = config.showBottom
            it[danmakuShowScrollRlKey] = config.showScrollRl
        }
    }

    suspend fun resetAllSettings() {
        context.appSettingsDataStore.edit {
            val interestDone = it[interestDoneKey] ?: false
            it.clear()
            if (interestDone) {
                it[interestDoneKey] = true
            }
        }
    }

    private companion object {
        const val AUTO_UPDATE_CHECK_INTERVAL_MS = 24 * 60 * 60 * 1000L
        const val DEFAULT_TEENAGERS_AGE = 16
        const val MIN_TEENAGERS_AGE = 1
        const val MAX_TEENAGERS_AGE = 17
    }

    private fun Int?.toPlayerBufferProfile(defaultProfile: PlayerBufferProfile): PlayerBufferProfile {
        return PlayerBufferProfile.entries.getOrElse(this ?: defaultProfile.ordinal) {
            defaultProfile
        }
    }

    private fun String?.toTransitionStyleOrDefault(): TransitionStyle {
        val value = this ?: return defaultThemeConfig.transitionStyle
        return runCatching { TransitionStyle.valueOf(value) }
            .getOrDefault(defaultThemeConfig.transitionStyle)
    }
}
