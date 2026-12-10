package com.dhs0319.bills.core.model

import androidx.compose.runtime.Immutable

const val COMMENT_FILTER_ALL = "全部"

@Immutable
data class CommentSource(
    val from: String = "0",
    val scene: String = "main",
    val goTo: String? = null,
    val spmid: String = "",
    val fromSpmid: String? = null,
    val trackId: String? = null
)

@Immutable
data class CommentSubject(
    val oid: Long,
    val type: Long,
    val source: CommentSource = CommentSource()
)

object CommentSubjectTool {
    const val TYPE_VIDEO = 1L
    const val TYPE_DYNAMIC = 17L

    fun video(
        aid: Long,
        src: VideoSrc
    ): CommentSubject {
        return CommentSubject(
            oid = aid,
            type = TYPE_VIDEO,
            source = CommentSource(
                spmid = VideoTargetTool.SPMID,
                fromSpmid = src.fromSpmid,
                trackId = src.trackId
            )
        )
    }
}

enum class CommentSort {
    HOT,
    TIME
}

@Immutable
data class CommentPage(
    val subject: CommentSubject,
    val count: Long = 0L,
    val sort: CommentSort = CommentSort.HOT,
    val canSwitchSort: Boolean = true,
    val items: List<CommentReply> = emptyList(),
    val nextOffset: String? = null
) {
    val hasMore: Boolean
        get() = nextOffset != null
}

@Immutable
data class CommentReplyDetailPage(
    val root: CommentReply,
    val count: Long = 0L,
    val sort: CommentSort = CommentSort.HOT,
    val canSwitchSort: Boolean = true,
    val items: List<CommentReply> = emptyList(),
    val nextOffset: String? = null
) {
    val hasMore: Boolean
        get() = nextOffset != null
}

@Immutable
data class CommentConversationPage(
    val items: List<CommentReply> = emptyList(),
    val nextOffset: String? = null
)

@Immutable
data class CommentReply(
    val rpid: Long,
    val message: String = "",
    val translatedMessage: String? = null,
    val likeCount: Long = 0L,
    val replyCount: Long = 0L,
    val timeText: String = "",
    val locationText: String = "",
    val topLabel: String? = null,
    val parentName: String? = null,
    val user: CommentUser,
    val emotes: List<CommentEmote> = emptyList(),
    val pictures: List<CommentPicture> = emptyList(),
    val mentions: List<CommentUser> = emptyList(),
    val previewReplies: List<CommentReply> = emptyList(),
    val isUp: Boolean = false,
    val rootRpid: Long = 0L,
    val parentRpid: Long = 0L,
    val dialogRpid: Long = 0L,
    val parentMid: Long = 0L,
    val isLiked: Boolean = false
) {
    val hasConversation: Boolean
        // Standalone replies also use their own ID as the dialog ID, so a positive ID alone is insufficient.
        get() = rpid > 0L && dialogRpid > 0L && dialogRpid != rpid
}

@Immutable
data class CommentUser(
    val mid: Long,
    val name: String,
    val face: String? = null,
    val level: Int? = null,
    val vipLabel: String? = null,
    val medal: CommentMedal? = null
)

@Immutable
data class CommentMedal(
    val name: String,
    val level: Int = 0
)

@Immutable
data class CommentPicture(
    val url: String,
    val width: Float = 0f,
    val height: Float = 0f
)

@Immutable
data class CommentEmote(
    val text: String,
    val url: String,
    val size: Long = 1L,
    val available: Boolean = true
)

@Immutable
data class CommentEmotePackage(
    val id: Long,
    val name: String,
    val iconUrl: String,
    val emotes: List<CommentEmote>,
    val isText: Boolean = false
)

@Immutable
data class CommentMentionGroup(
    val name: String,
    val users: List<CommentUser>
)
