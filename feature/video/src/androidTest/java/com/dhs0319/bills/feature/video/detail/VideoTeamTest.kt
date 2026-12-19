package com.dhs0319.bills.feature.video.detail

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.model.VideoStaff
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class VideoTeamTest {
    @get:Rule val compose = createComposeRule()

    @Test fun retryUpdatesBothSurfacesAndOpeningProfileDismissesSheet() {
        val member = VideoStaff("参演", "成员", 8L, null, false)
        val following = mutableStateOf(emptyMap<Long, Boolean>())
        var opened = 0L
        compose.setContent {
            BiliTheme {
                VideoTeamPreview(
                    members = listOf(member),
                    followingByMid = following.value,
                    followBusyMids = emptySet(),
                    viewer = 9L,
                    owner = null,
                    extras = null,
                    pageActive = true,
                    onRetryTeam = { following.value = mapOf(8L to false) },
                    onOpenMember = { mid, _ -> opened = mid },
                    onFollowClick = { mid -> following.value = mapOf(mid to true) }
                )
            }
        }
        compose.onNodeWithContentDescription("重试加载关注状态").performClick()
        compose.onNodeWithContentDescription("关注 成员").performClick()
        compose.onNodeWithContentDescription("已关注 成员").assertIsDisplayed()
        compose.onNodeWithText("创作团队").performClick()
        compose.onNodeWithText("已关注").assertIsDisplayed()
        compose.onNode(hasText("成员") and hasAnySibling(hasText("已关注"))).performClick()
        compose.onNodeWithText("已关注").assertDoesNotExist()
        compose.runOnIdle { assertEquals(8L, opened) }
    }
}
