package com.dhs0319.bills.feature.favorite

import androidx.compose.runtime.mutableStateListOf
import com.dhs0319.bills.core.model.FavoriteContentCursor
import com.dhs0319.bills.core.model.FavoriteContentItem

/** 每个列表独立持有去重记录，向页面发布不可变快照。 */
internal class FavoritePages {
    private val items = mutableStateListOf<FavoriteContentItem>()
    private val seen = HashSet<String>()
    private val removed = HashSet<String>()

    val snapshot: List<FavoriteContentItem> get() = items.toList()
    val hasRemovals: Boolean get() = removed.isNotEmpty()

    fun clear() {
        items.clear()
        seen.clear()
        removed.clear()
    }

    // 保留原列表直到刷新成功，同时隔离刷新请求发出后发生的取消收藏。
    fun beginRefresh() {
        removed.clear()
    }

    fun accept(page: List<FavoriteContentItem>, reset: Boolean = false): Boolean {
        if (reset) {
            items.clear()
            seen.clear()
        }
        // 通常整页都是新内容，遇到第一条需要跳过的记录时才复制前缀。
        var filtered: ArrayList<FavoriteContentItem>? = null
        for ((index, item) in page.withIndex()) {
            if (item.key !in removed && seen.add(item.key)) {
                filtered?.add(item)
            } else if (filtered == null) {
                filtered = ArrayList<FavoriteContentItem>(page.size).apply { addAll(page.subList(0, index)) }
            }
        }
        val fresh = filtered ?: page
        if (fresh.isEmpty()) return false
        items.addAll(fresh)
        return true
    }

    fun remove(key: String): Boolean {
        removed.add(key)
        val index = items.indexOfFirst { it.key == key }
        if (index < 0) return false
        items.removeAt(index)
        return true
    }

    fun wasRemoved(key: String): Boolean = key in removed
}

internal fun FavoriteContentCursor.canAdvanceTo(next: FavoriteContentCursor): Boolean =
    next != this && next != FavoriteContentCursor()
