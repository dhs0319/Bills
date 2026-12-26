package com.dhs0319.bills.core.dynamic

import com.bapis.bilibili.app.dynamic.v1.DynRedReply
import com.bapis.bilibili.app.dynamic.v1.DynRedReq
import com.bapis.bilibili.app.dynamic.v1.TabOffset
import com.bapis.bilibili.app.dynamic.v2.AdParam
import com.bapis.bilibili.app.dynamic.v2.Config
import com.bapis.bilibili.app.dynamic.v2.Description
import com.bapis.bilibili.app.dynamic.v2.DynAllPersonalReply
import com.bapis.bilibili.app.dynamic.v2.DynAllPersonalReq
import com.bapis.bilibili.app.dynamic.v2.DynAllReply
import com.bapis.bilibili.app.dynamic.v2.DynAllReq
import com.bapis.bilibili.app.dynamic.v2.DynSpaceReq
import com.bapis.bilibili.app.dynamic.v2.DynSpaceRsp
import com.bapis.bilibili.app.dynamic.v2.DynamicItem
import com.bapis.bilibili.app.dynamic.v2.FeedSortOptionReq
import com.bapis.bilibili.app.dynamic.v2.LocalIconType
import com.bapis.bilibili.app.dynamic.v2.ModuleAuthor
import com.bapis.bilibili.app.dynamic.v2.ModuleDesc
import com.bapis.bilibili.app.dynamic.v2.ModuleOpusSummary
import com.bapis.bilibili.app.dynamic.v2.ModuleStat
import com.bapis.bilibili.app.dynamic.v2.MdlDynArchive
import com.bapis.bilibili.app.dynamic.v2.MdlDynArticle
import com.bapis.bilibili.app.dynamic.v2.MdlDynDraw
import com.bapis.bilibili.app.dynamic.v2.MdlDynDrawItem
import com.bapis.bilibili.app.dynamic.v2.MdlDynForward
import com.bapis.bilibili.app.dynamic.v2.MdlDynLive
import com.bapis.bilibili.app.dynamic.v2.MdlDynLiveRcmd
import com.bapis.bilibili.app.dynamic.v2.MdlDynUGCSeason
import com.bapis.bilibili.app.dynamic.v2.OpusDetailReq
import com.bapis.bilibili.app.dynamic.v2.OpusDetailResp
import com.bapis.bilibili.app.dynamic.v2.Refresh
import com.bapis.bilibili.app.dynamic.v2.TextNode
import com.bapis.bilibili.app.interfaces.v1.SearchDynamicReply
import com.bapis.bilibili.app.interfaces.v1.SearchDynamicReq
import com.dhs0319.bills.core.common.media.httpsImageUrlOrNull
import com.dhs0319.bills.core.model.DynamicAuthor
import com.dhs0319.bills.core.model.DynamicBody
import com.dhs0319.bills.core.model.CommentEmote
import com.dhs0319.bills.core.model.DynamicCursor
import com.dhs0319.bills.core.model.DynamicForwardItem
import com.dhs0319.bills.core.model.DynamicImage
import com.dhs0319.bills.core.model.DynamicDetail
import com.dhs0319.bills.core.model.DynamicDetailAuthor
import com.dhs0319.bills.core.model.DynamicDetailParagraph
import com.dhs0319.bills.core.model.DynamicItem as DynamicFeedItem
import com.dhs0319.bills.core.model.DynamicPage
import com.dhs0319.bills.core.model.DynamicRefresh
import com.dhs0319.bills.core.model.DynamicStats
import com.dhs0319.bills.core.model.DynamicUpItem
import com.dhs0319.bills.core.model.DynamicUpList
import com.dhs0319.bills.core.model.ImUnreadBadge
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.LiveRouteTool
import com.dhs0319.bills.core.model.SpaceListPage
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.infra.grpc.BiliGrpcClient
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Singleton
class DynamicRepository @Inject constructor(
    private val grpcClient: BiliGrpcClient
) {

    suspend fun fetchUnreadBadge(): ImUnreadBadge = withContext(Dispatchers.IO) {
        val request = DynRedReq.newBuilder()
            .addTabOffset(TabOffset.newBuilder().setTab(ALL_DYNAMICS_TAB))
            .build()
        val reply = grpcClient.call(
            endpoint = UNREAD_ENDPOINT,
            requestBytes = request.toByteArray(),
            parser = DynRedReply.parser(),
            cancelWithCaller = true
        )
        reply.toDynamicUnreadBadge()
    }

    suspend fun fetchAll(
        cursor: DynamicCursor,
        refresh: DynamicRefresh
    ): DynamicPage {
        val reply = grpcClient.call(
            endpoint = ENDPOINT,
            requestBytes = buildRequest(cursor, refresh).toByteArray(),
            parser = DynAllReply.parser(),
            checkLoginOnUnknown = true,
            cancelWithCaller = true
        )
        return withContext(Dispatchers.Default) {
            mapReply(reply, cursor)
        }
    }

    suspend fun fetchUpList(): DynamicUpList? {
        val reply = grpcClient.call(
            endpoint = ENDPOINT,
            requestBytes = buildRequest(DynamicCursor(), DynamicRefresh.NEW).toByteArray(),
            parser = DynAllReply.parser(),
            checkLoginOnUnknown = true,
            cancelWithCaller = true
        )
        return withContext(Dispatchers.Default) { mapUpList(reply) }
    }

    suspend fun markUpVisited(item: DynamicUpItem, footprint: String) {
        require(item.uid > 0L)
        // A non-preloaded personal feed request also updates this UP's read progress.
        val request = DynAllPersonalReq.newBuilder()
            .setHostUid(item.uid)
            .setPage(1)
            .setIsPreload(0)
            .setLocalTime(localTime())
            .setFootprint(footprint)
            .setPersonalExtra(item.personalExtra)
            .build()
        grpcClient.call(
            endpoint = PERSONAL_ENDPOINT,
            requestBytes = request.toByteArray(),
            parser = DynAllPersonalReply.parser()
        )
    }

    // TODO: 考虑后续将动态详情接口从 OpusDetailReq 迁移到 DynDetailReq ???
    suspend fun fetchOpusDetail(opusId: String, opusType: Int = 0): DynamicDetail {
        val req = OpusDetailReq.newBuilder()
            .setOpusTypeValue(opusType)
            .setOid(opusId.toLong())
            .setShareId("dt.opus-detail.0.0.pv")
            .setShareMode(3)
            .setLocalTime(localTime())
            .setConfig(Config.getDefaultInstance())
            .setAdParam(AdParam.getDefaultInstance())
            .setPattern("outer")
            .build()
        val reply = grpcClient.call(
            endpoint = OPUS_DETAIL_ENDPOINT,
            requestBytes = req.toByteArray(),
            parser = OpusDetailResp.parser()
        )
        return withContext(Dispatchers.Default) {
            mapDetail(reply.opusItem)
        }
    }

    suspend fun searchSpace(mid: Long, keyword: String, page: Int): SpaceListPage<DynamicFeedItem> =
        withContext(Dispatchers.Default) {
            val pageSize = 20L
            val request = SearchDynamicReq.newBuilder()
                .setMid(mid).setKeyword(keyword).setPn(page.toLong()).setPs(pageSize)
                .build()
            val reply = grpcClient.call(
                endpoint = "bilibili.app.interface.v1.Space/SearchDynamic",
                requestBytes = request.toByteArray(),
                parser = SearchDynamicReply.parser(),
                cancelWithCaller = true
            )
            val items = reply.dynamicsList.mapNotNull { mapItem(it.dynamic, forSpace = true) }
            SpaceListPage(items, items.isNotEmpty() && page * pageSize < reply.total)
        }

    suspend fun fetchSpace(
        hostUid: Long,
        page: Int,
        historyOffset: String = "",
        from: String = "space"
    ): DynamicPage = withContext(Dispatchers.Default) {
        val req = DynSpaceReq.newBuilder()
            .setHostUid(hostUid)
            .setHistoryOffset(historyOffset)
            .setLocalTime(localTime())
            .setPage(page.toLong())
            .setFrom(from)
            .build()
        val reply = grpcClient.call(
            endpoint = SPACE_ENDPOINT,
            requestBytes = req.toByteArray(),
            parser = DynSpaceRsp.parser(),
            cancelWithCaller = true
        )
        DynamicPage(
            items = reply.listList.mapNotNull { mapItem(it, forSpace = true) },
            upList = null,
            cursor = DynamicCursor(
                historyOffset = reply.historyOffset,
                page = page + 1
            ),
            hasMore = reply.hasMore,
            updateNum = 0L
        )
    }

    private fun mapDetail(opus: com.bapis.bilibili.app.dynamic.v2.OpusItem): DynamicDetail {
        val modules = opus.modulesList
        val author = modules.firstNotNullOfOrNull { module ->
            when {
                module.hasModuleAuthor() -> {
                    val m = module.moduleAuthor
                    val user = m.author
                    DynamicDetailAuthor(
                        mid = m.mid,
                        name = user.name.ifBlank { return@firstNotNullOfOrNull null },
                        face = user.face.blankToNull().httpsImageUrlOrNull(),
                        pubTime = m.ptimeLabelText.blankToNull()
                    )
                }
                module.hasModuleTop() -> {
                    val m = module.moduleTop
                    val user = m.author.author
                    DynamicDetailAuthor(
                        mid = m.author.mid,
                        name = user.name.ifBlank { return@firstNotNullOfOrNull null },
                        face = user.face.blankToNull().httpsImageUrlOrNull(),
                        pubTime = m.author.ptimeLabelText.blankToNull()
                    )
                }
                else -> null
            }
        } ?: DynamicDetailAuthor(mid = 0L, name = "", face = null, pubTime = null)

        val paragraphs = modules.mapNotNull { module ->
            if (!module.hasModuleParagraph()) return@mapNotNull null
            val p = module.moduleParagraph.paragraph
            when (p.paraType.number) {
                1 -> { // TEXT
                    val richText = mapTextNodes(p.text.nodesList)
                    DynamicDetailParagraph(
                        type = DynamicDetailParagraph.TYPE_TEXT,
                        text = richText.text,
                        images = emptyList(),
                        emotes = richText.emotes
                    )
                }
                2 -> { // PICTURES
                    val images = p.pic.pics.itemsList.mapNotNull { img ->
                        img.src.blankToNull().httpsImageUrlOrNull()?.let { url ->
                            DynamicImage(
                                url = url,
                                width = img.width.toInt(),
                                height = img.height.toInt()
                            )
                        }
                    }
                    DynamicDetailParagraph(
                        type = DynamicDetailParagraph.TYPE_PICTURES,
                        text = null,
                        images = images
                    )
                }
                else -> null
            }
        }

        val stats = modules.firstNotNullOfOrNull { module ->
            if (module.hasModuleButtom()) {
                val s = module.moduleButtom.moduleStat
                DynamicStats(
                    repost = s.repost,
                    reply = s.reply,
                    like = s.like
                )
            } else null
        }

        val reply = opus.extend.reply
        return DynamicDetail(
            author = author,
            paragraphs = paragraphs,
            stats = stats,
            replyBizId = reply.replyBizId.takeIf { it > 0L } ?: 0L,
            replyBizType = reply.replyBizType.takeIf { it > 0L } ?: 0L
        )
    }

    private fun buildRequest(
        cursor: DynamicCursor,
        refresh: DynamicRefresh
    ): DynAllReq {
        return DynAllReq.newBuilder()
            .setUpdateBaseline(cursor.updateBaseline)
            .setOffset(cursor.historyOffset)
            .setPage(cursor.page)
            .setRefreshType(refresh.toProto())
            .setAssistBaseline(cursor.assistBaseline)
            .setLocalTime(localTime())
            .setColdStart(if (refresh == DynamicRefresh.NEW && cursor.page == 1) 1 else 0)
            .setReqSortOption(
                FeedSortOptionReq.newBuilder()
                    .setIsColdRefresh(refresh == DynamicRefresh.NEW && cursor.page == 1)
                    .build()
            )
            .build()
    }

    private fun mapReply(
        reply: DynAllReply,
        cursor: DynamicCursor
    ): DynamicPage {
        val list = reply.dynamicList
        return DynamicPage(
            items = list.listList.mapNotNull { mapItem(it, forSpace = false) },
            upList = mapUpList(reply),
            cursor = DynamicCursor(
                historyOffset = list.historyOffset,
                updateBaseline = list.updateBaseline,
                assistBaseline = cursor.assistBaseline,
                page = cursor.page + 1
            ),
            hasMore = list.hasMore,
            updateNum = list.updateNum
        )
    }

    private fun mapUpList(reply: DynAllReply): DynamicUpList? {
        val upList = reply.upList
        val items = upList.listList.mapNotNull { item ->
            val uid = item.uid
            val name = item.name.ifBlank { return@mapNotNull null }
            if (uid <= 0L) return@mapNotNull null
            DynamicUpItem(
                uid = uid,
                name = name,
                face = item.face.blankToNull().httpsImageUrlOrNull(),
                hasUpdate = item.hasUpdate,
                trackId = item.trackId.blankToNull(),
                personalExtra = item.personalExtra
            )
        }
        if (items.isEmpty()) return null
        return DynamicUpList(
            title = upList.title.blankToNull(),
            items = items,
            footprint = upList.footprint
        )
    }

    private fun mapItem(item: DynamicItem, forSpace: Boolean): DynamicFeedItem? {
        val extend = item.extend
        val id = extend.dynIdStr.ifBlank { return null }
        val author = item.modulesList.firstNotNullOfOrNull { module ->
            when {
                module.hasModuleAuthor() -> mapAuthor(module.moduleAuthor)
                module.hasModuleAuthorForward() -> {
                    val info = module.moduleAuthorForward
                    val name = info.titleList.joinToString("") { it.text }.ifBlank { return@firstNotNullOfOrNull null }
                    DynamicAuthor(
                        mid = info.uid,
                        name = name,
                        avatar = info.faceUrl.blankToNull().httpsImageUrlOrNull(),
                        pubAction = info.ptimeLabelText.blankToNull(),
                        pubLocation = null
                    )
                }

                else -> null
            }
        }
        val primaryText = mapPrimaryText(item)
        val desc = primaryText ?: mapExtendDesc(item)
        var stat: DynamicStats? = null
        var topTag: String? = null
        var topic: String? = null
        var comment: String? = null
        for (module in item.modulesList) {
            when {
                module.hasModuleStat() -> stat = mapStats(module.moduleStat)
                module.hasModuleStatForward() && stat == null -> stat = mapStats(module.moduleStatForward)
                !forSpace -> continue
                module.hasModuleTopTag() -> topTag = module.moduleTopTag.tagName.blankToNull() ?: topTag
                module.hasModuleAuthor() && module.moduleAuthor.isTop && topTag == null -> topTag = "置顶"
                module.hasModuleTopic() -> topic = module.moduleTopic.name.blankToNull() ?: topic
                module.hasModuleTopicBrief() && topic == null -> topic = module.moduleTopicBrief.topic.topicName.blankToNull()
                module.hasModuleComment() && comment == null -> {
                    val preview = module.moduleComment.cmtshowitemList.firstOrNull { it.comment.isNotBlank() }
                    if (preview != null) {
                        comment = if (preview.uname.isBlank()) preview.comment else "${preview.uname}：${preview.comment}"
                    }
                }
                module.hasModuleInteraction() && comment == null -> {
                    comment = module.moduleInteraction.interactionitemList
                        .firstOrNull { it.iconType == LocalIconType.local_icon_comment }
                        ?.descList?.joinText { it.text }
                }
            }
        }
        val summary = mapDynamicSummary(item, primaryText, desc, forSpace)
        val spaceRoute = author?.mid?.takeIf { it > 0L }?.let { mid ->
            SpaceRoute(mid = mid, name = author.name)
        }
        return DynamicFeedItem(
            id = id,
            type = item.cardType.name,
            author = author,
            body = summary.body,
            stats = stat,
            publishedText = author?.pubAction,
            desc = desc,
            title = summary.title,
            cover = summary.cover,
            badge = summary.badge,
            videoTarget = summary.videoTarget,
            liveRoute = summary.liveRoute,
            spaceRoute = spaceRoute,
            trackId = extend.trackId.blankToNull(),
            reportFlowData = extend.reportMetricData.blankToNull(),
            canOpen = summary.videoTarget != null || summary.liveRoute != null,
            emotes = mapPrimaryEmotes(item),
            topTag = topTag,
            topic = topic,
            commentPreview = comment,
            mentions = if (forSpace) item.mentionedUsers() else emptyList()
        )
    }

    private fun mapAuthor(author: ModuleAuthor): DynamicAuthor? {
        val user = author.author
        val name = user.name.ifBlank { return null }
        return DynamicAuthor(
            mid = author.mid,
            name = name,
            avatar = user.face.blankToNull().httpsImageUrlOrNull(),
            pubAction = author.ptimeLabelText.blankToNull(),
            pubLocation = author.ptimeLocationText.blankToNull()
        )
    }

    private fun mapDescText(desc: ModuleDesc): String? {
        val text = desc.text.blankToNull()
        if (text != null) return text
        return desc.descList.descriptionText()
    }

    private fun mapDescriptionEmote(description: Description): CommentEmote? {
        if (description.type.number != 9 && description.emojiType.number == 0) return null
        val text = description.text.ifBlank { description.origText }.blankToNull() ?: return null
        val url = description.iconUrl.blankToNull()?.httpsImageUrlOrNull() ?: return null
        return CommentEmote(text, url, description.emojiSize.toLong().takeIf { it > 0L } ?: 1L)
    }

    private fun mapTextNodeEmote(node: TextNode): CommentEmote? {
        if (!node.hasEmote()) return null
        val emote = node.emote
        val text = node.rawText.blankToNull()
            ?: emote.rawText.words.blankToNull()
            ?: return null
        val url = emote.emoteUrl.blankToNull()?.httpsImageUrlOrNull() ?: return null
        return CommentEmote(
            text = text,
            url = url,
            size = emote.emoteWidth.emojiSize.toLong().takeIf { it > 0L } ?: 1L
        )
    }

    private fun mapTextNodes(nodes: List<TextNode>): RichText {
        return RichText(
            text = nodes.joinText { it.rawText },
            emotes = nodes.mapNotNull(::mapTextNodeEmote).distinctBy(CommentEmote::text)
        )
    }

    private fun mapPrimaryEmotes(item: DynamicItem): List<CommentEmote> {
        // Deduplicate across modules in display order. Most posts have no emotes.
        var emotes: MutableMap<String, CommentEmote>? = null
        fun collect(emote: CommentEmote?) {
            if (emote == null) return
            val found = emotes ?: mutableMapOf<String, CommentEmote>().also { emotes = it }
            found.putIfAbsent(emote.text, emote)
        }
        for (module in item.modulesList) {
            when {
                module.hasModuleDesc() -> module.moduleDesc.descList.forEach { collect(mapDescriptionEmote(it)) }
                module.hasModuleParagraph() -> module.moduleParagraph.paragraph.text.nodesList.forEach {
                    collect(mapTextNodeEmote(it))
                }
                module.hasModuleOpusSummary() -> {
                    val opus = module.moduleOpusSummary
                    opus.title.text.nodesList.forEach { collect(mapTextNodeEmote(it)) }
                    opus.summary.text.nodesList.forEach { collect(mapTextNodeEmote(it)) }
                }
            }
        }
        if (emotes == null) item.extend.descList.forEach { collect(mapDescriptionEmote(it)) }
        return emotes?.values?.toList().orEmpty()
    }

    private inline fun <T> List<T>.joinText(value: (T) -> String): String? = when (size) {
        0 -> null
        1 -> value(first()).blankToNull()
        else -> buildString { for (part in this@joinText) append(value(part)) }.blankToNull()
    }

    private fun List<Description>.descriptionText(): String? = joinText { it.text.ifEmpty { it.origText } }

    private fun List<TextNode>.paragraphText(): String? = joinText { it.rawText.ifEmpty { it.link.showText.words } }

    private fun mapExtendDesc(item: DynamicItem): String? =
        item.extend.descList.descriptionText() ?: item.extend.descTextOpus.nodesList.paragraphText()

    private fun mapOpusSummaryTitle(summary: ModuleOpusSummary): String? {
        return summary.title.text.nodesList.paragraphText()
    }

    private fun mapOpusSummaryText(summary: ModuleOpusSummary): String? {
        val title = mapOpusSummaryTitle(summary)
        val text = summary.summary.text.nodesList.paragraphText()
        return when {
            title == null -> text
            text == null -> title
            else -> "$title\n$text"
        }
    }

    private fun mapPrimaryText(item: DynamicItem): String? {
        return item.modulesList.firstNotNullOfOrNull { module ->
            when {
                module.hasModuleDesc() -> mapDescText(module.moduleDesc)
                module.hasModuleParagraph() -> module.moduleParagraph.paragraph.text.nodesList.paragraphText()
                module.hasModuleOpusSummary() -> mapOpusSummaryText(module.moduleOpusSummary)
                else -> null
            }
        }
    }

    private fun mapStats(stat: ModuleStat): DynamicStats {
        return DynamicStats(
            repost = stat.repost,
            reply = stat.reply,
            like = stat.like
        )
    }

    private fun mapDynamicSummary(
        item: DynamicItem, primaryText: String?, desc: String?, forSpace: Boolean
    ): DynamicSummary {
        val dynamicModule = item.modulesList.firstOrNull { it.hasModuleDynamic() }?.moduleDynamic
        if (dynamicModule == null) {
            val opusSummary = item.modulesList.firstOrNull { it.hasModuleOpusSummary() }?.moduleOpusSummary
                ?: item.extend.takeIf { it.hasOpusSummary() }?.opusSummary
            if (opusSummary != null) {
                val title = mapOpusSummaryTitle(opusSummary)
                val summary = mapOpusSummaryText(opusSummary)
                val images = mapImages(opusSummary.coversList)
                return DynamicSummary(
                    body = if (images.isEmpty()) DynamicBody.Text(summary.orEmpty()) else DynamicBody.Draw(summary, images),
                    title = title,
                    cover = images.firstOrNull()?.url
                )
            }
            return DynamicSummary(
                body = DynamicBody.Unknown(mapExtendDesc(item))
            )
        }
        return when {
            dynamicModule.hasDynArchive() -> mapArchive(dynamicModule.dynArchive, item)
            dynamicModule.hasDynDraw() -> mapDraw(dynamicModule.dynDraw, item, primaryText, desc)
            dynamicModule.hasDynArticle() -> mapArticle(dynamicModule.dynArticle, item)
            dynamicModule.hasDynForward() -> mapForward(dynamicModule.dynForward, desc, item.extend.origDescList, forSpace)
            dynamicModule.hasDynCommonLive() -> mapLive(dynamicModule.dynCommonLive, item)
            dynamicModule.hasDynLiveRcmd() -> mapLiveRcmd(dynamicModule.dynLiveRcmd, item)
            dynamicModule.hasDynUgcSeason() -> mapUgcSeason(dynamicModule.dynUgcSeason, item)
            dynamicModule.hasDynChargingArchive() -> mapArchive(dynamicModule.dynChargingArchive.archiveInfo, item)
            else -> DynamicSummary(
                body = DynamicBody.Unknown(mapExtendDesc(item))
            )
        }
    }

    private fun mapArchive(
        archive: MdlDynArchive,
        item: DynamicItem
    ): DynamicSummary {
        val cover = archive.cover.blankToNull().httpsImageUrlOrNull()
        val badge = archive.badgeCategoryList.firstNotNullOfOrNull { it.text.blankToNull() }
            ?: archive.badgeList.firstNotNullOfOrNull { it.text.blankToNull() }
        return DynamicSummary(
            body = DynamicBody.Archive(
                text = mapExtendDesc(item),
                title = archive.title.ifBlank { "视频动态" },
                cover = cover,
                badge = badge,
                coverTexts = listOf(archive.coverLeftText1, archive.coverLeftText2, archive.coverLeftText3)
                    .filter(String::isNotBlank).distinct()
            ),
            title = archive.title.blankToNull(),
            cover = cover,
            badge = badge,
            videoTarget = resolveArchiveTarget(archive, item),
            liveRoute = null
        )
    }

    private fun mapImages(items: List<MdlDynDrawItem>): List<DynamicImage> {
        return items.mapNotNull { image ->
            image.src.blankToNull().httpsImageUrlOrNull()?.let { url ->
                DynamicImage(
                    url = url,
                    width = image.width.toInt(),
                    height = image.height.toInt()
                )
            }
        }
    }

    private fun mapDraw(
        draw: MdlDynDraw,
        item: DynamicItem,
        primaryText: String?,
        desc: String?
    ): DynamicSummary {
        val opusSummary = item.modulesList.firstOrNull { it.hasModuleOpusSummary() }?.moduleOpusSummary
            ?: item.extend.takeIf { it.hasOpusSummary() }?.opusSummary
        val images = mapImages(draw.itemsList.ifEmpty { opusSummary?.coversList.orEmpty() })
        val text = primaryText ?: opusSummary?.let(::mapOpusSummaryText) ?: desc
        return DynamicSummary(
            body = DynamicBody.Draw(
                text = text,
                images = images
            ),
            title = opusSummary?.let(::mapOpusSummaryTitle) ?: text,
            cover = images.firstOrNull()?.url
        )
    }

    private fun mapArticle(
        article: MdlDynArticle,
        item: DynamicItem
    ): DynamicSummary {
        val cover = article.coversList.firstOrNull().blankToNull().httpsImageUrlOrNull()
        return DynamicSummary(
            body = DynamicBody.Article(
                text = mapExtendDesc(item),
                title = article.title.ifBlank { "专栏动态" },
                cover = cover,
                subTitle = article.desc.blankToNull()
            ),
            title = article.title.blankToNull(),
            cover = cover,
            badge = article.label.blankToNull()
        )
    }

    private fun mapUgcSeason(
        season: MdlDynUGCSeason,
        item: DynamicItem
    ): DynamicSummary {
        val cover = season.cover.blankToNull().httpsImageUrlOrNull()
        val badge = season.badgeList.firstNotNullOfOrNull { it.text.blankToNull() }
        return DynamicSummary(
            body = DynamicBody.Archive(
                text = mapExtendDesc(item),
                title = season.title.ifBlank { "视频合集" },
                cover = cover,
                badge = badge,
                coverTexts = listOf(season.coverLeftText1, season.coverLeftText2, season.coverLeftText3)
                    .filter(String::isNotBlank).distinct()
            ),
            title = season.title.blankToNull(),
            cover = cover,
            badge = badge,
            videoTarget = resolveUgcSeasonTarget(season, item)
        )
    }

    private fun mapLive(
        live: MdlDynLive,
        item: DynamicItem
    ): DynamicSummary {
        val roomId = live.id.takeIf { it > 0L }
        val route = roomId?.let {
            LiveRoute(
                roomId = it,
                title = live.title.blankToNull(),
                cover = live.cover.blankToNull().httpsImageUrlOrNull(),
                ownerName = item.extend.upName.blankToNull(),
                onlineText = live.coverLabel.blankToNull(),
                jumpFrom = LiveRouteTool.JUMP_FROM_HOME_RECOMMEND
            )
        }
        return DynamicSummary(
            body = DynamicBody.Live(
                text = mapExtendDesc(item),
                title = live.title.ifBlank { "直播动态" },
                cover = live.cover.blankToNull().httpsImageUrlOrNull(),
                subTitle = live.coverLabel.blankToNull() ?: live.coverLabel2.blankToNull(),
                badge = live.badge.text.blankToNull()
            ),
            title = live.title.blankToNull(),
            cover = live.cover.blankToNull().httpsImageUrlOrNull(),
            badge = live.badge.text.blankToNull(),
            liveRoute = route
        )
    }

    private fun mapLiveRcmd(
        live: MdlDynLiveRcmd,
        item: DynamicItem
    ): DynamicSummary {
        val content = live.content.blankToNull() ?: return DynamicSummary(
            body = DynamicBody.Unknown(mapExtendDesc(item))
        )
        val info = runCatching {
            JSONObject(content).optJSONObject("live_play_info")
        }.getOrNull() ?: return DynamicSummary(
            body = DynamicBody.Unknown(mapExtendDesc(item))
        )
        val roomId = info.optLong("room_id").takeIf { it > 0L }
        val title = info.optString("title").blankToNull()
        val cover = info.optString("cover").blankToNull().httpsImageUrlOrNull()
        val onlineText = info.optLong("online")
            .takeIf { it > 0L }
            ?.toString()
            ?.plus("人看")
        val ownerName = item.extend.upName.blankToNull()
        return DynamicSummary(
            body = DynamicBody.Live(
                text = mapExtendDesc(item),
                title = title ?: "直播动态",
                cover = cover,
                subTitle = info.optString("area_name").blankToNull(),
                badge = info.optString("parent_area_name").blankToNull()
            ),
            title = title,
            cover = cover,
            badge = info.optString("parent_area_name").blankToNull(),
            liveRoute = roomId?.let {
                LiveRoute(
                    roomId = it,
                    title = title,
                    cover = cover,
                    ownerName = ownerName,
                    onlineText = onlineText,
                    jumpFrom = LiveRouteTool.JUMP_FROM_HOME_RECOMMEND
                )
            }
        )
    }

    private fun mapForward(
        forward: MdlDynForward,
        desc: String?,
        originalDescriptions: List<Description>,
        forSpace: Boolean
    ): DynamicSummary {
        val origin = forward.item
        val author = origin.modulesList.firstNotNullOfOrNull { module ->
            when {
                module.hasModuleAuthor() -> {
                    val info = module.moduleAuthor
                    SpaceRoute(info.mid.takeIf { it > 0 } ?: info.author.mid, info.author.name.blankToNull())
                }
                module.hasModuleAuthorForward() -> {
                    val info = module.moduleAuthorForward
                    SpaceRoute(info.uid, info.titleList.joinToString("") { it.text }.blankToNull())
                }
                else -> null
            }
        }
        val originDesc = mapPrimaryText(origin) ?: mapExtendDesc(origin) ?: originalDescriptions.descriptionText()
        val originDynamic = origin.modulesList.firstOrNull { it.hasModuleDynamic() }?.moduleDynamic
        // Reuse the original media mapping without recursing into nested forwards.
        val media = when {
            originDynamic?.hasDynArchive() == true -> mapArchive(originDynamic.dynArchive, origin)
            originDynamic?.hasDynChargingArchive() == true -> mapArchive(originDynamic.dynChargingArchive.archiveInfo, origin)
            originDynamic?.hasDynUgcSeason() == true -> mapUgcSeason(originDynamic.dynUgcSeason, origin)
            originDynamic?.hasDynArticle() == true -> mapArticle(originDynamic.dynArticle, origin)
            originDynamic?.hasDynCommonLive() == true -> mapLive(originDynamic.dynCommonLive, origin)
            else -> null
        }
        val originCover = media?.cover ?: originDynamic?.dynDraw?.itemsList?.firstOrNull()?.src
            .blankToNull().httpsImageUrlOrNull()
        return DynamicSummary(
            body = DynamicBody.Forward(
                text = desc,
                origin = DynamicForwardItem(
                    authorName = author?.name ?: origin.extend.upName.blankToNull(),
                    authorMid = author?.mid?.takeIf { it > 0 } ?: origin.extend.uid.coerceAtLeast(0L),
                    bodyText = originDesc,
                    title = media?.title,
                    cover = originCover,
                    badge = media?.badge,
                    emotes = mapPrimaryEmotes(origin),
                    coverTexts = (media?.body as? DynamicBody.Archive)?.coverTexts.orEmpty(),
                    mentions = if (forSpace) origin.mentionedUsers(originalDescriptions) else emptyList()
                )
            ),
            title = media?.title,
            cover = originCover,
            badge = media?.badge,
            videoTarget = media?.videoTarget,
            liveRoute = media?.liveRoute
        )
    }

    private fun resolveArchiveTarget(
        archive: MdlDynArchive,
        item: DynamicItem
    ): VideoTarget? {
        return when {
            archive.ispgc || archive.episodeid > 0L || archive.pgcseasonid > 0L -> {
                val epId = archive.episodeid.takeIf { it > 0L }
                epId?.let { ep ->
                    VideoTarget.Pgc(
                        epId = ep,
                        seasonId = archive.pgcseasonid.takeIf { id -> id > 0L },
                        subType = archive.subtype.takeIf { subType -> subType > 0 },
                        src = dynamicVideoSrc(item, archive.title, archive.cover)
                    )
                }
            }

            else -> {
                val aid = archive.avid.takeIf { it > 0L }
                val cid = archive.cid.takeIf { it > 0L }
                if (aid != null && cid != null) {
                    VideoTarget.Ugc(
                        aid = aid,
                        cid = cid,
                        bvid = archive.bvid.blankToNull(),
                        src = dynamicVideoSrc(item, archive.title, archive.cover)
                    )
                } else {
                    null
                }
            }
        }
    }

    private fun resolveUgcSeasonTarget(
        season: MdlDynUGCSeason,
        item: DynamicItem
    ): VideoTarget? {
        val aid = season.avid.takeIf { it > 0L } ?: return null
        val cid = season.cid.takeIf { it > 0L } ?: return null
        return VideoTarget.Ugc(
            aid = aid,
            cid = cid,
            src = dynamicVideoSrc(item, season.title, season.cover)
        )
    }

    private fun dynamicVideoSrc(
        item: DynamicItem,
        title: String,
        cover: String
    ) = VideoTargetTool.dynamic(
        trackId = item.extend.trackId.blankToNull(),
        reportFlowData = item.extend.reportMetricData.blankToNull()
    ).copy(
        titleHint = title.blankToNull(),
        ownerNameHint = item.extend.upName.blankToNull(),
        ownerMidHint = item.extend.uid.takeIf { it > 0L },
        coverHint = cover.blankToNull().httpsImageUrlOrNull()
    )

    private fun localTime(): Int {
        return TimeZone.getDefault().rawOffset / 3_600_000
    }

    private fun DynamicRefresh.toProto(): Refresh {
        return when (this) {
            DynamicRefresh.NEW -> Refresh.refresh_new
            DynamicRefresh.HISTORY -> Refresh.refresh_history
        }
    }

    private fun String?.blankToNull(): String? {
        return this?.takeIf { it.isNotBlank() }
    }

    private data class DynamicSummary(
        val body: DynamicBody,
        val title: String? = null,
        val cover: String? = null,
        val badge: String? = null,
        val videoTarget: VideoTarget? = null,
        val liveRoute: LiveRoute? = null
    )

    private data class RichText(
        val text: String?,
        val emotes: List<CommentEmote>
    )

    private companion object {
        const val ENDPOINT = "bilibili.app.dynamic.v2.Dynamic/DynAll"
        const val UNREAD_ENDPOINT = "bilibili.app.dynamic.v1.Dynamic/DynRed"
        const val ALL_DYNAMICS_TAB = 1
        const val PERSONAL_ENDPOINT = "bilibili.app.dynamic.v2.Dynamic/DynAllPersonal"
        const val OPUS_DETAIL_ENDPOINT = "bilibili.app.dynamic.v2.Opus/OpusDetail"
        const val SPACE_ENDPOINT = "bilibili.app.dynamic.v2.Dynamic/DynSpace"
        const val DEFAULT_QN = 80L
        const val DEFAULT_FNVER = 0L
        const val DEFAULT_FNVAL = 272L
        const val DEFAULT_FORCE_HOST = 0L
        const val DEFAULT_VOICE_BALANCE = 1L
        const val DEFAULT_CLIENT_ATTR = 0L
        const val SHORT_EDGE = "1080"
        const val LONG_EDGE = "1920"
    }
}
