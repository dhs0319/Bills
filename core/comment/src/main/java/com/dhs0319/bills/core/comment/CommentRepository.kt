package com.dhs0319.bills.core.comment

import android.text.format.DateFormat
import com.bapis.bilibili.main.community.reply.v1.Emote as ReplyEmote
import com.bapis.bilibili.main.community.reply.v1.AtSearchReply
import com.bapis.bilibili.main.community.reply.v1.AtSearchReq
import com.bapis.bilibili.main.community.reply.v1.DetailListReply
import com.bapis.bilibili.main.community.reply.v1.DialogListReply
import com.bapis.bilibili.main.community.reply.v1.MainListReply
import com.bapis.bilibili.main.community.reply.v1.MainListReq
import com.bapis.bilibili.main.community.reply.v1.Mode
import com.bapis.bilibili.main.community.reply.v1.ReplyInfo
import com.bapis.bilibili.main.community.reply.v1.ReplyInfoReply
import com.bapis.bilibili.main.community.reply.v1.ReplyInfoReq
import com.bapis.bilibili.main.community.reply.v1.TranslateReplyReq
import com.bapis.bilibili.main.community.reply.v1.TranslateReplyResp
import com.bapis.bilibili.main.community.reply.v1.WordSearchParam
import com.bapis.bilibili.pagination.FeedPagination
import com.google.protobuf.MessageLite
import com.google.protobuf.Parser
import com.dhs0319.bills.core.common.AuthProvider
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.common.media.httpsImageUrl
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.published.PublishedRecordRepository
import com.dhs0319.bills.core.model.COMMENT_FILTER_ALL
import com.dhs0319.bills.core.model.CommentConversationPage
import com.dhs0319.bills.core.model.CommentEmote
import com.dhs0319.bills.core.model.CommentMedal
import com.dhs0319.bills.core.model.CommentMentionGroup
import com.dhs0319.bills.core.model.CommentPage
import com.dhs0319.bills.core.model.CommentPicture
import com.dhs0319.bills.core.model.CommentReply
import com.dhs0319.bills.core.model.CommentReplyDetailPage
import com.dhs0319.bills.core.model.CommentSort
import com.dhs0319.bills.core.model.CommentSubject
import com.dhs0319.bills.core.model.CommentUser
import com.dhs0319.bills.core.model.PUBLISHED_RECORD_KIND_COMMENT
import com.dhs0319.bills.core.model.PublishedRecord
import com.dhs0319.bills.core.model.PublishedRecordKeyTool
import com.dhs0319.bills.infra.grpc.BiliGrpcClient
import com.dhs0319.bills.infra.grpc.GrpcFrameCodec
import com.dhs0319.bills.infra.grpc.GrpcHeaderBuilder
import com.dhs0319.bills.infra.network.BiliApiException
import com.dhs0319.bills.infra.network.BiliRestClient
import com.dhs0319.bills.infra.network.BiliRestParamBuilder
import com.dhs0319.bills.infra.network.BiliRestProfile
import com.dhs0319.bills.infra.network.executeCancellable
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.Calendar

@Singleton
class CommentRepository @Inject constructor(
    private val grpcClient: BiliGrpcClient,
    private val okHttpClient: OkHttpClient,
    private val grpcHeaderBuilder: GrpcHeaderBuilder,
    private val restClient: BiliRestClient,
    private val restParamBuilder: BiliRestParamBuilder,
    private val authProvider: AuthProvider,
    private val publishedRecordRepo: PublishedRecordRepository
) {

    suspend fun setReplyLiked(
        subject: CommentSubject,
        rpid: Long,
        liked: Boolean
    ) {
        val accessToken = authProvider.accessToken
        check(accessToken.isNotBlank()) { "请先登录" }
        restClient.postSigned(
            url = "${BiliConstants.BASE_URL_API}$LIKE_ENDPOINT",
            params = restParamBuilder.app(
                profile = BiliRestProfile.APP,
                ts = System.currentTimeMillis() / 1000L,
                accessKey = accessToken
            ) + buildReplyLikeParams(subject, rpid, liked),
            profile = BiliRestProfile.APP
        )
    }

    suspend fun deleteReply(
        subject: CommentSubject,
        rpid: Long
    ) {
        val accessToken = authProvider.accessToken
        check(accessToken.isNotBlank()) { "请先登录" }
        val ts = System.currentTimeMillis() / 1000L
        restClient.postSigned(
            url = "${BiliConstants.BASE_URL_API}$DEL_ENDPOINT",
            params = restParamBuilder.app(BiliRestProfile.APP, ts, accessToken) + mapOf(
                "oid" to subject.oid.toString(),
                "type" to subject.type.toString(),
                "rpid" to rpid.toString()
            ),
            profile = BiliRestProfile.APP
        )
    }

    suspend fun publishReply(
        subject: CommentSubject,
        message: String,
        rootRpid: Long = 0L,
        parentRpid: Long = 0L,
        sort: CommentSort = CommentSort.HOT,
        pictures: String? = null,
        mentions: Map<String, Long> = emptyMap()
    ): CommentReply {
        val accessToken = authProvider.accessToken
        check(accessToken.isNotBlank()) { "请先登录" }
        val ts = System.currentTimeMillis() / 1000L
        val json = restClient.postSigned(
            url = "${BiliConstants.BASE_URL_API}$ADD_ENDPOINT",
            params = restParamBuilder.app(BiliRestProfile.APP, ts, accessToken) + buildMap {
                put("oid", subject.oid.toString())
                put("type", subject.type.toString())
                put("plat", "2")
                put("from", subject.source.from)
                put("message", message.trim())
                if (mentions.isNotEmpty()) {
                    put("at_name_to_mid", JSONObject(mentions).toString())
                }
                put("ordering", sort.toOrdering())
                put("scene", if (rootRpid > 0L || parentRpid > 0L) "detail" else subject.source.scene)
                put("sync_to_dynamic", "false")
                put("has_vote_option", "false")
                if (rootRpid > 0L) {
                    put("root", rootRpid.toString())
                }
                if (parentRpid > 0L) {
                    put("parent", parentRpid.toString())
                }
                subject.source.goTo?.takeIf(String::isNotBlank)?.let { value ->
                    put("goto", value)
                }
                subject.source.spmid.takeIf(String::isNotBlank)?.let { value ->
                    put("spmid", value)
                }
                subject.source.fromSpmid?.takeIf(String::isNotBlank)?.let { value ->
                    put("from_spmid", value)
                }
                subject.source.trackId?.takeIf(String::isNotBlank)?.let { value ->
                    put("track_id", value)
                }
                if (pictures != null) {
                    put("pictures", pictures)
                }
            },
            profile = BiliRestProfile.APP
        )
        val reply = json.optJSONObject("data")
            ?.optJSONObject("reply")
            ?: error("发评响应缺少评论数据")
        runCatching {
            publishedRecordRepo.save(mapPublishedRecord(reply))
        }.onFailure { err ->
            Logger.e(TAG, err) { "save published record failed" }
        }
        return mapPublishedReply(reply)
    }

    suspend fun searchMentionUsers(keyword: String): List<CommentMentionGroup> {
        check(authProvider.mid > 0L) { "请先登录" }
        val reply = grpcClient.call(
            endpoint = AT_SEARCH_ENDPOINT,
            requestBytes = AtSearchReq.newBuilder()
                .setMid(authProvider.mid)
                .setKeyword(keyword.trim())
                .build().toByteArray(),
            parser = AtSearchReply.parser(),
            cancelWithCaller = true
        )
        return reply.groupsList.mapNotNull { group ->
            val users = group.itemsList.filter { it.mid > 0L && it.name.isNotBlank() }.map { item ->
                CommentUser(item.mid, item.name, item.face.httpsImageUrl().ifBlank { null })
            }.distinctBy { it.mid }
            users.takeIf { it.isNotEmpty() }?.let { CommentMentionGroup(group.groupName, it) }
        }
    }

    suspend fun fetchMainPage(
        subject: CommentSubject,
        sort: CommentSort = CommentSort.HOT,
        offset: String = ""
    ): CommentPage {
        val reply = callCommentGrpc(
            endpoint = ENDPOINT,
            requestBytes = buildReq(subject, sort, offset).toByteArray(),
            parser = MainListReply.parser()
        )
        return withContext(Dispatchers.Default) {
            mapPage(
                subject = subject,
                reqSort = sort,
                offset = offset,
                reply = reply
            )
        }
    }

    suspend fun fetchReplyDetail(
        subject: CommentSubject,
        rootRpid: Long,
        rpid: Long,
        sort: CommentSort = CommentSort.TIME,
        offset: String = ""
    ): CommentReplyDetailPage {
        val reply = callCommentGrpc(
            endpoint = DETAIL_ENDPOINT,
            requestBytes = buildReplyDetailRequest(
                subject = subject,
                rootRpid = rootRpid,
                rpid = rpid,
                sort = sort,
                offset = offset,
                extra = buildExtra(subject)
            ).toByteArray(),
            parser = DetailListReply.parser()
        )
        return withContext(Dispatchers.Default) {
            val nextOffset = nextReplyOffset(reply.paginationReply.nextOffset, offset, reply.cursor.isEnd)
            val upMid = reply.subjectControl.upMid
            val root = mapReply(reply.root, includePreviews = false, upMid = upMid)
                ?: error("评论详情缺少根评论")
            CommentReplyDetailPage(
                root = root,
                count = root.replyCount,
                sort = sort,
                canSwitchSort = reply.subjectControl.switcherType > 0L,
                items = mapChildReplies(reply.root.repliesList, upMid),
                nextOffset = nextOffset
            )
        }
    }

    suspend fun fetchReplyConversation(
        subject: CommentSubject,
        rootRpid: Long,
        dialogRpid: Long,
        offset: String = ""
    ): CommentConversationPage {
        val reply = callCommentGrpc(
            endpoint = DIALOG_ENDPOINT,
            requestBytes = buildReplyConversationRequest(
                subject = subject,
                rootRpid = rootRpid,
                dialogRpid = dialogRpid,
                offset = offset,
                extra = buildExtra(subject)
            ).toByteArray(),
            parser = DialogListReply.parser()
        )
        return withContext(Dispatchers.Default) {
            CommentConversationPage(
                items = mapChildReplies(reply.repliesList, reply.subjectControl.upMid)
                    .distinctBy { it.rpid },
                nextOffset = nextReplyOffset(reply.paginationReply.nextOffset, offset, reply.cursor.isEnd)
            )
        }
    }

    suspend fun fetchTranslatedReply(
        subject: CommentSubject,
        rpid: Long
    ): String? {
        val reply = callCommentGrpc(
            endpoint = TRANSLATE_ENDPOINT,
            requestBytes = TranslateReplyReq.newBuilder()
                .setType(subject.type)
                .setOid(subject.oid)
                .addRpids(rpid)
                .build()
                .toByteArray(),
            parser = TranslateReplyResp.parser()
        )
        return withContext(Dispatchers.Default) {
            reply.translatedRepliesMap[rpid]?.translatedContent?.message?.trim()
        }
    }

    suspend fun fetchReplyInfo(rpid: Long): CommentReply? {
        val reply = callCommentGrpc(
            endpoint = REPLY_INFO_ENDPOINT,
            requestBytes = ReplyInfoReq.newBuilder()
                .setRpid(rpid)
                .setScene(ReplyInfoReq.ReplyInfoScene.Insert)
                .build()
                .toByteArray(),
            parser = ReplyInfoReply.parser()
        )
        return withContext(Dispatchers.Default) {
            if (!reply.hasReply()) return@withContext null
            mapReply(reply.reply) ?: error("ReplyInfo 缺少评论数据")
        }
    }

    private suspend fun <Resp : MessageLite> callCommentGrpc(
        endpoint: String,
        requestBytes: ByteArray,
        parser: Parser<Resp>
    ): Resp {
        if (authProvider.accessToken.isNotBlank()) {
            return grpcClient.call(
                endpoint = endpoint,
                requestBytes = requestBytes,
                parser = parser,
                cancelWithCaller = true
            )
        }
        val encodeResult = GrpcFrameCodec.encode(requestBytes)
        val headers = grpcHeaderBuilder.build(compressed = encodeResult.compressed).toMutableMap().apply {
            // B站未登录时带上这两个头会拿不全评论，这里对评论接口单独去掉
            remove("x-bili-device-bin")
            remove("x-bili-metadata-bin")
        }
        val requestBuilder = Request.Builder()
            .url("${BiliConstants.BASE_URL_APP}/$endpoint")
            .post(encodeResult.frame.toRequestBody(null))
        headers.forEach { (key, value) ->
            requestBuilder.addHeader(key, value)
        }
        return okHttpClient.newCall(requestBuilder.build()).executeCancellable { response ->
            if (response.code != 200) {
                throw BiliApiException(response.code, "HTTP ${response.code}: ${response.message}")
            }
            val responseBytes = response.body?.bytes()
                ?: throw BiliApiException(-1, "Empty gRPC response")
            val payload = GrpcFrameCodec.decode(responseBytes, response.header("grpc-encoding"))
            parser.parseFrom(payload)
        }
    }

    private fun buildReq(
        subject: CommentSubject,
        sort: CommentSort,
        offset: String
    ): MainListReq {
        return MainListReq.newBuilder()
            .setOid(subject.oid)
            .setType(subject.type)
            .setExtra(buildExtra(subject))
            .setAdExtra("")
            .setRpid(0L)
            .setSeekRpid(0L)
            .setFilterTagName(COMMENT_FILTER_ALL)
            .setMode(sort.toProto())
            .setPagination(
                FeedPagination.newBuilder()
                    .setOffset(offset)
                    .build()
            )
            .setWordSearchParam(
                WordSearchParam.newBuilder()
                    .setShownCount(0L)
                    .build()
            )
            .build()
    }

    private fun mapPage(
        subject: CommentSubject,
        reqSort: CommentSort,
        offset: String,
        reply: MainListReply
    ): CommentPage {
        val pinned = buildPinned(reply)
        val seenIds = pinned.mapTo(hashSetOf()) { it.rpid }
        val items = buildList(pinned.size + reply.repliesCount) {
            addAll(pinned)
            reply.repliesList.forEach { info ->
                if (seenIds.add(info.id)) {
                    mapReply(info, upMid = reply.subjectControl.upMid)?.let(::add)
                }
            }
        }
        val nextOffset = nextReplyOffset(reply.paginationReply.nextOffset, offset, reply.cursor.isEnd)
        return CommentPage(
            subject = subject,
            count = reply.subjectControl.count,
            sort = reqSort,
            canSwitchSort = reply.subjectControl.switcherType > 0L,
            items = items,
            nextOffset = nextOffset
        )
    }

    private fun buildPinned(reply: MainListReply): List<CommentReply> {
        val upMid = reply.subjectControl.upMid
        return buildList {
            reply.upTop.toReplyIfPresent("UP置顶", upMid)?.let(::add)
            reply.adminTop.toReplyIfPresent("官方置顶", upMid)?.let(::add)
            reply.voteTop.toReplyIfPresent("投票置顶", upMid)?.let(::add)
            reply.topRepliesList.forEach { info ->
                info.toReplyIfPresent(info.topLabel(), upMid)?.let(::add)
            }
        }.distinctBy { it.rpid }
    }

    private fun ReplyInfo.toReplyIfPresent(topLabel: String?, upMid: Long): CommentReply? {
        return mapReply(
            info = this,
            topLabel = topLabel,
            upMid = upMid
        )
    }

    private fun mapReply(
        info: ReplyInfo,
        topLabel: String? = null,
        includePreviews: Boolean = true,
        upMid: Long = 0L
    ): CommentReply? {
        if (info.id <= 0L) return null
        val user = info.member
        val name = user.name.ifBlank {
            if (info.mid > 0L) {
                "用户${info.mid}"
            } else {
                "匿名用户"
            }
        }
        val pictures = info.content.picturesList.mapNotNull { picture ->
            picture.imgSrc.takeIf(String::isNotBlank)?.let { url ->
                CommentPicture(
                    url = url.httpsImageUrl(),
                    width = picture.imgWidth.toFloat(),
                    height = picture.imgHeight.toFloat()
                )
            }
        }
        val medal = user.fansMedalName.takeIf(String::isNotBlank)?.let { medalName ->
            CommentMedal(
                name = medalName,
                level = user.fansMedalLevel.toInt()
            )
        }
        val emotes = info.content.emotesMap.entries.mapNotNull { (token, emote) ->
            emote.toModel(token)
        }
        return CommentReply(
            rpid = info.id,
            message = info.content.message.trim(),
            likeCount = info.like,
            isLiked = info.replyControl.action == 1L,
            replyCount = info.count,
            timeText = formatReplyTime(info.ctime),
            locationText = formatReplyLocation(info.replyControl.location),
            topLabel = topLabel ?: info.topLabel(),
            parentName = info.parentReplyMember.name.ifBlank { null },
            parentMid = info.parentReplyMember.mid,
            user = CommentUser(
                mid = info.mid,
                name = name,
                face = user.face.httpsImageUrl().ifBlank { null },
                level = user.level.toInt().takeIf { it > 0 },
                vipLabel = user.vipLabelText.ifBlank { null },
                medal = medal
            ),
            emotes = emotes,
            pictures = pictures,
            mentions = info.content.atNameToMidMap.mapNotNull { (name, mid) ->
                if (mid > 0L && name.isNotBlank()) CommentUser(mid, name.removePrefix("@")) else null
            },
            previewReplies = if (includePreviews) {
                selectReplyPreviews(info.repliesList).mapNotNull { child ->
                    mapReply(child, includePreviews = false, upMid = upMid)
                }
            } else {
                emptyList()
            },
            isUp = upMid > 0L && info.mid == upMid,
            rootRpid = info.root,
            parentRpid = info.parent,
            dialogRpid = info.dialog
        )
    }

    private fun mapPublishedReply(reply: JSONObject): CommentReply {
        val member = reply.optJSONObject("member")
        val content = reply.optJSONObject("content")
        val replyControl = reply.optJSONObject("reply_control")
        val vip = member?.optJSONObject("vip")
        val emotes = mapReplyEmotes(content?.optJSONObject("emotes"))
        val mid = reply.optLong("mid").takeIf { it > 0L }
            ?: member?.optString("mid")?.toLongOrNull()
            ?: 0L
        val name = member?.optString("uname").orEmpty().ifBlank {
            if (mid > 0L) {
                "用户$mid"
            } else {
                "匿名用户"
            }
        }
        return CommentReply(
            rpid = reply.optLong("rpid"),
            rootRpid = reply.optLong("root"),
            parentRpid = reply.optLong("parent"),
            dialogRpid = reply.optLong("dialog"),
            message = content?.optString("message").orEmpty().trim(),
            likeCount = reply.optLong("like"),
            isLiked = reply.optInt("action", replyControl?.optInt("action") ?: 0) == 1,
            replyCount = reply.optLong("count"),
            timeText = formatReplyTime(reply.optLong("ctime")),
            locationText = formatReplyLocation(replyControl?.optString("location").orEmpty()),
            parentName = reply.optJSONObject("parent_reply_member")
                ?.optString("name")
                ?.ifBlank { null },
            parentMid = reply.optJSONObject("parent_reply_member")?.optLong("mid") ?: 0L,
            user = CommentUser(
                mid = mid,
                name = name,
                face = member?.optString("avatar").orEmpty().httpsImageUrl().ifBlank { null },
                level = member?.optJSONObject("level_info")
                    ?.optInt("current_level")
                    ?.takeIf { it > 0 },
                vipLabel = vip?.optJSONObject("label")
                    ?.optString("text")
                    ?.takeIf(String::isNotBlank)
            ),
            emotes = emotes,
            mentions = content?.optJSONObject("at_name_to_mid")?.let { mapping ->
                mapping.keys().asSequence().mapNotNull { name ->
                    mapping.optLong(name).takeIf { it > 0L }?.let { CommentUser(it, name.removePrefix("@")) }
                }.toList()
            }.orEmpty()
        )
    }

    private fun mapPublishedRecord(reply: JSONObject): PublishedRecord {
        val member = reply.getJSONObject("member")
        val content = reply.getJSONObject("content")
        val pictures = content.optJSONArray("pictures")
        val itemId = reply.getLong("rpid")
        return PublishedRecord(
            key = PublishedRecordKeyTool.comment(itemId),
            kind = PUBLISHED_RECORD_KIND_COMMENT,
            itemId = itemId,
            targetId = reply.getLong("oid"),
            targetType = reply.getLong("type"),
            senderMid = reply.getLong("mid"),
            senderName = member.getString("uname"),
            senderAvatar = member.getString("avatar"),
            content = content.getString("message").trim(),
            ctime = reply.getLong("ctime"),
            rootId = reply.getLong("root"),
            parentId = reply.getLong("parent"),
            imageListJson = pictures?.takeIf { it.length() > 0 }?.toString()
                ?.replace("\\/", "/") // JSON toString 会把 / 转义为 \/，去掉
        )
    }

    private fun mapChildReplies(items: List<ReplyInfo>, upMid: Long): List<CommentReply> {
        return items.asSequence()
            .filter { info ->
                info.id > 0L &&
                    !info.replyControl.invisible &&
                    !info.replyControl.blocked
            }
            .mapNotNull { mapReply(it, includePreviews = false, upMid = upMid) }
            .toList()
    }

    private fun ReplyInfo.topLabel(): String? {
        return when {
            replyControl.isUpTop -> "UP置顶"
            replyControl.isAdminTop -> "官方置顶"
            replyControl.isVoteTop -> "投票置顶"
            else -> null
        }
    }

    private fun CommentSort.toProto(): Mode {
        return when (this) {
            CommentSort.HOT -> Mode.DEFAULT
            CommentSort.TIME -> Mode.MAIN_LIST_TIME
        }
    }

    private fun CommentSort.toOrdering(): String {
        return when (this) {
            CommentSort.HOT -> "heat"
            CommentSort.TIME -> "time"
        }
    }

    private fun buildExtra(subject: CommentSubject): String {
        val items = buildList {
            subject.source.spmid.takeIf(String::isNotBlank)?.let { value ->
                add("\"spmid\":\"${value.jsonEscape()}\"")
            }
            subject.source.fromSpmid?.takeIf(String::isNotBlank)?.let { value ->
                add("\"from_spmid\":\"${value.jsonEscape()}\"")
            }
            subject.source.trackId?.takeIf(String::isNotBlank)?.let { value ->
                add("\"track_id\":\"${value.jsonEscape()}\"")
            }
        }
        return if (items.isEmpty()) {
            ""
        } else {
            "{${items.joinToString(",")}}"
        }
    }

    private fun String.jsonEscape(): String {
        return buildString(length) {
            this@jsonEscape.forEach { ch ->
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
        }
    }

    private fun formatReplyTime(ctime: Long): String {
        if (ctime <= 0L) return ""
        val timeMs = ctime * 1000L
        val diffMs = (System.currentTimeMillis() - timeMs).coerceAtLeast(0L)
        if (diffMs < MINUTE_MS) return "刚刚"
        if (diffMs < HOUR_MS) return "${diffMs / MINUTE_MS}分钟前"
        if (diffMs < DAY_MS) return "${diffMs / HOUR_MS}小时前"
        val nowCal = Calendar.getInstance()
        val targetCal = Calendar.getInstance().apply {
            timeInMillis = timeMs
        }
        val dayDiff = dayDiff(targetCal, nowCal)
        return when {
            dayDiff == 1 -> "昨天 ${DateFormat.format("HH:mm", timeMs)}"
            dayDiff in 2..3 -> "${dayDiff}天前"
            nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) -> {
                DateFormat.format("MM-dd", timeMs).toString()
            }
            else -> DateFormat.format("yyyy-MM-dd", timeMs).toString()
        }
    }

    private fun formatReplyLocation(raw: String): String {
        return raw.trim()
            .replace("IP属地：", "")
            .replace("IP属地:", "")
            .trim()
    }

    private fun mapReplyEmotes(emotes: JSONObject?): List<CommentEmote> {
        if (emotes == null) return emptyList()
        val items = mutableListOf<CommentEmote>()
        val keys = emotes.keys()
        while (keys.hasNext()) {
            val token = keys.next()
            val emote = emotes.optJSONObject(token) ?: continue
            mapReplyEmote(token, emote)?.let(items::add)
        }
        return items
    }

    private fun mapReplyEmote(
        token: String,
        emote: JSONObject
    ): CommentEmote? {
        val url = emote.optString("url")
            .httpsImageUrl()
            .ifBlank { return null }
        return CommentEmote(
            text = emote.optString("text").ifBlank { token },
            url = url,
            size = emote.optLong("size").coerceAtLeast(1L)
        )
    }

    private fun ReplyEmote.toModel(token: String): CommentEmote? {
        val url = url.httpsImageUrl().ifBlank { return null }
        return CommentEmote(
            text = text.ifBlank { token },
            url = url,
            size = size.coerceAtLeast(1L)
        )
    }

    private fun dayDiff(
        from: Calendar,
        to: Calendar
    ): Int {
        val fromDay = (from.clone() as Calendar).apply { clearTime() }.timeInMillis
        val toDay = (to.clone() as Calendar).apply { clearTime() }.timeInMillis
        return ((toDay - fromDay) / DAY_MS).toInt()
    }

    private fun Calendar.clearTime() {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    suspend fun uploadImage(
        imageData: ByteArray,
        pos: Int,
        mimeType: String
    ): JSONObject {
        val accessKey = authProvider.accessToken
        check(accessKey.isNotBlank()) { "请先登录" }
        val ext = when {
            mimeType.contains("png", ignoreCase = true) -> "png"
            mimeType.contains("gif", ignoreCase = true) -> "gif"
            mimeType.contains("webp", ignoreCase = true) -> "webp"
            else -> "jpg"
        }
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("biz", "new_dyn")
            .addFormDataPart("pos", pos.toString())
            .addFormDataPart("access_key", accessKey)
            .addFormDataPart("category", "daily")
            .addFormDataPart("file_up", "image_$pos.$ext", imageData.toRequestBody(mimeType.toMediaType()))
            .build()
        return withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("${BiliConstants.BASE_URL_API}$UPLOAD_ENDPOINT")
                .post(body)
                .build()
            okHttpClient.newCall(request).execute().use { resp ->
                val json = JSONObject(resp.body?.string() ?: throw BiliApiException(-1, "Empty upload response"))
                val code = json.optInt("code", -1)
                if (code != 0) {
                    throw BiliApiException(code, json.optString("message", "图片上传失败"))
                }
                json
            }
        }
    }

    private companion object {
        const val MINUTE_MS = 60_000L
        const val HOUR_MS = 3_600_000L
        const val DAY_MS = 86_400_000L
        const val ENDPOINT = "bilibili.main.community.reply.v1.Reply/MainList"
        const val DETAIL_ENDPOINT = "bilibili.main.community.reply.v1.Reply/DetailList"
        const val DIALOG_ENDPOINT = "bilibili.main.community.reply.v1.Reply/DialogList"
        const val REPLY_INFO_ENDPOINT = "bilibili.main.community.reply.v1.Reply/ReplyInfo"
        const val TRANSLATE_ENDPOINT = "bilibili.main.community.reply.v1.Reply/TranslateReply"
        const val AT_SEARCH_ENDPOINT = "bilibili.main.community.reply.v1.Reply/AtSearch"
        const val ADD_ENDPOINT = "/x/v2/reply/add"
        const val LIKE_ENDPOINT = "/x/v2/reply/action"
        const val DEL_ENDPOINT = "/x/v2/reply/del"
        const val UPLOAD_ENDPOINT = "/x/dynamic/feed/draw/upload_bfs"
        const val TAG = "CommentRepo"
    }
}
