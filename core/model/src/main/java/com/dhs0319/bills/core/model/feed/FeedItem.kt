package com.dhs0319.bills.core.model

import androidx.compose.runtime.Immutable

@Immutable
data class FeedItem(
    val cardGoto: String,
    val goto: String,
    val param: String,
    val title: String,
    val cover: String,
    val coverLeftText1: String?,
    val coverLeftText2: String?,
    val coverRightText: String?,
    val idx: Long,
    val target: VideoTarget?,
    val liveRoute: LiveRoute?,
    val ownerName: String?,
    val recommendationReason: String?,
    val feedbackGroups: List<ThreePointItem>,
    val dislikeContext: FeedDislikeContext?
) {
    /** Stable across feed cursors and shared with the pager's duplicate check. */
    val identityKey: String = "$goto|$param"
    val actionKey: String = "$identityKey|$idx"
    val watchLaterAid: Long? get() = (target as? VideoTarget.Ugc)?.aid?.takeIf { it > 0L }
    val hasActions: Boolean get() = feedbackGroups.isNotEmpty() || watchLaterAid != null
}

@Immutable
data class ThreePointItem(
    val title: String,
    val options: List<ThreePointReason>
)

@Immutable
data class ThreePointReason(
    val id: Int,
    val name: String,
    val toast: String,
    val extra: String?,
    val kind: ThreePointReasonKind
)

enum class ThreePointReasonKind {
    DISLIKE,
    FEEDBACK
}

@Immutable
data class FeedDislikeContext(
    val id: String,
    val goto: String,
    val trackId: String?,
    val reportData: String?,
    val mid: Long?,
    val rid: Long?,
    val tagId: Long?
)
