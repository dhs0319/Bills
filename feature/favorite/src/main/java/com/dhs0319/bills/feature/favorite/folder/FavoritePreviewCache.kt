package com.dhs0319.bills.feature.favorite.folder

import androidx.compose.runtime.mutableStateMapOf
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.favorite.FavoriteFolderPreview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** 仅保留当前收藏夹列表已访问过的预览，每个收藏夹最多三条。 */
internal class FavoritePreviewCache(
    private val fetch: suspend (Long) -> List<FavoriteFolderPreview>,
    private val wasRemoved: (String) -> Boolean
) {
    private val entries = mutableStateMapOf<Long, List<FavoriteFolderPreview>>()
    private val removedFolders = mutableSetOf<Long>()
    private val permits = Semaphore(3)
    private var generation = 0
    val items: Map<Long, List<FavoriteFolderPreview>> get() = entries

    fun reset(): Int {
        entries.clear()
        removedFolders.clear()
        return ++generation
    }

    fun removeFolder(fid: Long) {
        removedFolders.add(fid)
        entries.remove(fid)
    }

    fun remove(key: String) {
        for ((fid, preview) in entries.toMap()) {
            if (preview.any { it.key == key }) entries[fid] = preview.filterNot { it.key == key }
        }
    }

    // 每张可见卡片的协程同时负责排队和请求，离屏时两者都能取消。
    suspend fun load(fid: Long, expectedGeneration: Int) {
        if (fid in entries) return
        val preview = try {
            permits.withPermit {
                // 等待并发名额期间可能已刷新或切换账号。
                if (expectedGeneration != generation || fid in removedFolders || fid in entries) return
                fetch(fid)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (expectedGeneration != generation || fid in removedFolders) return
            Logger.e("FavoritePreviewCache", e) { "加载收藏夹预览失败 fid=$fid" }
            emptyList()
        }
        currentCoroutineContext().ensureActive()
        if (expectedGeneration != generation || fid in removedFolders) return
        entries[fid] = if (preview.any { wasRemoved(it.key) }) {
            preview.filterNot { wasRemoved(it.key) }
        } else preview
    }
}
