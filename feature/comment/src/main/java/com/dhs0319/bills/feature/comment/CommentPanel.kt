package com.dhs0319.bills.feature.comment

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dhs0319.bills.core.designsystem.component.CommentRowSkeleton
import com.dhs0319.bills.core.designsystem.component.InlineOptionSelector
import com.dhs0319.bills.core.designsystem.component.StateMessageCard
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.model.PublishedRecord
import com.dhs0319.bills.core.model.CommentSubjectTool
import com.dhs0319.bills.core.model.CommentSort
import com.dhs0319.bills.core.model.CommentSubject
import com.dhs0319.bills.core.model.CommentUser
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.PUBLISHED_RECORD_KIND_COMMENT
import com.dhs0319.bills.core.model.PUBLISHED_RECORD_KIND_LIVE_DANMAKU
import com.dhs0319.bills.core.model.PUBLISHED_RECORD_KIND_VIDEO_DANMAKU
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.feature.comment.component.CommentListFooter
import com.dhs0319.bills.feature.comment.component.CommentLoadMoreEffect
import com.dhs0319.bills.feature.comment.component.CommentPaneTransition
import com.dhs0319.bills.feature.comment.component.CommentReplyRow
import com.dhs0319.bills.feature.comment.component.CommentReplyAction
import com.dhs0319.bills.feature.comment.component.commentSortText
import com.dhs0319.bills.feature.comment.editor.CommentEditorFab
import com.dhs0319.bills.feature.comment.editor.CommentEditorSheet
import com.dhs0319.bills.feature.comment.thread.CommentThreadPane
import com.dhs0319.bills.feature.comment.thread.CommentConversationPane

@Composable
fun CommentPanel(
    subject: CommentSubject?,
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
    detailRecord: PublishedRecord? = null,
    onOpenSpace: (SpaceRoute) -> Unit = {},
    onOpenVideoDetail: (VideoTarget) -> Unit = {},
    onOpenDynamicDetail: (String) -> Unit = {},
    onOpenLiveDetail: (LiveRoute) -> Unit = {},
    onDismissDetail: () -> Unit = {},
    onSeekTo: ((Long) -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    threadListState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    header: (@Composable () -> Unit)? = null,
    showCommentCount: Boolean = true,
    viewModel: CommentViewModel = hiltViewModel()
) {
    LaunchedEffect(isActive, subject, detailRecord?.key) {
        if (isActive) {
            if (detailRecord != null) {
                viewModel.bindDetail(detailRecord)
            } else if (subject != null) {
                viewModel.bind(subject)
            }
        }
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isDetailMode = detailRecord != null || (subject == null && uiState.threadPane != null)
    val layoutDirection = LocalLayoutDirection.current
    val replyThread = uiState.threadPane
    val replyConversation = uiState.conversationPane
    val conversationListState = remember(uiState.subject, replyConversation?.rootRpid, replyConversation?.dialogRpid) {
        LazyListState()
    }
    val isInitLoading = !isDetailMode && subject != null && uiState.loading && uiState.items.isEmpty()
    val context = LocalContext.current
    val listContentPadding = PaddingValues(
        start = contentPadding.calculateStartPadding(layoutDirection),
        top = contentPadding.calculateTopPadding(),
        end = contentPadding.calculateEndPadding(layoutDirection),
        bottom = contentPadding.calculateBottomPadding() + COMMENT_FAB_SPACE
    )

    CommentLoadMoreEffect(
        listState = listState,
        enabled = isActive && !isDetailMode && replyThread == null && replyConversation == null &&
            !uiState.loading && !uiState.loadingMore &&
            uiState.loadMoreError.isNullOrBlank() && uiState.items.isNotEmpty(),
        nextOffset = uiState.nextOffset,
        onLoadMore = viewModel::loadMore
    )

    val activeListState = when {
        replyConversation != null -> conversationListState
        replyThread != null -> threadListState
        else -> listState
    }

    LaunchedEffect(viewModel, context) {
        viewModel.msg.collect { text ->
            context.showAppToast(text)
        }
    }

    BackHandler(enabled = isActive && (replyConversation != null || replyThread != null && !isDetailMode)) {
        if (replyConversation != null) viewModel.closeConversation() else viewModel.closeReplyThread()
    }

    val routeSubject = uiState.subject ?: subject
    val onReplyAction: (CommentReplyAction) -> Unit = remember(
        routeSubject,
        detailRecord?.key,
        onOpenSpace,
        onOpenLiveDetail,
        onOpenVideoDetail,
        onOpenDynamicDetail
    ) {
        { action ->
            when (action) {
                is CommentReplyAction.Like -> viewModel.toggleReplyLike(action.reply)
                is CommentReplyAction.Check -> viewModel.checkReply(action.rpid)
                is CommentReplyAction.Translate -> viewModel.translateReply(action.rpid)
                is CommentReplyAction.Delete -> viewModel.deleteReply(action.reply)
                is CommentReplyAction.Reply -> viewModel.replyTo(action.reply)
                is CommentReplyAction.OpenReplies -> viewModel.openReplyThread(action.reply)
                is CommentReplyAction.OpenConversation -> viewModel.openConversation(action.reply)
                is CommentReplyAction.OpenUser -> {
                    action.user.toSpaceRoute(routeSubject)?.let(onOpenSpace)
                }
                is CommentReplyAction.OpenOriginalContent -> {
                    val oid = detailRecord?.targetId ?: routeSubject?.oid ?: 0L
                    val type = detailRecord?.targetType ?: routeSubject?.type ?: 0
                    val kind = detailRecord?.kind
                    if (oid > 0L) {
                        when {
                            kind == PUBLISHED_RECORD_KIND_LIVE_DANMAKU -> {
                                onOpenLiveDetail(LiveRoute(roomId = oid))
                            }
                            kind == PUBLISHED_RECORD_KIND_VIDEO_DANMAKU ||
                            (kind == PUBLISHED_RECORD_KIND_COMMENT || kind == null) && type == CommentSubjectTool.TYPE_VIDEO -> {
                                onOpenVideoDetail(
                                    VideoTarget.Ugc(
                                        aid = oid,
                                        cid = 0L,
                                        src = VideoTargetTool.default()
                                    )
                                )
                            }
                            else -> onOpenDynamicDetail(oid.toString())
                        }
                    }
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (isDetailMode) {
            if (replyThread != null) {
                CommentThreadPane(
                    state = replyThread,
                    isActive = isActive && replyConversation == null,
                    listState = threadListState,
                    currentMid = uiState.currentMid,
                    busyReplyIds = uiState.busyReplyIds,
                    onReplyAction = onReplyAction,
                    onSeekTo = onSeekTo,
                    onDismiss = onDismissDetail,
                    onSelectSort = viewModel::selectReplyThreadSort,
                    onLoadMore = viewModel::loadMoreReplyThread,
                    bottomPadding = COMMENT_FAB_SPACE,
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = listContentPadding,
                verticalArrangement = Arrangement.Top
            ) {
                if (header != null) {
                    item(key = "panel_header", contentType = "panel_header") {
                        header()
                    }
                }

                item(
                    key = "comment_header",
                    contentType = "header"
                ) {
                    CommentHeader(
                        count = uiState.count,
                        sort = uiState.sort,
                        canSwitchSort = uiState.canSwitchSort,
                        showCount = showCommentCount,
                        onSelectSort = viewModel::selectSort
                    )
                }

                when {
                    subject == null -> {
                        item(
                            key = "comment_empty_subject",
                            contentType = "state"
                        ) {
                            StateMessageCard(text = "暂无评论信息")
                        }
                    }

                    isInitLoading -> {
                        items(
                            count = INIT_SKELETON_COUNT,
                            key = { index -> "comment_skeleton_$index" },
                            contentType = { "reply_skeleton" }
                        ) {
                            CommentRowSkeleton()
                        }
                    }

                    !uiState.error.isNullOrBlank() && uiState.items.isEmpty() -> {
                        item(
                            key = "comment_error",
                            contentType = "state"
                        ) {
                            StateMessageCard(text = uiState.error.orEmpty(), isError = true)
                        }
                    }

                    uiState.items.isEmpty() -> {
                        item(
                            key = "comment_no_data",
                            contentType = "state"
                        ) {
                            StateMessageCard(text = "还没有评论")
                        }
                    }

                    else -> {
                        items(
                            items = uiState.items,
                            key = { it.rpid },
                            contentType = { "reply" }
                        ) { reply ->
                            CommentReplyRow(
                                reply = reply,
                                currentMid = uiState.currentMid,
                                busy = reply.rpid in uiState.busyReplyIds,
                                onAction = onReplyAction,
                                showReplies = true,
                                onSeekTo = onSeekTo
                            )
                        }
                    }
                }

                if (uiState.loadingMore) {
                    items(
                        count = LOAD_MORE_SKELETON_COUNT,
                        key = { index -> "comment_loading_more_$index" },
                        contentType = { "reply_skeleton" }
                    ) {
                        CommentRowSkeleton()
                    }
                } else if (!uiState.loadMoreError.isNullOrBlank()) {
                    item(
                        key = "comment_load_more_error",
                        contentType = "footer"
                    ) {
                        StateMessageCard(text = uiState.loadMoreError.orEmpty(), isError = true)
                    }
                } else if (!uiState.hasMore && uiState.items.isNotEmpty()) {
                    item(
                        key = "comment_end",
                        contentType = "footer"
                    ) {
                        CommentListFooter()
                    }
                }
            }
            CommentPaneTransition(
                targetState = replyThread,
                contentKey = { it != null },
                label = "comment_thread_pane"
            ) { threadPane ->
                CommentThreadPane(
                    state = threadPane,
                    isActive = isActive && replyThread?.rootRpid == threadPane.rootRpid &&
                        replyConversation == null,
                    listState = threadListState,
                    currentMid = uiState.currentMid,
                    busyReplyIds = uiState.busyReplyIds,
                    onReplyAction = onReplyAction,
                    onSeekTo = onSeekTo,
                    onDismiss = viewModel::closeReplyThread,
                    onSelectSort = viewModel::selectReplyThreadSort,
                    onLoadMore = viewModel::loadMoreReplyThread,
                    bottomPadding = COMMENT_FAB_SPACE,
                    modifier = Modifier.fillMaxSize(),
                    isDetailMode = false
                )
            }
        }
        CommentPaneTransition(
            targetState = replyConversation,
            contentKey = { it?.let { conversation -> conversation.rootRpid to conversation.dialogRpid } },
            label = "comment_conversation_pane"
        ) { conversation ->
            val paneListState = remember(conversation.rootRpid, conversation.dialogRpid) { conversationListState }
            CommentConversationPane(
                state = conversation,
                listState = paneListState,
                currentMid = uiState.currentMid,
                busyReplyIds = uiState.busyReplyIds,
                onReplyAction = onReplyAction,
                onDismiss = viewModel::closeConversation,
                onRetry = viewModel::retryConversation,
                onLoadMore = viewModel::loadMoreConversation,
                bottomPadding = COMMENT_FAB_SPACE,
                isActive = isActive && replyConversation?.rootRpid == conversation.rootRpid &&
                    replyConversation.dialogRpid == conversation.dialogRpid,
                isDetailMode = isDetailMode,
                onSeekTo = onSeekTo
            )
        }
        CommentEditorLayer(
            hasSubject = uiState.subject != null,
            currentMid = uiState.currentMid,
            isReplyThreadOpen = replyThread != null,
            activeListState = activeListState,
            isActive = isActive,
            fabEndPadding = contentPadding.calculateEndPadding(layoutDirection),
            fabBottomPadding = contentPadding.calculateBottomPadding() + 16.dp,
            viewModel = viewModel
        )
    }
    uiState.replyCheckDialogText?.let { text ->
        AlertDialog(
            onDismissRequest = viewModel::dismissReplyCheckDialog,
            title = { Text("评论检查") },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissReplyCheckDialog) {
                    Text("确定")
                }
            }
        )
    }
}

@Composable
private fun BoxScope.CommentEditorLayer(
    hasSubject: Boolean,
    currentMid: Long,
    isReplyThreadOpen: Boolean,
    activeListState: LazyListState,
    isActive: Boolean,
    fabEndPadding: androidx.compose.ui.unit.Dp,
    fabBottomPadding: androidx.compose.ui.unit.Dp,
    viewModel: CommentViewModel
) {
    var fabVisible by remember(activeListState) { mutableStateOf(true) }
    LaunchedEffect(isActive, activeListState) {
        if (!isActive) return@LaunchedEffect
        snapshotFlow {
            if (activeListState.isScrollInProgress) activeListState.lastScrolledBackward else null
        }.collect { scrollingBackwards ->
            if (scrollingBackwards != null) fabVisible = scrollingBackwards
        }
    }
    val editorState by viewModel.editorState.collectAsStateWithLifecycle()

    if (hasSubject) {
        AnimatedVisibility(
            visible = fabVisible,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = fabEndPadding,
                    bottom = fabBottomPadding
                ),
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut()
        ) {
            CommentEditorFab(
                contentDescription = when {
                    currentMid <= 0L -> "登录后发评论"
                    isReplyThreadOpen -> "回复评论"
                    else -> "发表评论"
                },
                onClick = viewModel::openEditor
            )
        }
    }

    CommentEditorSheet(
        state = editorState,
        onDismiss = viewModel::dismissEditor,
        onValueChange = viewModel::updateEditorInput,
        onSubmit = { viewModel.submitEditor() },
        onAddImages = viewModel::addImages,
        onRemoveImage = viewModel::removeImage,
        onAction = viewModel::onEditorAction
    )
}

@Composable
private fun CommentHeader(
    count: Long,
    sort: CommentSort,
    canSwitchSort: Boolean,
    showCount: Boolean,
    onSelectSort: (CommentSort) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (showCount) headerCount(count) else sortTitle(sort),
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = MaterialTheme.typography.titleMedium.fontSize * (15f / 16f)
            ),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (canSwitchSort) {
            InlineOptionSelector(
                options = CommentSort.entries,
                selectedOption = sort,
                optionValue = { it },
                optionLabel = ::commentSortText,
                onOptionSelected = onSelectSort
            )
        } else {
            Text(
                text = commentSortText(sort),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun sortTitle(sort: CommentSort): String {
    return when (sort) {
        CommentSort.HOT -> "热门评论"
        CommentSort.TIME -> "最新评论"
    }
}

private fun headerCount(count: Long): String {
    return if (count > 0L) {
        "$count 条评论"
    } else {
        "暂无评论"
    }
}

private const val INIT_SKELETON_COUNT = 4
private const val LOAD_MORE_SKELETON_COUNT = 2
private val COMMENT_FAB_SPACE = 88.dp

private fun CommentUser.toSpaceRoute(subject: CommentSubject?): SpaceRoute? {
    if (mid <= 0L && name.isBlank()) return null
    return SpaceRoute(
        mid = mid,
        name = name.takeIf(String::isNotBlank),
        fromViewAid = subject
            ?.takeIf { it.type == CommentSubjectTool.TYPE_VIDEO }
            ?.oid
            ?.takeIf { it > 0L }
    )
}
