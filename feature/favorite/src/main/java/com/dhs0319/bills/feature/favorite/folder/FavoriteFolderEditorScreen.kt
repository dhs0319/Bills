package com.dhs0319.bills.feature.favorite.folder

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import coil3.compose.AsyncImage
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Cloud_off
import com.composables.icons.materialsymbols.outlinedfilled.Close
import com.dhs0319.bills.core.designsystem.component.PageLoading
import com.dhs0319.bills.core.designsystem.component.PageState
import com.dhs0319.bills.core.designsystem.component.pageBackgroundTopBarColors
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.favorite.FavoriteFolderInfo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FavoriteFolderEditorScreen(
    onBack: () -> Unit,
    onSaved: (FavoriteFolderInfo) -> Unit,
    loadInfo: (suspend (Long) -> FavoriteFolderInfo)? = null,
    viewModel: FavoriteFolderEditorViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val focusManager = LocalFocusManager.current
    LaunchedEffect(viewModel) {
        if (loadInfo != null && state.error == null) viewModel.loadInfo(loadInfo)
    }
    LaunchedEffect(state.saved, state.invalidated, lifecycle) {
        if (state.saved || state.invalidated) {
            lifecycle.withResumed {
                val result = viewModel.uiState.value
                if (result.invalidated) onBack()
                else if (result.saved) result.form?.let(onSaved)
            }
        }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) viewModel.updateCover(uri.toString())
    }
    BackHandler(enabled = state.submitting) { }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (viewModel.editing) "编辑" else "创建") },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !state.submitting) {
                        Icon(MirroredSymbols.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.submit()
                        },
                        enabled = state.canSubmit
                    ) {
                        if (state.submitting) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text("完成")
                        }
                    }
                },
                colors = pageBackgroundTopBarColors()
            )
        }
    ) { padding ->
        val form = state.form
        if (form == null) {
            val modifier = Modifier.padding(padding)
            if (state.loading || state.error == null) {
                PageLoading(modifier)
            } else if (loadInfo != null) {
                PageState(
                    icon = MaterialSymbols.Outlined.Cloud_off,
                    title = "无法加载收藏夹信息",
                    description = state.error,
                    modifier = modifier,
                    actionText = "重试",
                    onAction = { viewModel.loadInfo(loadInfo) }
                )
            }
            return@Scaffold
        }
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!form.isDefault) {
                FormRow(
                    modifier = Modifier.clickable(enabled = state.editable) {
                        picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                    }
                ) {
                    Text("封面", modifier = Modifier.weight(1f))
                    if (form.cover != null) {
                        AsyncImage(
                            model = form.cover,
                            contentDescription = "已选封面",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(80.dp, 45.dp).clip(MaterialTheme.shapes.small)
                        )
                        IconButton(onClick = { viewModel.updateCover(null) }, enabled = state.editable) {
                            Icon(MaterialSymbols.OutlinedFilled.Close, contentDescription = "移除封面")
                        }
                    } else {
                        Icon(MirroredSymbols.KeyboardArrowRight, contentDescription = "选择封面")
                    }
                }
            }
            FolderField("名称", form.title, viewModel::updateTitle, state.editable && !form.isDefault, singleLine = true)
            if (!form.isDefault) {
                FolderField("简介", form.intro, viewModel::updateIntro, state.editable, singleLine = false)
            }
            FormRow(
                modifier = Modifier.toggleable(
                    value = form.isPublic,
                    enabled = state.editable,
                    role = Role.Switch,
                    onValueChange = viewModel::updatePublic
                )
            ) {
                Text("公开", modifier = Modifier.weight(1f))
                Switch(
                    checked = form.isPublic,
                    onCheckedChange = null,
                    enabled = state.editable
                )
            }
            state.error?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun FormRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(modifier)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun FolderField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
    singleLine: Boolean
) {
    val colors = MaterialTheme.colorScheme
    // 保留首尾行的行高，让空行光标和中文提示使用相同的行框。
    val baseStyle = MaterialTheme.typography.bodyLarge
    val fieldStyle = remember(baseStyle) {
        baseStyle.copy(
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Center,
                trim = LineHeightStyle.Trim.None
            )
        )
    }
    val labelText = remember(label, singleLine, colors.error) {
        buildAnnotatedString {
            append(label)
            if (singleLine) withStyle(SpanStyle(color = colors.error)) { append("*") }
        }
    }
    FormRow {
        Text(
            text = labelText,
            modifier = Modifier.alignByBaseline().widthIn(min = 68.dp).padding(vertical = 12.dp),
            style = fieldStyle
        )
        BasicTextField(
            value = value,
            onValueChange = onChange,
            enabled = enabled,
            modifier = Modifier.weight(1f)
                .alignByBaseline()
                .semantics { contentDescription = if (singleLine) "名称，必填" else label }
                .padding(vertical = 12.dp),
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 6,
            textStyle = fieldStyle.copy(color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f)),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = if (singleLine) ImeAction.Next else ImeAction.Default),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            if (singleLine) "名称" else "可填写简介",
                            modifier = Modifier.padding(start = 2.dp),
                            color = colors.onSurfaceVariant.copy(alpha = 0.65f),
                            style = fieldStyle
                        )
                    }
                    inner()
                }
            }
        )
    }
}
