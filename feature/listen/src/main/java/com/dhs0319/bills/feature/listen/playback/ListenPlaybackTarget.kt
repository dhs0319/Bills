package com.dhs0319.bills.feature.listen.playback

import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi

/** Identifies the FM page without retaining its ViewModel while audio plays in the background. */
@OptIn(UnstableApi::class)
data class ListenPlaybackTarget(
    val oid: Long,
    val itemType: Int,
    val subId: Long,
    val title: String,
    val author: String,
    val cover: String
) {
    fun toMediaMetadata(): MediaMetadata = MediaMetadata.Builder()
        .setTitle(title.takeIf(String::isNotBlank))
        .setArtist(author.takeIf(String::isNotBlank))
        .setArtworkUri(cover.takeIf(String::isNotBlank)?.let(Uri::parse))
        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
        .setExtras(Bundle().apply {
            putLong(OID, oid)
            putInt(ITEM_TYPE, itemType)
            putLong(SUB_ID, subId)
        })
        .build()

    companion object {
        private const val OID = "listen.oid"
        private const val ITEM_TYPE = "listen.item_type"
        private const val SUB_ID = "listen.sub_id"

        fun from(metadata: MediaMetadata?): ListenPlaybackTarget? {
            val extras = metadata?.extras ?: return null
            val oid = extras.getLong(OID)
            val itemType = extras.getInt(ITEM_TYPE)
            val subId = extras.getLong(SUB_ID)
            if (oid <= 0L || itemType <= 0 || subId <= 0L) return null
            return ListenPlaybackTarget(
                oid = oid,
                itemType = itemType,
                subId = subId,
                title = metadata.title?.toString().orEmpty(),
                author = metadata.artist?.toString().orEmpty(),
                cover = metadata.artworkUri?.toString().orEmpty()
            )
        }
    }
}
