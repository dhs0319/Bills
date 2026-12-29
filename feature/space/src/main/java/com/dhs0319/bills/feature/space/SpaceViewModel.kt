package com.dhs0319.bills.feature.space

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.dynamic.DynamicRepository
import com.dhs0319.bills.core.model.DynamicCursor
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.SpaceCategory
import com.dhs0319.bills.core.model.SpaceOpus
import com.dhs0319.bills.core.model.SpacePlaylist
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.SpaceRouteTool
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoQueuePage
import com.dhs0319.bills.core.space.SpaceRepository
import com.dhs0319.bills.feature.space.navigation.SPACE_FROM_ARG
import com.dhs0319.bills.feature.space.navigation.SPACE_FROM_VIEW_AID_ARG
import com.dhs0319.bills.feature.space.navigation.SPACE_MID_ARG
import com.dhs0319.bills.feature.space.navigation.SPACE_NAME_ARG
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class SpaceViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: SpaceRepository,
    private val dynamicRepo: DynamicRepository,
    private val authRepo: AuthRepository
) : ViewModel() {
    private val route = SpaceRoute(
        mid = savedStateHandle[SPACE_MID_ARG] ?: 0L,
        name = savedStateHandle.get<String>(SPACE_NAME_ARG)?.takeIf(String::isNotBlank),
        from = savedStateHandle[SPACE_FROM_ARG] ?: SpaceRouteTool.FROM_DEFAULT,
        fromViewAid = savedStateHandle.get<Long>(SPACE_FROM_VIEW_AID_ARG)?.takeIf { it > 0 }
    )
    private val state = MutableStateFlow(SpaceUiState())
    val uiState = state.asStateFlow()
    private val videoPages = SpacePages<SpaceVideo, Pair<Long, Long>> { it.aid to it.cid }
    private val dynamicPages = SpacePages<DynamicItem, String> { it.id }
    private val collectionPages = SpaceCollectionPages()
    private val collectionVideoPages = SpacePages<SpaceVideo, Long> { it.aid }
    private val opusPages = SpacePages<SpaceOpus, String> { it.id }
    private var collectionPage = 1
    private var collectionVideoCursor: Long? = null
    private var collectionRequest: Job? = null
    private var opusOffset = ""
    private var cursor = DynamicCursor()
    private var videoRequest: Job? = null
    private var playlistRequest: Job? = null
    private var resumeRequest: Job? = null
    private var refreshAfterPlayback = false
    private var viewer = 0L
    private var sessionInitialized = false
    private val activeRequests = mutableSetOf<Job>()

    init {
        viewModelScope.launch {
            authRepo.sessionMids.collect { mid ->
                if (!sessionInitialized) {
                    sessionInitialized = true
                    viewer = mid
                    return@collect
                }
                viewer = mid
                cancelAccountRequests()
                resetAccountPaging()
                refreshAfterPlayback = true
                loadHome()
            }
        }
        loadHome()
    }

    private fun resetAccountPaging() {
        collectionPage = 1
        collectionVideoCursor = null
        opusOffset = ""
        cursor = DynamicCursor()
        videoPages.reset()
        dynamicPages.reset()
        collectionPages.reset()
        collectionVideoPages.reset()
        opusPages.reset()
        state.value = SpaceUiState()
    }

    private fun cancelAccountRequests() {
        activeRequests.toList().forEach(Job::cancel)
        activeRequests.clear()
        collectionRequest = null
        videoRequest = null
        playlistRequest = null
        resumeRequest = null
    }

    private fun loadHome() {
        if (route.mid <= 0 && route.name == null) {
            state.update { it.copy(homeError = "个人空间参数无效") }
            return
        }
        state.update { it.copy(homeError = null) }
        request("加载个人空间失败", { message -> state.update { it.copy(homeError = message) } }) {
            val user = authRepo.currentMidFlow.value
            val home = repo.fetchHome(route)
            if (user != authRepo.currentMidFlow.value) return@request loadHome()
            val profile = home.profile.let {
                if (it.mid > 0) it else it.copy(mid = route.mid)
            }
            viewer = user
            state.value = SpaceUiState(
                header = SpaceHeaderUiState(
                    profile = profile,
                    bannerUrl = home.bannerUrl,
                    nightBannerUrl = home.nightBannerUrl,
                    isLogin = user > 0,
                    isSelf = user > 0 && user == profile.mid
                ),
                collections = collectionPages.seed(home.collections, profile),
                resumeAid = home.resumeAid,
                orders = home.orders,
                selectedOrder = home.defaultOrder,
                videos = videoPages.accept(home.videos, profile.mid > 0 && home.hasMore)
            )
            if (state.value.collections.canAutoLoad) loadCollections()
        }
    }

    fun selectSection(section: SpaceSection) {
        cancelPlaylist()
        state.update { it.copy(selectedSection = section) }
        if (section == SpaceSection.DYNAMIC) ensureDynamics()
    }

    fun ensureDynamics() {
        if (state.value.dynamics == null) loadDynamics()
    }

    fun loadCollections() {
        val current = state.value
        val mid = current.header?.profile?.mid ?: return
        val feed = current.collections
        if (feed.loading || (!feed.hasMore && feed.error == null)) return
        state.update { it.copy(collections = feed.copy(loading = true, error = null)) }
        request("加载分类失败", { message ->
            state.update { it.copy(collections = feed.copy(error = message)) }
        }) {
            val page = repo.fetchCollections(mid, collectionPage)
            val collections = collectionPages.accept(page.items, page.hasMore)
            collectionPage++
            state.update { it.copy(collections = collections, category = collectionPages.resolve(it.category)) }
        }
    }

    fun selectCategory(category: SpaceCategory) {
        val current = state.value
        cancelPlaylist()
        state.update { it.openSubmissions(collectionPages.resolve(category)) }
        if (current.category.key == category.key) return
        resetCollectionPages()
        when (category) {
            SpaceCategory.Videos -> Unit
            SpaceCategory.Opuses -> if (current.opuses == null) loadOpuses()
            is SpaceCategory.Collection -> loadCollectionVideos(category)
        }
    }

    private fun resetCollectionPages() {
        collectionRequest?.cancel()
        collectionVideoPages.reset()
        collectionVideoCursor = null
    }

    fun toggleCollectionOrder() {
        val category = state.value.category as? SpaceCategory.Collection ?: return
        resetCollectionPages()
        state.update { it.toggleCollectionOrder() }
        if (state.value.collectionVideos.items.isEmpty()) loadCollectionVideos(category)
    }

    fun onResume() {
        if (state.value.header == null) return
        val user = authRepo.currentMidFlow.value
        if (user != viewer) {
            viewer = user
            resumeRequest?.cancel()
            state.update { it.copy(resumeAid = null) }
            refreshAfterPlayback = true
        }
        if (!refreshAfterPlayback) return
        refreshAfterPlayback = false
        val current = state.value
        val mid = current.header?.profile?.mid ?: return
        if (user <= 0 || mid <= 0) return
        resumeRequest?.cancel()
        resumeRequest = request("刷新继续播放失败", {}) {
            val aid = repo.fetchResumeAid(mid, current.selectedOrder, route.fromViewAid)
            currentCoroutineContext().ensureActive()
            if (authRepo.currentMidFlow.value == user) state.update { it.copy(resumeAid = aid) }
        }
    }

    fun cancelPlaylist() {
        playlistRequest?.cancel()
        playlistRequest = null
        state.update { if (it.preparingPlaylist) it.copy(preparingPlaylist = false) else it }
    }

    fun playAll(onReady: (SpacePlaylist) -> Unit) {
        val current = state.value
        val profile = current.header?.profile ?: return
        val feed = current.activeVideos
        if (current.selectedSection != SpaceSection.SUBMISSIONS || feed.items.isEmpty() || current.preparingPlaylist) return
        val startAid = current.resumeAid?.takeIf { current.canResume && viewer == authRepo.currentMidFlow.value }
        fun open(page: VideoQueuePage) {
            refreshAfterPlayback = current.category == SpaceCategory.Videos
            onReady(
                SpacePlaylist(
                    page = page, ownerName = profile.name, total = current.videoCount,
                    collectionName = (current.category as? SpaceCategory.Collection)?.label,
                    ascending = current.category is SpaceCategory.Collection && current.collectionAscending,
                    startAid = startAid,
                    loadByTime = repo.playlistOrderLoader(profile.mid, current.category is SpaceCategory.Collection)
                )
            )
        }
        when (val category = current.category) {
            SpaceCategory.Opuses -> return
            is SpaceCategory.Collection -> open(repo.collectionQueuePage(
                feed.items, profile.mid, category, collectionVideoCursor, current.collectionAscending
            ))
            SpaceCategory.Videos -> {
                resumeRequest?.cancel()
                if (startAid == null || feed.items.any { it.aid == startAid }) {
                    open(repo.archiveQueuePage(feed.items, feed.hasMore, profile.mid, current.selectedOrder, route.fromViewAid))
                    return
                }
                state.update { it.copy(preparingPlaylist = true) }
                playlistRequest = request("定位上次播放的视频失败", { message ->
                    state.update { it.copy(preparingPlaylist = false, actionMessage = message) }
                }) {
                    val page = repo.fetchArchive(
                        profile.mid, current.selectedOrder, startAid, route.fromViewAid, includeCursor = true
                    )
                    currentCoroutineContext().ensureActive()
                    state.update { it.copy(preparingPlaylist = false) }
                    if (viewer != authRepo.currentMidFlow.value || page.videos.none { it.aid == startAid }) {
                        state.update { it.copy(resumeAid = null, actionMessage = "上次播放的视频不可用，请重新播放") }
                        return@request
                    }
                    open(repo.archiveQueuePage(
                        page.videos, page.hasMore, profile.mid, current.selectedOrder, route.fromViewAid, page.hasPrevious
                    ))
                }
            }
        }
    }

    fun selectOrder(order: String) {
        val current = state.value
        if (order == current.selectedOrder || current.orders.none { it.value == order }) return
        loadVideos(order, replace = true)
    }

    fun retry() {
        val current = state.value
        when {
            current.homeError != null -> loadHome()
            current.selectedSection == SpaceSection.HOME && current.opuses?.error != null -> loadOpuses()
            current.activeFeed?.error != null -> loadPage(current)
        }
    }

    fun loadMore() {
        val current = state.value
        if (current.selectedSection == SpaceSection.HOME) {
            if (current.opuses == null && (current.header?.profile?.articleCount ?: 0) > 0) loadOpuses()
            return
        }
        if (current.activeFeed?.canAutoLoad == true) loadPage(current)
    }

    private fun loadPage(current: SpaceUiState) {
        if (current.showingDynamics) return loadDynamics()
        when (val category = current.category) {
            SpaceCategory.Videos -> loadVideos(current.selectedOrder, replace = current.videos.items.isEmpty())
            SpaceCategory.Opuses -> loadOpuses()
            is SpaceCategory.Collection -> loadCollectionVideos(category)
        }
    }

    private fun loadVideos(order: String, replace: Boolean) {
        val current = state.value
        val mid = current.header?.profile?.mid?.takeIf { it > 0 } ?: return
        if (replace) {
            cancelPlaylist()
            resumeRequest?.cancel()
            videoRequest?.cancel()
            videoPages.reset()
        }
        val user = authRepo.currentMidFlow.value
        val previous = if (replace) emptyList() else current.videos.items
        val after = previous.lastOrNull()?.aid
        val feed = SpaceFeed(items = previous, hasMore = !replace && current.videos.hasMore, loading = true)
        state.update { it.copy(selectedOrder = order, videos = feed, resumeAid = if (replace) null else it.resumeAid) }
        videoRequest = request("加载视频失败", { message ->
            state.update { it.copy(videos = feed.copy(loading = false, error = message)) }
        }) {
            val page = repo.fetchArchive(mid, order, cursorAid = after, fromViewAid = route.fromViewAid)
            currentCoroutineContext().ensureActive()
            val videos = videoPages.accept(page.videos, page.hasMore && page.videos.lastOrNull()?.aid != after)
            state.update {
                it.copy(
                    videos = videos, orders = page.orders.ifEmpty { it.orders },
                    resumeAid = if (replace && user == viewer && user == authRepo.currentMidFlow.value) page.resumeAid else it.resumeAid
                )
            }
        }
    }

    private fun loadCollectionVideos(category: SpaceCategory.Collection) {
        val current = state.value
        val mid = current.header?.profile?.mid ?: return
        val feed = current.collectionVideos.copy(loading = true, error = null)
        state.update { it.copy(collectionVideos = feed) }
        collectionRequest = request("加载合集或系列失败", { message ->
            state.update { it.copy(collectionVideos = feed.copy(loading = false, error = message)) }
        }) {
            val page = repo.fetchCollectionVideos(mid, category, collectionVideoCursor, current.collectionAscending)
            currentCoroutineContext().ensureActive()
            val videos = collectionVideoPages.accept(page.items, page.next != null)
            collectionVideoCursor = page.next.takeIf { videos.hasMore }
            state.update { it.withCollectionVideos(videos.copy(total = page.total ?: feed.total)) }
        }
    }

    private fun loadOpuses() {
        val mid = state.value.header?.profile?.mid ?: return
        if (mid <= 0) {
            state.update { it.copy(opuses = SpaceFeed(error = "无法获取用户 UID")) }
            return
        }
        val previous = state.value.opuses?.items.orEmpty()
        val feed = SpaceFeed(items = previous, loading = true)
        state.update { it.copy(opuses = feed) }
        request("加载图文失败", { message ->
            state.update { it.copy(opuses = feed.copy(loading = false, error = message)) }
        }) {
            val page = repo.fetchOpuses(mid, opusOffset)
            val opuses = opusPages.accept(page.items, page.nextOffset != null)
            page.nextOffset?.let { opusOffset = it }
            state.update { it.copy(opuses = opuses) }
        }
    }

    private fun loadDynamics() {
        val mid = state.value.header?.profile?.mid ?: return
        val previous = state.value.dynamics?.items.orEmpty()
        if (mid <= 0) {
            state.update { it.copy(dynamics = SpaceFeed(error = "无法获取用户 UID")) }
            return
        }
        val feed = SpaceFeed(items = previous, loading = true)
        state.update { it.copy(dynamics = feed) }
        request("加载动态失败", { message ->
            state.update { it.copy(dynamics = feed.copy(loading = false, error = message)) }
        }) {
            val dynamics = dynamicPages.loadNext {
                val page = dynamicRepo.fetchSpace(mid, cursor.page, cursor.historyOffset)
                currentCoroutineContext().ensureActive()
                val offset = page.cursor.historyOffset
                val advanced = offset.isNotBlank() && offset != cursor.historyOffset
                cursor = page.cursor
                dynamicPages.accept(page.items, page.hasMore, continueOnEmpty = advanced)
            }
            state.update { it.copy(dynamics = dynamics) }
        }
    }

    fun toggleFollow() = changeRelation(block = false)
    fun toggleBlock() = changeRelation(block = true)

    private fun changeRelation(block: Boolean) {
        val header = state.value.header?.takeIf { it.canModify } ?: return
        val profile = header.profile
        val target = if (block) -1 else 1
        val enable = profile.relation != target
        state.update { it.copy(header = header.copy(updatingRelation = true)) }
        request("修改关系失败", { message ->
            state.update { it.copy(header = header, actionMessage = message) }
        }) {
            if (block) repo.modifyBlacklist(profile.mid, enable) else repo.modifyRelation(profile.mid, enable)
            val updated = profile.copy(relation = if (enable) target else -999)
            state.update { it.copy(header = header.copy(profile = updated)) }
        }
    }

    fun consumeMessage() = state.update { it.copy(actionMessage = null) }

    private fun request(
        failure: String,
        onError: (String) -> Unit,
        block: suspend () -> Unit
    ): Job {
        lateinit var job: Job
        job = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Logger.e("SpaceViewModel", e) { failure }
                onError(e.message?.takeIf(String::isNotBlank) ?: failure)
            } finally {
                activeRequests.remove(job)
            }
        }
        activeRequests += job
        return job
    }
}
