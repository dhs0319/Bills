package com.dhs0319.bills

import android.content.Context
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.settings.AppSettings
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.core.auth.CacheManager
import com.dhs0319.bills.core.feed.FeedRepository
import com.dhs0319.bills.core.playback.StreamPlaybackSession
import com.dhs0319.bills.core.playback.VideoPlaybackController
import com.dhs0319.bills.infra.coldstart.ColdStartClient
import com.dhs0319.bills.infra.grpc.GaiaReporter
import com.dhs0319.bills.infra.crypto.BuvidFetcher
import com.dhs0319.bills.infra.crypto.GuestIdGenerator
import com.dhs0319.bills.infra.crypto.TicketGenerator
import com.dhs0319.bills.infra.network.dns.BiliDns
import com.dhs0319.bills.infra.player.PlayerEngine
import com.dhs0319.bills.playback.PlaybackService
import com.dhs0319.bills.playback.BackgroundAudioPlayback
import com.dhs0319.bills.playback.allowsBackgroundPlayback
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppInitializer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val coldStartClient: ColdStartClient,
    private val ticketGenerator: TicketGenerator,
    private val feedRepository: FeedRepository,
    private val buvidFetcher: BuvidFetcher,
    private val guestIdGenerator: GuestIdGenerator,
    private val biliDns: BiliDns,
    private val okHttpClient: OkHttpClient,
    private val gaiaReporter: GaiaReporter,
    private val appSettings: AppSettings,
    private val cacheManager: CacheManager,
    private val playbackSession: StreamPlaybackSession,
    private val videoPlaybackController: VideoPlaybackController,
    private val playerEngine: PlayerEngine
) {
    companion object {
        private const val TAG = "AppInitializer"
    }

    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var initialized = false

    fun initialize() {
        observePlaybackService()

        initScope.launch {
            val useSystemDns = appSettings.useSystemDns.first()
            biliDns.start(useSystemDns) {
                if (!initialized) return@start
                initScope.launch {
                    cacheManager.clearColdStartCache()
                    coldStartClient.getColdStartData()
                }
            }
            feedRepository.prefetchInitialFeed(initScope)
            warmupImageConnections()
            launch {
                runCatching {
                    playbackSession.prepare()
                }.onSuccess {
                    Logger.d(TAG) { "Player warmup done" }
                }.onFailure { error ->
                    Logger.w(TAG) { "Player warmup failed: ${error.message}" }
                }
            }
            launch {
                try {
                    Logger.d(TAG) { "开始初始化应用..." }

                    appSettings.themeConfig.first()
                    appSettings.updateNeedTrial(false)

                    val ticket = ticketGenerator.getOrRefresh()
                    Logger.d(TAG) { "Ticket 初始化完成: ${if (ticket.isEmpty()) "空" else "已缓存"}" }

                    val remoteBuvid = buvidFetcher.fetchAndUpdate()
                    Logger.d(TAG) { "远程 buvid: ${remoteBuvid ?: "获取失败，使用本地 buvid"}" }

                    val coldStartData = coldStartClient.getColdStartData()
                    Logger.d(TAG) { "冷启动数据获取完成: IP=${coldStartData.ipInfo?.addr}" }

                    val guestId = guestIdGenerator.getOrGenerateGuestId(ticket)
                    Logger.d(TAG) { "GuestId 初始化完成: $guestId" }

                    if (cacheManager.sessionId.isEmpty()) {
                        val sessionId = cacheManager.generateSessionId()
                        cacheManager.saveSession(guestId, sessionId, "")
                        Logger.d(TAG) { "SessionId 初始化完成: $sessionId" }
                    }

                    if (!appSettings.blockGaia.first()) {
                        gaiaReporter.reportIfNeeded()
                    } else {
                        Logger.d(TAG) { "Gaia 上报已被用户禁用，跳过" }
                    }
                    initialized = true
                    Logger.d(TAG) { "应用初始化完成" }
                } catch (e: Exception) {
                    Logger.e(TAG, e) { "应用初始化失败" }
                }
            }
        }
    }

    // 预建 TCP+TLS 连接到图片 CDN，避免首批图片等待握手
    private fun warmupImageConnections() {
        val hosts = listOf("i0.hdslb.com", "i1.hdslb.com", "i2.hdslb.com")
        initScope.launch {
            hosts.map { host ->
                async {
                    val req = Request.Builder()
                        .url("https://$host")
                        .head()
                        .build()
                    runCatching { okHttpClient.newCall(req).execute().close() }
                    Logger.d(TAG) { "连接预热完成: $host" }
                }
            }.forEach { it.await() }
        }
    }

    private fun observePlaybackService() {
        initScope.launch(Dispatchers.Main.immediate) {
            val audioPlayback = BackgroundAudioPlayback()
            var serviceStarted = false
            combine(
                playerEngine.currentSource,
                appSettings.state.map { it.playback }.distinctUntilChanged { old, new ->
                    old.backgroundPlayback == new.backgroundPlayback &&
                        old.backgroundAudioPlayback == new.backgroundAudioPlayback
                },
                ProcessLifecycleOwner.get().lifecycle.currentStateFlow
                    .map { it.isAtLeast(Lifecycle.State.STARTED) }.distinctUntilChanged(),
                playerEngine.playbackState.distinctUntilChanged { old, new ->
                    old.playWhenReady == new.playWhenReady &&
                        (old.playbackState == PlaybackState.Ended) == (new.playbackState == PlaybackState.Ended) &&
                        (old.errorMessage == null) == (new.errorMessage == null)
                }
            ) { source, prefs, isForeground, _ ->
                Triple(source, prefs, isForeground)
            }
                .collect { (source, prefs, isForeground) ->
                    val shouldStart = source.allowsBackgroundPlayback(prefs)
                    if (serviceStarted != shouldStart) {
                        val intent = Intent(context, PlaybackService::class.java)
                        if (shouldStart) context.startService(intent) else context.stopService(intent)
                        serviceStarted = shouldStart
                    }
                    val state = playerEngine.playbackState.value
                    val timerExpired = playbackSession.sessionState.value.isAudioOnly &&
                        videoPlaybackController.sleepTimerState.value.hasExpired
                    when (audioPlayback.update(
                        source = source,
                        playWhenReady = state.playWhenReady,
                        enabled = prefs.backgroundAudioPlayback,
                        isForeground = isForeground,
                        canResume = !timerExpired && state.playbackState != PlaybackState.Ended && state.errorMessage == null
                    )) {
                        true -> playerEngine.play()
                        false -> playerEngine.pause()
                        null -> Unit
                    }
                }
        }
    }
}
