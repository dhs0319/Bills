package com.dhs0319.bills.feature.video.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Add
import com.composables.icons.materialsymbols.outlinedfilled.Check
import com.dhs0319.bills.core.video.VideoFavoriteFolder

internal class FavoriteFolderSelection(
    val aid: Long,
    val viewer: Long,
    initialFolders: List<VideoFavoriteFolder>
) {
    private val checkedIds = initialFolders.mapNotNullTo(mutableStateSetOf()) { if (it.selected) it.id else null }
    val original = checkedIds.toSet()
    val selected get() = checkedIds.toSet()
    var folders by mutableStateOf(initialFolders)
        private set

    fun setChecked(id: Long, checked: Boolean) {
        if (checked) checkedIds.add(id) else checkedIds.remove(id)
    }

    fun findCreated(title: String, refreshed: List<VideoFavoriteFolder>): VideoFavoriteFolder? {
        val existing = folders.mapTo(HashSet(folders.size)) { it.id }
        return refreshed.singleOrNull { it.title == title && it.id !in existing }
    }

    fun addCreated(folder: VideoFavoriteFolder) {
        folders = buildList(folders.size + 1) {
            add(folder)
            folders.filterTo(this) { it.id != folder.id }
        }
        setChecked(folder.id, true)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FavoriteFolderSheet(
    selection: FavoriteFolderSelection,
    loading: Boolean,
    saving: Boolean,
    onCreate: () -> Unit,
    onSave: (Set<Long>, Set<Long>, () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val listState = key(selection.folders.firstOrNull()?.id) { rememberLazyListState() }
    val busy by rememberUpdatedState(saving)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !busy }
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "选择收藏夹",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge
            )
            TextButton(onClick = onCreate, enabled = !saving && !loading) {
                Icon(MaterialSymbols.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("新建收藏夹")
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 420.dp)
        ) {
            if (selection.folders.isEmpty()) {
                item {
                    Text(
                        "暂无收藏夹",
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(selection.folders, key = { it.id }) { folder ->
                val selected by remember(selection, folder.id) {
                    derivedStateOf { folder.id in selection.selected }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = selected,
                            enabled = !saving,
                            role = Role.Checkbox,
                            onValueChange = { selection.setChecked(folder.id, it) }
                        )
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = folder.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${folder.mediaCount} 个内容",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FavoriteSelectionIndicator(selected)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(onClick = onDismiss, enabled = !saving, modifier = Modifier.weight(1f)) {
                Text("取消")
            }
            Button(
                onClick = { onSave(selection.original, selection.selected, onDismiss) },
                enabled = !saving && !loading && selection.folders.isNotEmpty(),
                modifier = Modifier.weight(1f)
            ) {
                Text(if (saving) "保存中…" else "完成")
            }
        }
    }
}

@Composable
private fun FavoriteSelectionIndicator(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .then(
                if (selected) {
                    Modifier.background(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape
                    )
                } else {
                    Modifier.border(
                        width = 2.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                imageVector = MaterialSymbols.OutlinedFilled.Check,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onPrimary
            )
        }
    }
}
