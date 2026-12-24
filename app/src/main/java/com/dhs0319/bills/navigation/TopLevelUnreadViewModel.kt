package com.dhs0319.bills.navigation

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.dynamic.DynamicRepository
import com.dhs0319.bills.core.im.ImRepository
import com.dhs0319.bills.core.im.UNREAD_REFRESH_INTERVAL_MILLIS
import com.dhs0319.bills.core.im.collectUnreadRefreshes
import com.dhs0319.bills.core.model.ImUnreadBadge
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@HiltViewModel
class TopLevelUnreadViewModel @Inject constructor(
    private val authRepo: AuthRepository,
    private val dynamicRepo: DynamicRepository,
    private val imRepo: ImRepository
) : ViewModel() {
    private val dynamic = TopLevelBadge()
    private val message = TopLevelBadge()
    val dynamicBadge = dynamic.badge
    val messageBadge = message.badge

    init {
        viewModelScope.launch {
            authRepo.currentMidFlow.collectLatest { mid ->
                dynamic.reset()
                message.reset()
                if (mid <= 0L) return@collectLatest

                coroutineScope {
                    launch { observeDynamic(mid) }
                    message.active.collectLatest polling@{ visible ->
                        if (!visible) return@polling
                        imRepo.unreadVersion.collectUnreadRefreshes {
                            message.refresh(mid, "消息", imRepo::fetchTotalUnread)
                        }
                    }
                }
            }
        }
    }

    private suspend fun observeDynamic(mid: Long) {
        // 短时间切换页面时沿用上次动态请求的冷却时间。
        var nextRefreshAt = 0L
        dynamic.active.collectLatest { visible ->
            if (!visible) return@collectLatest
            delay(nextRefreshAt - SystemClock.elapsedRealtime())
            while (dynamic.active.value && authRepo.currentMidFlow.value == mid) {
                nextRefreshAt = SystemClock.elapsedRealtime() + 10_000L
                dynamic.refresh(mid, "动态", dynamicRepo::fetchUnreadBadge)
                delay(UNREAD_REFRESH_INTERVAL_MILLIS)
            }
        }
    }

    fun setMessageActive(visible: Boolean) {
        message.active.value = visible
    }

    fun setDynamicActive(visible: Boolean, selected: Boolean = false) {
        dynamic.active.value = visible && !selected
        if (selected && dynamicBadge.value != ImUnreadBadge.None) dynamic.dismiss()
    }

    fun dismissMessage() = message.dismiss()

    private suspend fun TopLevelBadge.refresh(
        mid: Long,
        label: String,
        fetch: suspend () -> ImUnreadBadge
    ) {
        try {
            val version = dismissalVersion
            val unread = fetch()
            if (active.value && authRepo.currentMidFlow.value == mid) {
                update(unread, version)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Logger.e("TopLevelUnreadViewModel", error) { "刷新${label}未读数失败" }
        }
    }
}

internal class TopLevelBadge {
    val active = MutableStateFlow(false)
    private val current = MutableStateFlow<ImUnreadBadge>(ImUnreadBadge.None)
    val badge = current.asStateFlow()
    private var latest: ImUnreadBadge? = null
    private var dismissed = false
    var dismissalVersion = 0L
        private set

    fun reset() {
        latest = null
        dismissed = false
        current.value = ImUnreadBadge.None
    }

    fun dismiss() {
        dismissalVersion++
        dismissed = true
        current.value = ImUnreadBadge.None
    }

    fun update(unread: ImUnreadBadge, requestVersion: Long) {
        val previous = latest
        val increased = when {
            previous == null -> false
            previous is ImUnreadBadge.Count && unread is ImUnreadBadge.Count -> unread.count > previous.count
            else -> unread != previous
        }
        // 点击前发出的请求只更新比较基准，不能让刚消除的角标重新出现。
        if (unread == ImUnreadBadge.None || (requestVersion == dismissalVersion && increased)) {
            dismissed = false
        }
        latest = unread
        current.value = if (dismissed) ImUnreadBadge.None else unread
    }
}
