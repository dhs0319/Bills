package com.dhs0319.bills.feature.dynamic

import androidx.compose.runtime.mutableStateListOf
import com.dhs0319.bills.core.model.DynamicCursor
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.DynamicPage
import com.dhs0319.bills.core.model.DynamicRefresh
import com.dhs0319.bills.core.model.DynamicUpList
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// 每个账号独立持有当前列表和去重索引，只向界面发布不可变快照。
internal class DynamicPages(
    private val fetch: suspend (DynamicCursor, DynamicRefresh) -> DynamicPage
) {
    private val items = mutableStateListOf<DynamicItem>()
    private var ids = HashSet<String>()
    private var cursor = DynamicCursor()

    suspend fun load(refresh: DynamicRefresh): DynamicPage {
        val reset = refresh == DynamicRefresh.NEW
        val accepted = if (reset) HashSet<String>() else ids
        var next = if (reset) DynamicCursor() else cursor
        var upList: DynamicUpList? = null
        var attempts = 0
        while (true) {
            val page = fetch(next, if (attempts == 0) refresh else DynamicRefresh.HISTORY)
            currentCoroutineContext().ensureActive()
            upList = upList ?: page.upList
            attempts++
            // 刷新成功之前保留旧数据，空页只在历史游标前进时有限补页。
            val additions = page.items.filterTo(ArrayList(page.items.size)) { accepted.add(it.id) }
            val advanced = page.cursor.historyOffset.isNotBlank() && page.cursor.historyOffset != next.historyOffset
            if (additions.isEmpty() && page.hasMore && advanced) {
                if (attempts < MAX_PAGES_PER_LOAD) {
                    next = page.cursor
                    continue
                }
                // 连续空页时，刷新保留旧列表和游标，追加则允许从新游标手动重试。
                if (reset) return page
            }
            if (reset) {
                ids = accepted
                items.clear()
            }
            if (additions.isNotEmpty()) items.addAll(additions)
            cursor = page.cursor
            return page.copy(
                items = items.toList(),
                upList = upList,
                hasMore = page.hasMore && (additions.isNotEmpty() || advanced)
            )
        }
    }

    private companion object {
        const val MAX_PAGES_PER_LOAD = 3
    }
}
