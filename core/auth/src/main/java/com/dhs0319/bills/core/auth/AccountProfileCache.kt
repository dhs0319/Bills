package com.dhs0319.bills.core.auth

import com.dhs0319.bills.core.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class AccountProfile(
    val name: String,
    val avatar: String
) {
    internal constructor(user: User) : this(user.name, user.avatar)
}

// 只保留当前已保存账号的展示字段。列表为 null 表示尚未读取，条目为 null 表示只有 UID。
internal class AccountProfileCache {
    private val state = MutableStateFlow<Map<Long, AccountProfile?>?>(null)
    val profiles = state.asStateFlow()
    private val loadMutex = Mutex()
    private var revision = 0L

    suspend fun load(read: suspend () -> Map<Long, AccountProfile?>) = loadMutex.withLock {
        while (state.value == null) {
            val before = synchronized(this) { revision }
            val snapshot = read()
            // 首次读取期间发生写入时丢弃旧快照。读取和解析不占用写入锁。
            synchronized(this) {
                if (before == revision) state.value = snapshot
            }
        }
    }

    private inline fun update(change: (Map<Long, AccountProfile?>) -> Map<Long, AccountProfile?>) {
        synchronized(this) {
            val current = state.value
            if (current == null) revision++ else state.value = change(current)
        }
    }

    fun add(mid: Long, user: User? = null) = update { current ->
        when {
            mid <= 0L -> current
            user != null -> current.withProfile(mid, user)
            mid in current -> current
            else -> current + (mid to null)
        }
    }

    fun addAll(mids: Sequence<Long>) = update { current ->
        buildMap {
            putAll(current)
            for (mid in mids) if (mid > 0L && mid !in this) put(mid, null)
        }
    }

    fun save(user: User) = update { current ->
        if (user.mid in current) current.withProfile(user.mid, user) else current
    }

    private fun Map<Long, AccountProfile?>.withProfile(mid: Long, user: User): Map<Long, AccountProfile?> {
        val previous = this[mid]
        if (previous?.name == user.name && previous.avatar == user.avatar) return this
        return this + (mid to AccountProfile(user))
    }

    fun remove(mid: Long) = update { current ->
        if (mid in current) current - mid else current
    }
}
