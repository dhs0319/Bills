package com.dhs0319.bills.feature.home

import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.model.FeedDislikeContext
import com.dhs0319.bills.core.model.FeedItem
import com.dhs0319.bills.core.model.ThreePointReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class FeedCardActions(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<HomeUiState>,
    private val addVideo: suspend (Long) -> Unit,
    private val sendFeedback: suspend (FeedDislikeContext, ThreePointReason?) -> String
) {
    private val pending = mutableMapOf<Pair<Int, String>, Any>()

    fun forget(items: List<FeedItem>) {
        val current = state.value
        if (pending.isEmpty() && current.dislikedReasons.isEmpty()) return
        var retained: MutableMap<String, String>? = null
        for (item in items) {
            val key = item.actionKey
            if (pending.isNotEmpty()) pending.remove(current.feedGeneration to key)
            if (key in current.dislikedReasons) {
                if (retained == null) retained = current.dislikedReasons.toMutableMap()
                retained.remove(key)
            }
        }
        if (retained != null) state.update { it.copy(dislikedReasons = retained) }
    }

    fun addToWatchLater(aid: Long) {
        submit("later:$aid", "加入稍后再看失败") {
            addVideo(aid)
            "已加入稍后再看"
        }
    }

    fun updateDislike(item: FeedItem, reason: ThreePointReason?) {
        val context = item.dislikeContext ?: return
        val key = item.actionKey
        val failure = if (reason == null) "撤回失败" else "提交失败"
        submit(key, failure, onSuccess = { current, message ->
            val reasons = if (reason == null) current.dislikedReasons - key
                else current.dislikedReasons + (key to reason.name)
            current.copy(dislikedReasons = reasons, toastMessage = message)
        }) {
            sendFeedback(context, reason)
        }
    }

    private fun submit(
        key: String,
        failure: String,
        onSuccess: (HomeUiState, String) -> HomeUiState = { current, message ->
            current.copy(toastMessage = message)
        },
        request: suspend () -> String
    ) {
        // 同一张卡片的提交与撤回互斥，新会话不等待旧请求。
        val generation = state.value.feedGeneration
        val operation = generation to key
        if (operation in pending) return
        // 旧卡回收后可能再次出现，相同 key 的新请求也必须与旧回调隔离。
        val token = Any()
        pending[operation] = token
        fun isCurrent() = state.value.feedGeneration == generation && pending[operation] === token
        scope.launch {
            try {
                if (!isCurrent()) return@launch
                val message = request()
                if (isCurrent()) state.update { onSuccess(it, message) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isCurrent()) return@launch
                Logger.e("FeedCardActions", e) { failure }
                state.update { it.copy(toastMessage = e.message?.takeIf(String::isNotBlank) ?: failure) }
            } finally {
                if (pending[operation] === token) pending.remove(operation)
            }
        }
    }
}
