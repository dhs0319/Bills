package com.dhs0319.bills.feature.comment

import android.net.Uri
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.comment.CommentRepository
import com.dhs0319.bills.core.comment.CommentEmoteRepository
import com.dhs0319.bills.core.comment.ImageAttachmentHandler
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.model.CommentPage
import com.dhs0319.bills.core.model.CommentEmote
import com.dhs0319.bills.core.model.CommentReply
import com.dhs0319.bills.core.model.CommentSort
import com.dhs0319.bills.core.model.CommentSubject
import com.dhs0319.bills.core.model.CommentUser
import com.dhs0319.bills.core.model.PublishedRecord
import com.dhs0319.bills.feature.comment.editor.COMMENT_EDITOR_MAX_IMAGE_COUNT
import com.dhs0319.bills.feature.comment.editor.CommentEditorState
import com.dhs0319.bills.feature.comment.editor.CommentEditorTarget
import com.dhs0319.bills.feature.comment.editor.CommentEditorPanel
import com.dhs0319.bills.feature.comment.editor.CommentEditorAction
import com.dhs0319.bills.feature.comment.editor.CommentMentionPickerState
import com.dhs0319.bills.feature.comment.editor.deleteBeforeCursor
import com.dhs0319.bills.feature.comment.editor.insertMention
import com.dhs0319.bills.feature.comment.editor.mentionIds
import com.dhs0319.bills.feature.comment.editor.reconcileCommentMentions
import com.dhs0319.bills.feature.comment.editor.shouldOpenCommentMentionPicker
import com.dhs0319.bills.feature.comment.editor.startMentionPicker
import com.dhs0319.bills.feature.comment.editor.updateMentionQuery
import com.dhs0319.bills.feature.comment.editor.replaceSelection
import com.dhs0319.bills.feature.comment.thread.CommentThreadState
import com.dhs0319.bills.feature.comment.thread.CommentConversationState
import com.dhs0319.bills.feature.comment.thread.withPage
import com.dhs0319.bills.feature.comment.thread.withPublishedReply
import com.dhs0319.bills.feature.comment.thread.withoutReply
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import java.util.LinkedHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

@HiltViewModel
class CommentViewModel @Inject constructor(
    private val imageHandler: ImageAttachmentHandler,
    private val repo: CommentRepository,
    private val emoteRepo: CommentEmoteRepository,
    authRepo: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CommentUiState())
    val uiState = _uiState.asStateFlow()
    private val _editorState = MutableStateFlow(CommentEditorState())
    val editorState = _editorState.asStateFlow()
    private val _msg = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val msg = _msg.asSharedFlow()

    private var reqId = 0L
    private var pageJob: Job? = null
    private var threadJob: Job? = null
    private var emoteJob: Job? = null
    private var mentionJob: Job? = null
    private var conversationJob: Job? = null
    private val replyLikes = mutableMapOf<Long, CommentReplyLikeState>()
    private val pendingReplyLikes = mutableMapOf<Long, CommentReplyLikeState>()
    private var replyLikeSession = 0L
    private val recentWrites = Channel<Pair<Long, List<CommentEmote>>>(Channel.CONFLATED)

    init {
        viewModelScope.launch {
            for ((mid, recent) in recentWrites) {
                try {
                    emoteRepo.persistRecent(mid, recent)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Logger.e("CommentViewModel", error) { "save recent comment emotes failed" }
                }
            }
        }
        viewModelScope.launch {
            authRepo.sessionMids.collect { mid ->
                val current = _uiState.value
                val subject = current.subject
                val sort = current.sort
                pageJob?.cancel()
                threadJob?.cancel()
                cancelConversationRequest()
                reqId += 1L
                resetReplyLikes()
                emoteJob?.cancel()
                mentionJob?.cancel()
                _editorState.value = CommentEditorState()
                _uiState.update {
                    it.withoutReplyLikeSelections().copy(
                        currentMid = mid,
                        threadPane = null,
                        conversationPane = null
                    )
                }
                if (subject != null) refresh(subject, sort)
            }
        }
    }

    fun bind(subject: CommentSubject?) {
        val state = _uiState.value
        if (state.subject == subject) return
        resetReplyLikes()
        cancelConversationRequest()
        val currentMid = state.currentMid
        if (subject == null) {
            pageJob?.cancel()
            threadJob?.cancel()
            reqId += 1L
            _uiState.value = CommentUiState(currentMid = currentMid)
            _editorState.value = CommentEditorState()
            return
        }
        if (state.subject != null) {
            _editorState.update {
                it.copy(
                    visible = false,
                    loading = false,
                    target = CommentEditorTarget()
                )
            }
        }
        refresh(
            subject = subject,
            sort = CommentSort.HOT
        )
    }

    fun bindDetail(record: PublishedRecord?) {
        pageJob?.cancel()
        threadJob?.cancel()
        resetReplyLikes()
        cancelConversationRequest()
        val currentMid = _uiState.value.currentMid
        if (record == null) {
            reqId += 1L
            _uiState.value = CommentUiState(currentMid = currentMid)
            _editorState.value = CommentEditorState()
            return
        }
        // 从发布记录构造评论参数：targetId/type 定位评论区，rootId 定位回复线程
        val subject = CommentSubject(oid = record.targetId, type = record.targetType)
        val rootRpid = record.rootId.takeIf { it > 0L } ?: record.itemId
        reqId += 1L
        _editorState.value = CommentEditorState()
        _uiState.value = CommentUiState(
            subject = subject,
            currentMid = currentMid,
            threadPane = CommentThreadState(
                title = "评论详情",
                rootRpid = rootRpid,
                root = CommentReply(
                    rpid = record.itemId,
                    message = record.content,
                    timeText = "",
                    user = CommentUser(
                        mid = record.senderMid,
                        name = record.senderName,
                        face = record.senderAvatar
                    )
                ),
                sort = CommentSort.TIME,
                loading = true,
                highlightRpid = record.itemId
            )
        )
        fetchReplyThread(
            subject = subject,
            rootRpid = rootRpid,
            rpid = record.itemId,
            sort = CommentSort.TIME,
            offset = "",
            append = false
        )
    }

    fun selectSort(sort: CommentSort) {
        val state = _uiState.value
        val subject = state.subject ?: return
        if (state.sort == sort && state.items.isNotEmpty()) return
        refresh(
            subject = subject,
            sort = sort
        )
    }

    fun loadMore() {
        val state = _uiState.value
        val subject = state.subject ?: return
        val nextOffset = state.nextOffset ?: return
        if (state.loading || state.loadingMore) return
        val callId = reqId
        _uiState.update {
            it.copy(
                loadingMore = true,
                loadMoreError = null
            )
        }
        pageJob = viewModelScope.launch {
            val result = runCatching {
                repo.fetchMainPage(
                    subject = subject,
                    sort = state.sort,
                    offset = nextOffset
                )
            }
            ensureActive()
            if (callId != reqId) return@launch
            result.fold(
                onSuccess = { page ->
                    _uiState.update { cur ->
                        cur.copy(
                            loading = false,
                            loadingMore = false,
                            error = null,
                            loadMoreError = null,
                            count = page.count,
                            sort = page.sort,
                            canSwitchSort = page.canSwitchSort,
                            items = mergeReplies(cur.items, page.items.withReplyLikes(replyLikes)),
                            nextOffset = page.nextOffset
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            loadingMore = false,
                            loadMoreError = err.message ?: "加载更多评论失败"
                        )
                    }
                }
            )
        }
    }

    fun openReplyThread(reply: CommentReply) {
        val state = _uiState.value
        val subject = state.subject ?: return
        closeConversation()
        val sort = CommentSort.TIME
        _uiState.update {
            it.copy(
                threadPane = CommentThreadState(
                    rootRpid = reply.rpid,
                    root = reply,
                    count = reply.replyCount,
                    sort = sort,
                    loading = true,
                    items = emptyList()
                )
            )
        }
        fetchReplyThread(
            subject = subject,
            rootRpid = reply.rpid,
            rpid = reply.rpid,
            sort = sort,
            offset = "",
            append = false
        )
    }

    fun closeReplyThread() {
        threadJob?.cancel()
        cancelConversationRequest()
        _uiState.update {
            it.copy(threadPane = null, conversationPane = null)
        }
    }

    fun openConversation(reply: CommentReply) {
        val state = _uiState.value
        val subject = state.subject ?: return
        val thread = state.threadPane ?: return
        if (!reply.hasConversation) return
        _uiState.update {
            it.copy(
                conversationPane = CommentConversationState(
                    rootRpid = thread.rootRpid,
                    dialogRpid = reply.dialogRpid,
                    selectedReply = reply,
                    loading = true
                )
            )
        }
        fetchConversation(subject, thread.rootRpid, reply.dialogRpid, offset = "", append = false)
    }

    fun closeConversation() {
        cancelConversationRequest()
        _uiState.update { it.copy(conversationPane = null) }
    }

    fun retryConversation() {
        val state = _uiState.value
        val subject = state.subject ?: return
        val conversation = state.conversationPane ?: return
        if (conversation.loading || conversation.loadingMore) return
        _uiState.update {
            it.copy(
                conversationPane = conversation.copy(
                    loading = true,
                    error = null,
                    loadMoreError = null
                )
            )
        }
        fetchConversation(subject, conversation.rootRpid, conversation.dialogRpid, offset = "", append = false)
    }

    fun loadMoreConversation() {
        val state = _uiState.value
        val subject = state.subject ?: return
        val conversation = state.conversationPane ?: return
        val offset = conversation.nextOffset ?: return
        if (conversation.loading || conversation.loadingMore) return
        _uiState.update {
            it.copy(conversationPane = conversation.copy(loadingMore = true, loadMoreError = null))
        }
        fetchConversation(subject, conversation.rootRpid, conversation.dialogRpid, offset, append = true)
    }

    fun loadMoreReplyThread() {
        val state = _uiState.value
        val subject = state.subject ?: return
        val thread = state.threadPane ?: return
        val nextOffset = thread.nextOffset ?: return
        if (thread.loading || thread.loadingMore) return
        _uiState.update {
            it.copy(
                threadPane = thread.copy(
                    loadingMore = true,
                    loadMoreError = null
                )
            )
        }
        fetchReplyThread(
            subject = subject,
            rootRpid = thread.rootRpid,
            rpid = thread.root.rpid,
            sort = thread.sort,
            offset = nextOffset,
            append = true
        )
    }

    fun selectReplyThreadSort(sort: CommentSort) {
        val state = _uiState.value
        val subject = state.subject ?: return
        val thread = state.threadPane ?: return
        if (!thread.canSwitchSort || thread.sort == sort) return
        _uiState.update {
            it.copy(
                threadPane = thread.copy(
                    sort = sort,
                    loading = true,
                    loadingMore = false,
                    error = null,
                    loadMoreError = null,
                    items = emptyList(),
                    nextOffset = null
                )
            )
        }
        fetchReplyThread(
            subject = subject,
            rootRpid = thread.rootRpid,
            rpid = thread.root.rpid,
            sort = sort,
            offset = "",
            append = false
        )
    }

    fun toggleReplyLike(reply: CommentReply) {
        val state = _uiState.value
        val subject = state.subject ?: return
        val rpid = reply.rpid
        if (rpid <= 0L || rpid in state.busyReplyIds) return
        if (state.currentMid <= 0L) {
            _msg.tryEmit("请先登录")
            return
        }
        val original = replyLikes[rpid] ?: reply.likeState()
        val next = original.toggled()
        val session = replyLikeSession
        pendingReplyLikes[rpid] = original
        replyLikes[rpid] = next
        _uiState.update {
            it.copy(busyReplyIds = it.busyReplyIds + rpid).withReplyLikes(mapOf(rpid to next))
        }
        fun isCurrent(): Boolean = session == replyLikeSession
        fun rollback() {
            if (!isCurrent()) return
            replyLikes[rpid] = original
            _uiState.update { it.withReplyLikes(mapOf(rpid to original)) }
        }
        viewModelScope.launch {
            try {
                repo.setReplyLiked(subject, rpid, next.isLiked)
            } catch (error: CancellationException) {
                rollback()
                throw error
            } catch (error: Exception) {
                if (isCurrent()) {
                    rollback()
                    _msg.tryEmit(error.message?.takeIf(String::isNotBlank) ?: "点赞操作失败，请重试")
                }
            } finally {
                if (isCurrent()) {
                    pendingReplyLikes.remove(rpid)
                    _uiState.update { it.copy(busyReplyIds = it.busyReplyIds - rpid) }
                }
            }
        }
    }

    fun translateReply(rpid: Long) {
        val state = _uiState.value
        val subject = state.subject ?: return
        if (rpid in state.busyReplyIds) return
        val callId = reqId
        _uiState.update {
            it.copy(busyReplyIds = it.busyReplyIds + rpid)
        }
        viewModelScope.launch {
            val result = runCatching {
                repo.fetchTranslatedReply(subject, rpid)
            }
            ensureActive()
            if (callId != reqId || _uiState.value.subject != subject) return@launch
            _uiState.update {
                it.copy(busyReplyIds = it.busyReplyIds - rpid)
            }
            result.fold(
                onSuccess = { translated ->
                    when {
                        translated == null -> _msg.tryEmit("评论已不存在")
                        translated.isBlank() -> _msg.tryEmit("切换语言为英文以支持中文翻译") // TODO:支持动态 x-bili-locale-bin, 从而实现汉译英汉,英译日等
                        else -> {
                            _uiState.update { it.withReplyTranslation(rpid, translated) }
                        }
                    }
                },
                onFailure = { err ->
                    _msg.tryEmit(err.message ?: "评论翻译失败")
                }
            )
        }
    }

    fun checkReply(rpid: Long) {
        val state = _uiState.value
        val subject = state.subject ?: return
        if (rpid in state.busyReplyIds) return
        val callId = reqId
        _uiState.update {
            it.copy(
                busyReplyIds = it.busyReplyIds + rpid,
                replyCheckDialogText = null
            )
        }
        viewModelScope.launch {
            val result = runCatching {
                repo.fetchReplyInfo(rpid)
            }
            ensureActive()
            if (callId != reqId || _uiState.value.subject != subject) return@launch
            _uiState.update {
                it.copy(busyReplyIds = it.busyReplyIds - rpid)
            }
            result.fold(
                onSuccess = { reply ->
                    _uiState.update {
                        it.copy(
                            replyCheckDialogText = if (reply == null) {
                                "评论不可见"
                            } else {
                                "评论正常"
                            }
                        )
                    }
                },
                onFailure = { err ->
                    _msg.tryEmit(err.message ?: "评论检查失败")
                }
            )
        }
    }

    fun deleteReply(reply: CommentReply) {
        val state = _uiState.value
        val subject = state.subject ?: return
        if (reply.rpid in state.busyReplyIds) return
        val callId = reqId
        _uiState.update {
            it.copy(busyReplyIds = it.busyReplyIds + reply.rpid)
        }
        viewModelScope.launch {
            val result = runCatching {
                repo.deleteReply(subject, reply.rpid)
            }
            ensureActive()
            if (callId != reqId || _uiState.value.subject != subject) return@launch
            _uiState.update {
                it.copy(busyReplyIds = it.busyReplyIds - reply.rpid)
            }
            result.fold(
                onSuccess = {
                    _uiState.update { cur -> removeDeletedReply(cur, reply) }
                    _msg.tryEmit("评论已删除")
                },
                onFailure = { err ->
                    _msg.tryEmit(err.message ?: "删除评论失败")
                }
            )
        }
    }

    fun openEditor() {
        val state = _uiState.value
        if (state.subject == null) return
        if (state.currentMid <= 0L) {
            _msg.tryEmit("请先登录")
            return
        }
        showEditor(
            target = state.conversationPane?.let { conversation ->
                CommentEditorTarget(
                    rootRpid = conversation.rootRpid,
                    parentRpid = conversation.selectedReply.rpid,
                    parentName = conversation.selectedReply.user.name.ifBlank { null }
                )
            } ?: state.threadPane?.let { thread ->
                CommentEditorTarget(
                    rootRpid = thread.rootRpid,
                    parentRpid = thread.root.rpid,
                    parentName = thread.root.user.name.ifBlank { null }
                )
            } ?: CommentEditorTarget()
        )
    }

    fun replyTo(reply: CommentReply) {
        val state = _uiState.value
        if (state.subject == null) return
        if (state.currentMid <= 0L) {
            _msg.tryEmit("请先登录")
            return
        }
        showEditor(
            target = replyTarget(state, reply)
        )
    }

    fun dismissEditor() {
        val editor = _editorState.value
        if (editor.loading || editor.uploading || !editor.visible) return
        mentionJob?.cancel()
        _editorState.update {
            it.copy(
                visible = false,
                target = CommentEditorTarget(),
                panel = CommentEditorPanel.Keyboard,
                mentionPicker = CommentMentionPickerState()
            )
        }
    }

    fun dismissReplyCheckDialog() {
        if (_uiState.value.replyCheckDialogText == null) return
        _uiState.update {
            it.copy(replyCheckDialogText = null)
        }
    }

    fun updateEditorInput(value: TextFieldValue) {
        val previous = _editorState.value
        if (previous.loading || previous.uploading) return
        val nextMentions = reconcileCommentMentions(previous.input.text, value.text, previous.mentions)
        _editorState.update {
            val next = it.copy(
                input = value,
                mentions = nextMentions
            )
            if (previous.panel == CommentEditorPanel.Mentions) next.updateMentionQuery() else next
        }
        if (previous.panel == CommentEditorPanel.Mentions) {
            val next = _editorState.value
            if (next.panel != CommentEditorPanel.Mentions) {
                mentionJob?.cancel()
            } else if (next.mentionPicker.query != previous.mentionPicker.query) {
                searchEditorMentions(next.mentionPicker.query)
            }
            return
        }
        if (shouldOpenCommentMentionPicker(previous.input, value, nextMentions)) {
            openMentionPicker()
        }
    }

    fun showEditorKeyboard() {
        mentionJob?.cancel()
        _editorState.update { it.copy(panel = CommentEditorPanel.Keyboard, mentionPicker = CommentMentionPickerState()) }
    }

    internal fun onEditorAction(action: CommentEditorAction) {
        when (action) {
            CommentEditorAction.ShowKeyboard -> showEditorKeyboard()
            CommentEditorAction.ToggleEmotes -> toggleEditorEmotes()
            CommentEditorAction.ReloadEmotes -> loadEditorEmotes(force = true)
            CommentEditorAction.DeleteText -> deleteEditorText()
            CommentEditorAction.OpenMentions -> openMentionPicker()
            is CommentEditorAction.SelectPackage -> selectEditorEmotePackage(action.id)
            is CommentEditorAction.InsertEmote -> insertEditorEmote(action.emote)
            is CommentEditorAction.SearchMentions -> searchEditorMentions(action.query)
            is CommentEditorAction.InsertMention -> insertEditorMention(action.user)
        }
    }

    fun toggleEditorEmotes() {
        val editor = _editorState.value
        if (editor.loading || editor.uploading) return
        if (editor.panel == CommentEditorPanel.Emotes) {
            showEditorKeyboard()
        } else {
            mentionJob?.cancel()
            _editorState.update { it.copy(panel = CommentEditorPanel.Emotes) }
            loadEditorEmotes()
        }
    }

    fun loadEditorEmotes(force: Boolean = false) {
        if (emoteJob?.isActive == true) return
        val editor = _editorState.value
        if (!force && editor.emotes.packages.isNotEmpty()) return
        val mid = _uiState.value.currentMid
        _editorState.update { it.copy(emotes = it.emotes.copy(loading = true, error = null)) }
        emoteJob = viewModelScope.launch {
            try {
                val packages = emoteRepo.fetchPackages(force)
                ensureActive()
                if (_uiState.value.currentMid != mid) return@launch
                _editorState.update {
                    it.copy(emotes = it.emotes.copy(
                        loading = false,
                        packages = packages,
                        recent = emoteRepo.recent(packages),
                        selectedPackageId = it.emotes.selectedPackageId.takeIf { selected ->
                            selected == -1L || packages.any { pkg -> pkg.id == selected }
                        } ?: packages.first().id
                    ))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _editorState.update { it.copy(emotes = it.emotes.copy(loading = false, error = error.message ?: "表情加载失败")) }
            }
        }
    }

    fun selectEditorEmotePackage(id: Long) {
        _editorState.update { it.copy(emotes = it.emotes.copy(selectedPackageId = id)) }
    }

    fun insertEditorEmote(emote: CommentEmote) {
        val editor = _editorState.value
        if (editor.loading || editor.uploading || !emote.available) return
        val recent = emoteRepo.updatedRecent(emote, editor.emotes.recent)
        _editorState.update {
            it.replaceSelection(emote.text).copy(emotes = it.emotes.copy(recent = recent))
        }
        recentWrites.trySend(_uiState.value.currentMid to recent)
    }

    fun deleteEditorText() {
        _editorState.update { if (it.loading || it.uploading) it else it.deleteBeforeCursor() }
    }

    fun openMentionPicker() {
        val editor = _editorState.value
        if (editor.loading || editor.uploading) return
        _editorState.update { it.startMentionPicker() }
        searchEditorMentions(_editorState.value.mentionPicker.query)
    }

    fun searchEditorMentions(query: String) {
        mentionJob?.cancel()
        val mid = _uiState.value.currentMid
        _editorState.update { it.copy(mentionPicker = it.mentionPicker.copy(
            query = query, loading = true, error = null, groups = emptyList()
        )) }
        mentionJob = viewModelScope.launch {
            if (query.isNotBlank()) delay(250L)
            try {
                val groups = repo.searchMentionUsers(query)
                ensureActive()
                if (_uiState.value.currentMid != mid || _editorState.value.panel != CommentEditorPanel.Mentions) return@launch
                _editorState.update { it.copy(mentionPicker = it.mentionPicker.copy(loading = false, groups = groups)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _editorState.update { it.copy(mentionPicker = it.mentionPicker.copy(loading = false, error = error.message ?: "用户搜索失败")) }
            }
        }
    }

    fun insertEditorMention(user: CommentUser) {
        val editor = _editorState.value
        if (editor.loading || editor.uploading || user.mid <= 0L || user.name.isBlank()) return
        mentionJob?.cancel()
        _editorState.update { it.insertMention(user) }
    }

    fun addImages(uris: List<Uri>) {
        _editorState.update {
            it.copy(selectedImageUris = (it.selectedImageUris + uris).distinct().take(COMMENT_EDITOR_MAX_IMAGE_COUNT))
        }
    }

    fun removeImage(index: Int) {
        _editorState.update {
            it.copy(selectedImageUris = it.selectedImageUris.toMutableList().apply {
                if (index in indices) removeAt(index)
            })
        }
    }

    fun submitEditor() {
        val state = _uiState.value
        val subject = state.subject ?: return
        if (state.currentMid <= 0L) {
            _msg.tryEmit("请先登录")
            return
        }
        val editor = _editorState.value
        if (editor.loading || editor.uploading) return
        val text = editor.input.text.trim()
        if (text.isBlank()) {
            _msg.tryEmit("评论内容不能为空")
            return
        }
        val callId = reqId
        val target = editor.target
        val sort = state.threadPane
            ?.takeIf { it.rootRpid == target.rootRpid && target.rootRpid > 0L }
            ?.sort
            ?: state.sort
        _editorState.update {
            it.copy(loading = true)
        }
        viewModelScope.launch {
            val picturesJson = if (editor.selectedImageUris.isNotEmpty()) {
                _editorState.update { it.copy(uploading = true) }
                val result = runCatching {
                    val pics = mutableListOf<JSONObject>()
                    editor.selectedImageUris.forEachIndexed { index, uri ->
                        val prepared = imageHandler.prepare(uri)
                        val resp = repo.uploadImage(prepared.bytes, index, prepared.mimeType)
                        val data = resp.getJSONObject("data")
                        pics.add(JSONObject().apply {
                            put("ai_gen_pic", data.optInt("ai_gen_pic", 0))
                            put("img_height", data.getInt("image_height"))
                            put("img_size", data.getDouble("img_size"))
                            put("img_src", data.getString("image_url"))
                            put("img_width", data.getInt("image_width"))
                        })
                    }
                    JSONArray(pics).toString().replace("\\/", "/")
                }
                _editorState.update { it.copy(uploading = false) }
                if (callId != reqId || _uiState.value.subject != subject) return@launch
                result.fold(
                    onSuccess = { json -> json },
                    onFailure = { err ->
                        _editorState.update { it.copy(loading = false) }
                        _msg.tryEmit(err.message ?: "图片上传失败")
                        return@launch
                    }
                )
            } else {
                null
            }
            val publishResult = runCatching {
                repo.publishReply(
                    subject = subject,
                    message = text,
                    rootRpid = target.rootRpid,
                    parentRpid = target.parentRpid,
                    sort = sort,
                    pictures = picturesJson,
                    mentions = editor.mentionIds()
                )
            }
            if (callId != reqId || _uiState.value.subject != subject) return@launch
            publishResult.fold(
                onSuccess = { published ->
                    _editorState.value = CommentEditorState()
                    _uiState.update {
                        insertPublishedReply(
                            state = it,
                            target = target,
                            reply = published.copy(
                                emotes = (published.emotes + editor.emotes.packages.flatMap { pkg ->
                                    pkg.emotes.filter { emote -> emote.url.isNotBlank() && text.contains(emote.text) }
                                }).distinctBy { it.text },
                                mentions = (published.mentions + editor.mentions.map { it.user }).distinctBy { it.mid }
                            )
                        )
                    }
                    _msg.tryEmit(if (target.isReply) "回复已发送" else "评论已发送")
                },
                onFailure = { err ->
                    _editorState.update {
                        it.copy(loading = false)
                    }
                    _msg.tryEmit(err.message ?: "发送评论失败")
                }
            )
        }
    }

    private fun refresh(
        subject: CommentSubject,
        sort: CommentSort
    ) {
        pageJob?.cancel()
        threadJob?.cancel()
        cancelConversationRequest()
        replyLikes.keys.retainAll(pendingReplyLikes.keys)
        val callId = reqId + 1L
        reqId = callId
        val currentMid = _uiState.value.currentMid
        _uiState.value = CommentUiState(
            subject = subject,
            currentMid = currentMid,
            loading = true,
            busyReplyIds = pendingReplyLikes.keys.toSet(),
            sort = sort
        )
        pageJob = viewModelScope.launch {
            val result = runCatching {
                repo.fetchMainPage(
                    subject = subject,
                    sort = sort
                )
            }
            ensureActive()
            if (callId != reqId) return@launch
            result.fold(
                onSuccess = { page ->
                    _uiState.update {
                        page.toUiState(currentMid = it.currentMid)
                            .copy(busyReplyIds = it.busyReplyIds)
                            .withReplyLikes(replyLikes)
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            loading = false,
                            error = err.message ?: "加载评论失败"
                        )
                    }
                }
            )
        }
    }

    private fun resetReplyLikes() {
        val pending = pendingReplyLikes.toMap()
        replyLikeSession += 1L
        replyLikes.clear()
        pendingReplyLikes.clear()
        _uiState.update {
            it.withReplyLikes(pending).copy(busyReplyIds = it.busyReplyIds - pending.keys)
        }
    }

    private fun cancelConversationRequest() {
        conversationJob?.cancel()
        conversationJob = null
    }

    private fun fetchConversation(
        subject: CommentSubject,
        rootRpid: Long,
        dialogRpid: Long,
        offset: String,
        append: Boolean
    ) {
        cancelConversationRequest()
        conversationJob = viewModelScope.launch {
            val result = runCatching {
                repo.fetchReplyConversation(subject, rootRpid, dialogRpid, offset)
            }
            ensureActive()
            _uiState.update { current ->
                val conversation = current.conversationPane
                    ?.takeIf { it.rootRpid == rootRpid && it.dialogRpid == dialogRpid }
                    ?: return@update current
                result.fold(
                    onSuccess = { page ->
                        current.copy(
                            conversationPane = conversation.withPage(
                                page = page.copy(items = page.items.withReplyLikes(replyLikes)),
                                append = append,
                                knownReplies = current.threadPane?.let { listOf(it.root) + it.items }.orEmpty()
                            )
                        )
                    },
                    onFailure = { error ->
                        val message = error.message ?: if (append) "加载更多对话失败" else "加载对话失败"
                        current.copy(
                            conversationPane = conversation.copy(
                                loading = false,
                                loadingMore = false,
                                error = if (append) conversation.error else message,
                                loadMoreError = if (append) message else null
                            )
                        )
                    }
                )
            }
        }
    }

    private fun fetchReplyThread(
        subject: CommentSubject,
        rootRpid: Long,
        rpid: Long,
        sort: CommentSort,
        offset: String,
        append: Boolean
    ) {
        threadJob?.cancel()
        threadJob = viewModelScope.launch {
            val result = runCatching {
                repo.fetchReplyDetail(
                    subject = subject,
                    rootRpid = rootRpid,
                    rpid = rpid,
                    sort = sort,
                    offset = offset
                )
            }
            ensureActive()
            result.fold(
                onSuccess = { page ->
                    _uiState.update { cur ->
                        val thread = cur.threadPane
                            ?.takeIf {
                                it.rootRpid == rootRpid && it.root.rpid == rpid && it.sort == sort
                            }
                            ?: return@update cur
                        val pageItems = page.items.withReplyLikes(replyLikes)
                        val items = if (append) {
                            mergeReplies(thread.items, pageItems)
                        } else {
                            val curMap = thread.items.associateBy { it.rpid }
                            pageItems.mapChanged { it.withTranslation(curMap[it.rpid]?.translatedMessage) }
                        }
                        cur.copy(
                            threadPane = thread.copy(
                                root = page.root.withTranslation(thread.root.translatedMessage).withReplyLikes(replyLikes),
                                count = page.count,
                                sort = page.sort,
                                canSwitchSort = page.canSwitchSort,
                                loading = false,
                                loadingMore = false,
                                error = null,
                                loadMoreError = null,
                                items = items,
                                nextOffset = page.nextOffset
                            )
                        )
                    }
                },
                onFailure = { err ->
                    val msg = err.message ?: if (append) {
                        "加载更多回复失败"
                    } else {
                        "加载回复失败"
                    }
                    _uiState.update { cur ->
                        val thread = cur.threadPane
                            ?.takeIf {
                                it.rootRpid == rootRpid && it.root.rpid == rpid && it.sort == sort
                            }
                            ?: return@update cur
                        cur.copy(
                            threadPane = if (append) {
                                thread.copy(
                                    loading = false,
                                    loadingMore = false,
                                    loadMoreError = msg
                                )
                            } else {
                                thread.copy(
                                    loading = false,
                                    loadingMore = false,
                                    error = msg
                                )
                            }
                        )
                    }
                }
            )
        }
    }

    private fun showEditor(target: CommentEditorTarget) {
        _editorState.update {
            if (it.loading) return@update it
            it.copy(
                visible = true,
                target = target,
                panel = CommentEditorPanel.Keyboard
            )
        }
        if (_editorState.value.visible) loadEditorEmotes()
    }

    private fun replyTarget(
        state: CommentUiState,
        reply: CommentReply
    ): CommentEditorTarget {
        return CommentEditorTarget(
            rootRpid = state.conversationPane?.rootRpid ?: state.threadPane?.rootRpid ?: reply.rpid,
            parentRpid = reply.rpid,
            parentName = reply.user.name.ifBlank { null }
        )
    }

    private fun CommentPage.toUiState(currentMid: Long): CommentUiState {
        return CommentUiState(
            subject = subject,
            currentMid = currentMid,
            loading = false,
            count = count,
            sort = sort,
            canSwitchSort = canSwitchSort,
            items = items,
            nextOffset = nextOffset
        )
    }

    private fun mergeReplies(
        current: List<CommentReply>,
        append: List<CommentReply>
    ): List<CommentReply> {
        if (current.isEmpty()) return append
        if (append.isEmpty()) return current
        val items = LinkedHashMap<Long, CommentReply>(current.size + append.size)
        current.forEach { reply -> items[reply.rpid] = reply }
        append.forEach { reply ->
            val cur = items[reply.rpid]
            items[reply.rpid] = if (cur == null) {
                reply
            } else {
                reply.withTranslation(cur.translatedMessage)
            }
        }
        return items.values.toList()
    }

    private fun insertPublishedReply(
        state: CommentUiState,
        target: CommentEditorTarget,
        reply: CommentReply
    ): CommentUiState {
        val conversation = state.conversationPane?.takeIf {
            it.rootRpid == target.rootRpid &&
                (it.selectedReply.rpid == target.parentRpid || it.items.any { item -> item.rpid == target.parentRpid })
        }
        val published = reply.copy(
            rootRpid = reply.rootRpid.takeIf { it > 0L } ?: target.rootRpid,
            parentRpid = reply.parentRpid.takeIf { it > 0L } ?: target.parentRpid,
            dialogRpid = reply.dialogRpid.takeIf { it > 0L } ?: conversation?.dialogRpid ?: 0L
        )
        val next = insertPublishedReplyInThread(state, target, published)
        return next.copy(conversationPane = next.conversationPane?.withPublishedReply(published))
    }

    private fun insertPublishedReplyInThread(
        state: CommentUiState,
        target: CommentEditorTarget,
        reply: CommentReply
    ): CommentUiState {
        val nextCount = state.count + 1L
        if (!target.isReply) {
            val insertIndex = state.items.indexOfFirst { it.topLabel == null }
                .let { index -> if (index >= 0) index else state.items.size }
            return state.copy(
                count = nextCount,
                items = state.items.toMutableList().apply {
                    add(insertIndex, reply)
                }
            )
        }

        val thread = state.threadPane
        if (thread != null && thread.rootRpid == target.rootRpid) {
            val nextRoot = thread.root.copy(
                replyCount = thread.root.replyCount + 1L
            )
            val insertIndex = if (target.parentRpid == target.rootRpid) {
                0
            } else {
                (thread.items.indexOfFirst { it.rpid == target.parentRpid } + 1).coerceAtLeast(0)
            }
            return state.copy(
                count = nextCount,
                items = state.items.map { item ->
                    if (item.rpid == thread.rootRpid) {
                        nextRoot.copy(previewReplies = item.previewReplies)
                    } else {
                        item
                    }
                },
                threadPane = thread.copy(
                    root = nextRoot,
                    count = thread.count + 1L,
                    items = thread.items.toMutableList().apply {
                        add(insertIndex.coerceAtMost(size), reply)
                    }
                )
            )
        }

        return state.copy(
            count = nextCount,
            items = state.items.map { item ->
                if (item.rpid == target.rootRpid) {
                    item.copy(
                        replyCount = item.replyCount + 1L
                    )
                } else {
                    item
                }
            }
        )
    }

    private fun removeDeletedReply(
        state: CommentUiState,
        reply: CommentReply
    ): CommentUiState {
        val next = removeDeletedReplyInThread(state, reply)
        val conversation = next.conversationPane ?: return next
        if (reply.rpid == conversation.rootRpid) return next.copy(conversationPane = null)
        val updated = conversation.withoutReply(reply.rpid)
        return next.copy(
            conversationPane = updated.takeUnless {
                it.items.isEmpty() && !it.hasMore && !it.loading && it.error == null
            }
        )
    }

    private fun removeDeletedReplyInThread(
        state: CommentUiState,
        reply: CommentReply
    ): CommentUiState {
        val thread = state.threadPane
        if (thread != null && thread.root.rpid != reply.rpid) {
            val nextThreadItems = thread.items.filterNot { it.rpid == reply.rpid }
            if (nextThreadItems.size != thread.items.size || state.conversationPane?.items?.any { it.rpid == reply.rpid } == true) {
                val nextRoot = thread.root.copy(
                    replyCount = (thread.root.replyCount - 1L).coerceAtLeast(0L)
                )
                return state.copy(
                    count = (state.count - 1L).coerceAtLeast(0L),
                    items = state.items.map { item ->
                        if (item.rpid == thread.rootRpid) {
                            nextRoot.copy(
                                previewReplies = item.previewReplies.filterNot { it.rpid == reply.rpid }
                            )
                        } else {
                            item
                        }
                    },
                    threadPane = thread.copy(
                        root = nextRoot,
                        count = (thread.count - 1L).coerceAtLeast(0L),
                        items = nextThreadItems
                    )
                )
            }
        }

        val nextItems = state.items.filterNot { it.rpid == reply.rpid }
        val removedFromMain = nextItems.size != state.items.size
        val isThreadRoot = thread?.root?.rpid == reply.rpid
        if (!removedFromMain && !isThreadRoot) return state
        return state.copy(
            count = (state.count - 1L).coerceAtLeast(0L),
            items = nextItems,
            threadPane = if (isThreadRoot) null else thread
        )
    }
}
