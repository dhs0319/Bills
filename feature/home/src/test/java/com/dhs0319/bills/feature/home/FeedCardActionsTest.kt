package com.dhs0319.bills.feature.home

import com.dhs0319.bills.core.model.FeedDislikeContext
import com.dhs0319.bills.core.model.FeedItem
import com.dhs0319.bills.core.model.ThreePointReason
import com.dhs0319.bills.core.model.ThreePointReasonKind
import com.dhs0319.bills.core.model.VideoTarget
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FeedCardActionsTest {
    private val state = MutableStateFlow(HomeUiState())
    private val reason = ThreePointReason(1, "推荐过", "", null, ThreePointReasonKind.DISLIKE)
    private val item = FeedItem(
        "av", "av", "42", "视频", "", null, null, null, 1, VideoTarget.Ugc(42, 0),
        null, "作者", null, emptyList(), FeedDislikeContext("42", "av", null, null, null, null, null)
    )

    @Test fun watchLaterDeduplicatesInFlightAndAllowsRetryAfterLogin() = runTest {
        val calls = mutableListOf<Long>()
        val actions = FeedCardActions(this, state, { aid ->
            calls += aid
            if (calls.size == 1) error("请先登录")
        }, { _, _ -> error("不应提交反馈") })
        actions.addToWatchLater(42)
        actions.addToWatchLater(42)
        runCurrent()
        assertEquals(listOf(42L), calls)
        assertEquals("请先登录", state.value.toastMessage)
        actions.addToWatchLater(42)
        runCurrent()
        assertEquals(listOf(42L, 42L), calls)
        assertEquals("已加入稍后再看", state.value.toastMessage)
        assertTrue(state.value.dislikedReasons.isEmpty())
    }

    @Test fun failedUndoKeepsReasonUntilSuccessfulRetry() = runTest {
        val calls = mutableListOf<ThreePointReason?>()
        val actions = FeedCardActions(this, state, { error("不应添加视频") }) { context, option ->
            assertEquals(item.dislikeContext, context)
            calls += option
            if (calls.size == 2) error("")
            if (option == null) "已撤销" else "已提交"
        }
        actions.updateDislike(item, reason)
        actions.updateDislike(item, reason)
        runCurrent()
        assertEquals(listOf(reason), calls)
        assertEquals(reason.name, state.value.dislikedReasons[item.actionKey])
        actions.updateDislike(item, null)
        runCurrent()
        assertEquals("撤回失败", state.value.toastMessage)
        assertEquals(reason.name, state.value.dislikedReasons[item.actionKey])
        actions.updateDislike(item, null)
        runCurrent()
        assertEquals(listOf(reason, null, null), calls)
        assertTrue(state.value.dislikedReasons.isEmpty())
        assertEquals("已撤销", state.value.toastMessage)
    }

    @Test fun failedFeedbackDoesNotHideCardOrOverwriteOtherResults() = runTest {
        val actions = FeedCardActions(this, state, { error("不应添加视频") }) { _, _ ->
            error("提交未成功")
        }
        state.value = HomeUiState(dislikedReasons = mapOf("other" to "推荐过"))
        actions.updateDislike(item, reason)
        runCurrent()
        assertEquals(mapOf("other" to "推荐过"), state.value.dislikedReasons)
        assertEquals("提交未成功", state.value.toastMessage)
    }

    @Test fun evictionDropsOnlyExpiredFeedbackAndRejectsLateResultsForReusedKeys() = runTest {
        val late = CompletableDeferred<Unit>()
        val next = CompletableDeferred<Unit>()
        var calls = 0
        val actions = FeedCardActions(this, state, {}) { _, _ ->
            when (++calls) {
                1 -> late.await()
                2 -> next.await()
            }
            "完成"
        }
        state.value = HomeUiState(dislikedReasons = mapOf(item.actionKey to "旧反馈", "other" to "其他"))
        actions.updateDislike(item, null)
        runCurrent()
        actions.forget(listOf(item))
        assertEquals(mapOf("other" to "其他"), state.value.dislikedReasons)
        actions.updateDislike(item, reason)
        runCurrent()
        late.complete(Unit)
        runCurrent()
        assertTrue(state.value.toastMessage.isEmpty())
        actions.updateDislike(item, reason)
        runCurrent()
        assertEquals(2, calls)
        next.complete(Unit)
        runCurrent()
        assertEquals(mapOf("other" to "其他", item.actionKey to reason.name), state.value.dislikedReasons)
    }

    @Test fun newSessionAcceptsSameActionsAndIgnoresLateSuccessAndFailure() = runTest {
        val oldResponse = CompletableDeferred<Unit>()
        val actions = FeedCardActions(this, state, {
            if (state.value.feedGeneration == 0) {
                oldResponse.await()
                error("旧请求失败")
            }
        }) { _, _ ->
            if (state.value.feedGeneration == 0) oldResponse.await()
            "已提交"
        }
        actions.addToWatchLater(42)
        actions.updateDislike(item, reason)
        runCurrent()
        state.value = HomeUiState(feedGeneration = 1)
        actions.addToWatchLater(42)
        runCurrent()
        assertEquals("已加入稍后再看", state.value.toastMessage)
        oldResponse.complete(Unit)
        runCurrent()
        assertEquals(HomeUiState(feedGeneration = 1, toastMessage = "已加入稍后再看"), state.value)
    }
}
