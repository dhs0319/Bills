package com.dhs0319.bills.feature.video.action

import com.dhs0319.bills.core.model.VideoDetail
import com.dhs0319.bills.core.model.VideoOwner
import com.dhs0319.bills.core.model.VideoStaff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoTeamTest {
    private val detail = VideoDetail(
        title = "Video",
        owner = VideoOwner(7L, "UP", null, null, null),
        staffs = listOf(7L, 8L, 9L).map { VideoStaff("成员", "Name", it, null, false) },
        needsWebExtras = true
    )

    @Test fun onlyQueryOtherCollaborators() {
        assertEquals(listOf(8L, 9L), detail.webTeamMids(10L))
        assertEquals(listOf(8L, 9L), detail.webTeamMids(7L))
        assertEquals(listOf(9L), detail.webTeamMids(8L))
    }

    @Test fun skipGuestsSingleAuthorAndAppDetails() {
        assertTrue(detail.webTeamMids(0L).isEmpty())
        assertTrue(detail.copy(staffs = emptyList()).webTeamMids(10L).isEmpty())
        assertTrue(detail.copy(needsWebExtras = false).webTeamMids(10L).isEmpty())
    }
}
