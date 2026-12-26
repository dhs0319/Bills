package com.dhs0319.bills.core.auth

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountScopeTest {
    @Test fun aNewSessionCancelsAllWorkAndPreventsSubsequentWrites() = runTest {
        for (next in listOf(0L, 2L, 1L)) {
            val sessions = MutableSharedFlow<Long>(replay = 1)
            sessions.emit(1)
            var invalidations = 0
            val work = backgroundScope.accountScope(sessions, 1) { invalidations++ }
            val read = work.launch { awaitCancellation() }
            val write = work.launch { awaitCancellation() }
            runCurrent()
            assertTrue(read.isActive && write.isActive)
            sessions.emit(next)
            runCurrent()
            assertTrue(read.isCancelled && write.isCancelled)
            assertFalse(work.isActive)
            var ran = false
            work.launch { ran = true }
            sessions.emit(1)
            runCurrent()
            assertFalse(ran)
            assertEquals(1, invalidations)
        }
    }

    @Test fun restoredRouteWithDifferentOwnerIsInvalidBeforeFirstLoad() = runTest {
        for (mid in listOf(0L, 2L)) {
            var invalidated = false
            val work = backgroundScope.accountScope(MutableStateFlow(mid), 1) { invalidated = true }
            assertTrue(invalidated)
            assertFalse(work.isActive)
        }
    }
}
