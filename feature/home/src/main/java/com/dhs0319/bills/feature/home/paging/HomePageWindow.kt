package com.dhs0319.bills.feature.home.paging

/**
 * 推荐流按到达顺序回收整页。刷新页逆序排在前面，追加页正序排在后面。
 * 每次只复制页索引，已发布的页和快照不再修改。
 */
internal class HomePageWindow<T>(
    private val limit: Int,
    private val retain: Int,
    private val onRemoved: (List<T>) -> Unit = {}
) {
    init {
        require(retain in 1..limit)
    }

    private class Page<T>(val items: List<T>, val prepend: Boolean)
    private val pages = ArrayDeque<Page<T>>()
    private var count = 0
    private var frontPages = 0
    var snapshot: List<T> = emptyList()
        private set
    var removedOnAppend = 0
        private set
    var boundary: Int? = null
        private set

    fun clear() {
        pages.clear()
        count = 0
        frontPages = 0
        snapshot = emptyList()
        removedOnAppend = 0
        boundary = null
    }

    // additions 为分页器新建的去重结果，所有权随本次发布转移。
    fun add(additions: List<T>, prepend: Boolean, removeKey: (T) -> Unit): List<T> {
        require(additions.isNotEmpty())
        pages.addLast(Page(additions, prepend))
        count += additions.size
        if (prepend) frontPages++
        if (count > limit && pages.size > 1) {
            // 整批回收，避免到达上限后每追加一页都要调整滚动位置。至少保留最新一页。
            val removed = ArrayList<T>(count - retain)
            while (count > retain && pages.size > 1) {
                val oldest = pages.removeFirst()
                count -= oldest.items.size
                if (oldest.prepend) frontPages--
                for (item in oldest.items) {
                    removeKey(item)
                    removed.add(item)
                }
            }
            if (!prepend) removedOnAppend += removed.size
            onRemoved(removed)
        }
        // 最新刷新页回收后，分界卡也随之失效。
        if (frontPages == 0 || pages.size == 1) boundary = null
        else if (prepend) boundary = additions.size
        val ordered = Array(pages.size) { additions }
        var front = frontPages
        var back = frontPages
        for (page in pages) {
            ordered[if (page.prepend) --front else back++] = page.items
        }
        return PageSnapshot(ordered, count).also { snapshot = it }
    }
}

private class PageSnapshot<T>(
    private val pages: Array<List<T>>,
    override val size: Int
) : AbstractList<T>(), RandomAccess {
    private val ends = IntArray(pages.size)

    init {
        var total = 0
        for (i in pages.indices) {
            total += pages[i].size
            ends[i] = total
        }
    }

    override fun get(index: Int): T {
        if (index !in indices) throw IndexOutOfBoundsException("index=$index, size=$size")
        val result = ends.binarySearch(index + 1)
        val page = if (result < 0) result.inv() else result
        val start = if (page == 0) 0 else ends[page - 1]
        return pages[page][index - start]
    }
}
