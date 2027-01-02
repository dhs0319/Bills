package com.dhs0319.bills.feature.home

import com.dhs0319.bills.core.settings.FeedRequestSettings
import com.dhs0319.bills.feature.home.paging.HomePage
import com.dhs0319.bills.feature.home.paging.HomePager
import com.dhs0319.bills.feature.home.paging.HomePagingState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val original = FeedRequestSettings(true, false, false, 14)

    @Test fun onlyChangesToEffectiveRecommendationParametersResetTheList() = runTest {
        val personalized = original.copy(personalizedRcmd = false)
        val lessons = personalized.copy(lessonsMode = true)
        val teenagers = lessons.copy(teenagersMode = true)
        val older = teenagers.copy(teenagersAge = 16)
        val changes = flowOf(
            original, original, original.copy(interestDone = true), original.copy(teenagersAge = 15),
            personalized, lessons, teenagers, teenagers.copy(interestDone = true), older, lessons
        ).recommendationChanges().toList()
        assertEquals(listOf(personalized, lessons, teenagers, older, lessons), changes)
    }

    @Test fun changedSettingsRejectLatePageAndWaitForActivationToRequestPageZero() = runTest {
        val settings = MutableStateFlow(original)
        val calls = mutableListOf<Int>()
        val late = CompletableDeferred<Unit>()
        val pager = HomePager<Int, Int>(this, { 0 }, { it }, { page ->
            calls += page
            if (page > 0) withContext(NonCancellable) { late.await() }
            HomePage(listOf(page), page + 1)
        }, batchSize = 1, prependOnRefresh = true)
        backgroundScope.launch { settings.recommendationChanges().collect { pager.reset() } }
        pager.activate(0)
        runCurrent()
        pager.loadMore()
        runCurrent()
        settings.value = original.copy(lessonsMode = true)
        runCurrent()
        late.complete(Unit)
        runCurrent()
        assertEquals(HomePagingState<Int>(), pager.state.value)
        assertEquals(listOf(0, 1), calls)
        pager.activate(0)
        runCurrent()
        assertEquals(listOf(0, 1, 0), calls)
        assertEquals(listOf(0), pager.state.value.items)
    }
}
