package com.dhs0319.bills.feature.history.search

import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import com.dhs0319.bills.core.model.HistorySearchPage
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HistorySearchScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun textButtonAndKeyboardSubmitTheEnteredKeyword() {
        val requests = mutableListOf<String>()
        compose.setContent {
            val vm = remember {
                HistorySearchViewModel(SavedStateHandle(), flowOf(1L)) { keyword, _, _ ->
                    requests += keyword
                    HistorySearchPage(emptyList(), hasMore = false)
                }
            }
            HistorySearchScreen({}, {}, vm)
        }
        val button = compose.onNodeWithText("搜索")
        val field = compose.onNode(hasSetTextAction())
        button.assertIsDisplayed().assertIsNotEnabled()
        field.performTextInput("相机")
        button.performClick()
        compose.onNodeWithText("没有找到相关历史记录").assertIsDisplayed()
        field.performTextReplacement("镜头")
        field.performImeAction()
        compose.runOnIdle { assertEquals(listOf("相机", "镜头"), requests) }
    }
}
