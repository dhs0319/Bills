package com.dhs0319.bills.core.auth

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

// 详情页只属于打开它的会话。即使同一账号重新登录，也要终止旧页的读写任务。
fun CoroutineScope.accountScope(
    sessionMids: Flow<Long>,
    ownerMid: Long,
    onInvalidated: () -> Unit
): CoroutineScope {
    val work = CoroutineScope(coroutineContext + SupervisorJob(coroutineContext[Job]))
    launch(start = CoroutineStart.UNDISPATCHED) {
        var initial = true
        sessionMids.first { mid ->
            val invalid = !initial || mid <= 0L || mid != ownerMid
            initial = false
            invalid
        }
        work.cancel()
        onInvalidated()
    }
    return work
}
