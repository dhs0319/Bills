package com.dhs0319.bills.feature.video.detail

import com.dhs0319.bills.core.video.VideoFavoriteFolder
import com.dhs0319.bills.feature.video.VideoPageViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteFolderSelectionTest {
    private val first = VideoFavoriteFolder(1, "默认收藏夹", 6, selected = true)
    private val second = VideoFavoriteFolder(2, "旅行", 1, selected = false)
    private val created = VideoFavoriteFolder(4212345601L, "美食", 0, selected = false)

    private val picker = FavoriteFolderSelection(123L, 456L, listOf(first, second))
    private val page = VideoPageViewModel().apply { favoritePicker = picker }

    @Test
    fun pendingSelectionIsASnapshotAndRepeatedTogglesAreIdempotent() {
        picker.setChecked(second.id, true)
        val pending = picker.selected
        picker.setChecked(second.id, true)
        picker.setChecked(first.id, false)
        picker.setChecked(first.id, false)
        assertEquals(setOf(first.id), picker.original)
        assertEquals(setOf(first.id, second.id), pending)
        assertEquals(setOf(second.id), picker.selected)
    }

    @Test
    fun creationPreservesPendingChangesWithoutReloading() {
        picker.setChecked(first.id, false)
        picker.setChecked(second.id, true)
        page.onFavoriteFolderCreated(created.id, created.title) { error("不需要刷新列表") }
        assertEquals(listOf(created, first, second), picker.folders)
        assertEquals(setOf(first.id), picker.original)
        assertEquals(setOf(second.id, created.id), picker.selected - picker.original)
        assertEquals(setOf(first.id), picker.original - picker.selected)
    }

    @Test
    fun newFolderCanBeUncheckedWithoutChangingExistingFavorites() {
        picker.addCreated(created)
        picker.setChecked(created.id, false)
        assertEquals(picker.original, picker.selected)
        assertEquals(created, picker.folders.first())
    }

    @Test
    fun fallbackRequiresOneNewMatchingId() {
        val sameName = created.copy(title = second.title)
        assertEquals(null, picker.findCreated(second.title, listOf(second)))
        assertEquals(null, picker.findCreated(second.title, listOf(sameName, sameName.copy(id = 4))))
        page.onFavoriteFolderCreated(null, second.title) { loaded ->
            picker.setChecked(second.id, true)
            loaded(listOf(second, sameName))
        }
        assertEquals(setOf(first.id, second.id, sameName.id), picker.selected)
    }

    @Test
    fun lateRefreshDoesNotReopenDismissedSheet() {
        page.onFavoriteFolderCreated(null, created.title) { loaded ->
            page.favoritePicker = null
            loaded(listOf(created))
        }
        assertEquals(null, page.favoritePicker)
        assertEquals(picker.original, picker.selected)
    }

    @Test
    fun emptyListSupportsCreationAndRepeatedIdsStayUnique() {
        val empty = FavoriteFolderSelection(123L, 456L, emptyList())
        empty.addCreated(created)
        empty.addCreated(created)
        assertTrue(empty.original.isEmpty())
        assertEquals(listOf(created), empty.folders)
        assertEquals(setOf(created.id), empty.selected)
    }
}
