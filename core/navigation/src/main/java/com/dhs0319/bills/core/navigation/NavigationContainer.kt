package com.dhs0319.bills.core.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState

val LocalPageStack = compositionLocalOf<PageStack> { error("Missing NavigationContainer") }

@Stable
class PageStack internal constructor(
    private val navigator: ComposeNavigator,
    private val top: State<NavBackStackEntry?>,
    val animated: Boolean
) {
    val current: NavBackStackEntry? get() = top.value

    // Covered pages and predictive-back previews still belong to the stack. A rapid reopen
    // can have the same route and arguments as the outgoing entry, so compare identities.
    fun isExiting(entry: NavBackStackEntry): Boolean {
        if (current === entry) return false
        // The covered page is usually just below the top, even in a deep stack.
        val stack = navigator.backStack.value
        for (index in stack.lastIndex downTo 0) {
            if (stack[index] === entry) return false
        }
        return true
    }
}

@Composable
fun NavigationContainer(
    controller: NavHostController,
    animated: Boolean,
    content: @Composable () -> Unit
) {
    val current = controller.currentBackStackEntryAsState()
    val pages = remember(controller, animated) {
        PageStack(controller.navigatorProvider.getNavigator(ComposeNavigator::class.java), current, animated)
    }
    CompositionLocalProvider(LocalPageStack provides pages) {
        Box(Modifier.fillMaxSize()) { content() }
    }
}

/** Full-screen Compose destinations. Keep native views and player surfaces on their own lifecycle. */
fun NavGraphBuilder.billsPage(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable (NavBackStackEntry) -> Unit
) {
    composable(route, arguments) { entry ->
        val pages = LocalPageStack.current
        val exiting = pages.isExiting(entry)
        val layer = if (pages.animated) rememberGraphicsLayer() else null
        // Placement records the normal display list. After pop only replay it, without
        // keeping any clickable or scrollable descendants in the hit-test tree.
        val modifier = remember(layer, exiting) {
            val bounds = Modifier.fillMaxSize()
            when {
                layer == null -> bounds
                exiting -> bounds.drawBehind { drawLayer(layer) }
                else -> bounds.layout { measurable, constraints ->
                    val page = measurable.measure(constraints)
                    layout(page.width, page.height) { page.placeWithLayer(0, 0, layer) }
                }
            }
        }
        Box(modifier) {
            if (!exiting) content(entry)
        }
    }
}
