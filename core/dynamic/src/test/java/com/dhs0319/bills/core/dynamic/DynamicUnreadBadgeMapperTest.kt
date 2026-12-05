package com.dhs0319.bills.core.dynamic

import com.bapis.bilibili.app.dynamic.v1.DynRedBadge
import com.bapis.bilibili.app.dynamic.v1.DynRedItem
import com.bapis.bilibili.app.dynamic.v1.DynRedReply
import com.bapis.bilibili.app.dynamic.v1.DynRedStyle
import com.dhs0319.bills.core.model.ImUnreadBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DynamicUnreadBadgeMapperTest {
    @Test
    fun readsThreeFromCapturedResponseWithoutLegacyCount() {
        // DynRed response fields: default_tab="all", red_style.badge={type:5, text:"3", number:3}.
        // A wire fixture also catches incorrect field numbers in the proto definition.
        val reply = DynRedReply.parseFrom("1a03616c6c22093a0708051201333003".hexBytes())

        assertFalse(reply.hasDynRedItem())
        assertEquals(ImUnreadBadge.Count(3, "3"), reply.toDynamicUnreadBadge())
    }

    @Test
    fun prefersCurrentBadgeOverLegacyCount() {
        val reply = currentBadge(number = 3, text = "3").toBuilder()
            .setDynRedItem(DynRedItem.newBuilder().setCount(8))
            .build()

        assertEquals(ImUnreadBadge.Count(3, "3"), reply.toDynamicUnreadBadge())
    }

    @Test
    fun emptyCurrentBadgeClearsStaleLegacyCount() {
        val reply = currentBadge(number = 0).toBuilder()
            .setDynRedItem(DynRedItem.newBuilder().setCount(8))
            .build()

        assertEquals(ImUnreadBadge.None, reply.toDynamicUnreadBadge())
    }

    @Test
    fun preservesServerDisplayText() {
        assertEquals(
            ImUnreadBadge.Count(103, "99+"),
            currentBadge(number = 103, text = "99+").toDynamicUnreadBadge()
        )
    }

    @Test
    fun fallsBackToTextWhenCurrentBadgeHasNoNumber() {
        assertEquals(
            ImUnreadBadge.Count(3, "3"),
            currentBadge(number = 0, text = "3").toDynamicUnreadBadge()
        )
    }

    @Test
    fun formatsCountWhenDisplayTextIsMissing() {
        assertEquals(
            ImUnreadBadge.Count(103, "99+"),
            currentBadge(number = 103).toDynamicUnreadBadge()
        )
    }

    @Test
    fun mapsNonNumericCurrentHintToDot() {
        assertEquals(
            ImUnreadBadge.Dot,
            currentBadge(number = 0, text = "新", type = 1).toDynamicUnreadBadge()
        )
    }

    @Test
    fun mapsLegacyCountAndCapsDisplayText() {
        val reply = DynRedReply.newBuilder()
            .setRedType("count")
            .setDynRedItem(DynRedItem.newBuilder().setCount(103))
            .build()

        assertEquals(ImUnreadBadge.Count(103, "99+"), reply.toDynamicUnreadBadge())
    }

    @Test
    fun honorsLegacyDotAndNoPointStylesOverCount() {
        val reply = DynRedReply.newBuilder()
            .setDynRedItem(DynRedItem.newBuilder().setCount(8))

        assertEquals(ImUnreadBadge.Dot, reply.setRedType("point").build().toDynamicUnreadBadge())
        assertEquals(ImUnreadBadge.None, reply.setRedType("no_point").build().toDynamicUnreadBadge())
    }

    @Test
    fun readsLegacyCornerMarkWhenCountIsAbsent() {
        val reply = DynRedReply.newBuilder()
            .setRedStyle(DynRedStyle.newBuilder().setCornerType(1).setCornerMark("3"))
            .build()

        assertEquals(ImUnreadBadge.Count(3, "3"), reply.toDynamicUnreadBadge())
    }

    @Test
    fun hidesEmptyAndNonPositiveCounts() {
        assertEquals(ImUnreadBadge.None, DynRedReply.getDefaultInstance().toDynamicUnreadBadge())
        assertEquals(ImUnreadBadge.None, currentBadge(number = 0, text = "0").toDynamicUnreadBadge())
        assertEquals(ImUnreadBadge.None, currentBadge(number = -1).toDynamicUnreadBadge())
        val overflowedLegacyCount = DynRedReply.newBuilder()
            .setDynRedItem(DynRedItem.newBuilder().setCount(-1))
            .build()
        assertEquals(ImUnreadBadge.None, overflowedLegacyCount.toDynamicUnreadBadge())
    }

    private fun currentBadge(number: Long, text: String = "", type: Int = 5): DynRedReply =
        DynRedReply.newBuilder()
            .setRedStyle(
                DynRedStyle.newBuilder().setBadge(
                    DynRedBadge.newBuilder().setType(type).setText(text).setNumber(number)
                )
            )
            .build()

    private fun String.hexBytes(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
