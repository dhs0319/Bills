package com.dhs0319.bills.feature.comment.component

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CommentLoadMoreEffectTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun immediatePagesContinueUntilTheCursorEnds() {
        val offset = mutableStateOf<String?>("page-1")
        val enabled = mutableStateOf(true)
        var calls = 0
        compose.setContent {
            val listState = rememberLazyListState()
            CommentLoadMoreEffect(listState, enabled.value, offset.value) {
                calls++
                // Both loading transitions can be conflated before the next composition.
                enabled.value = false
                offset.value = if (calls < 3) "page-${calls + 1}" else null
                enabled.value = true
            }
            LazyColumn(state = listState) { item { Text("comment") } }
        }

        compose.runOnIdle { assertEquals(3, calls) }
    }

    @Test
    fun anInactivePaneWaitsBeforeLoading() {
        val enabled = mutableStateOf(false)
        var calls = 0
        compose.setContent {
            val listState = rememberLazyListState()
            CommentLoadMoreEffect(listState, enabled.value, "page-1") { calls++ }
            LazyColumn(state = listState) { item { Text("comment") } }
        }

        compose.runOnIdle {
            assertEquals(0, calls)
            enabled.value = true
        }
        compose.runOnIdle { assertEquals(1, calls) }
    }

    @Test
    fun aLongListLoadsOnlyWhenTheEndBecomesVisible() {
        var calls = 0
        lateinit var listState: androidx.compose.foundation.lazy.LazyListState
        compose.setContent {
            listState = rememberLazyListState()
            CommentLoadMoreEffect(listState, true, "page-1") { calls++ }
            LazyColumn(state = listState, modifier = Modifier.height(100.dp)) {
                items(100) { Text("comment $it", modifier = Modifier.height(50.dp)) }
            }
        }

        compose.runOnIdle {
            assertEquals(0, calls)
            listState.requestScrollToItem(99)
        }
        compose.runOnIdle { assertEquals(1, calls) }
    }
}
