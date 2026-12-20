package com.gesturemate.app

import android.util.Log
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException

/**
 * Shows the top page of [stack]. Opening a page slides it in from the right; Back is predictive:
 * while the back swipe is held the page shrinks toward the swipe and the page underneath shows
 * behind it, as in Android's own Settings. Letting go goes back; pulling away cancels.
 * Each page gets its scroll position through [LocalPageState], so Back lands where you were.
 */
@Composable
fun PagesHost(stack: BackStack, onBack: () -> Unit, content: @Composable (Page) -> Unit) {
    var progress by remember { mutableFloatStateOf(0f) }
    var fromLeft by remember { mutableStateOf(true) }
    // A page left by a back swipe is already out of the way: no slide after it.
    var swiped by remember { mutableStateOf(false) }
    val states = rememberSaveable(saver = PageStates.saver) { PageStates() }
    SideEffect { states.keep(stack) }

    PredictiveBackHandler(enabled = stack.depth > 1) { events ->
        var sawSwipe = false
        try {
            events.collect { e ->
                sawSwipe = true
                fromLeft = e.swipeEdge == BackEventCompat.EDGE_LEFT
                progress = e.progress
            }
            swiped = sawSwipe
            onBack()
        } catch (e: CancellationException) {
            throw e
        } finally {
            progress = 0f
        }
    }

    val below = stack.pages.getOrNull(stack.depth - 2)
    Box(Modifier.fillMaxSize()) {
        if (progress > 0f && below != null) {
            PageWithState(states, stack, stack.depth - 2, below, content)
            // Once per swipe, for the emulator checks (they can't read the screen mid-swipe).
            if (BuildConfig.DEBUG) {
                LaunchedEffect(Unit) { Log.d("GestureMate", "back preview: ${below.encode()} under ${stack.top.encode()}") }
            }
        }
        AnimatedContent(
            // The stack itself, so a page sliding away keeps the opening it was shown with (an Edit
            // relaunch starts a new opening: without this the outgoing page would jump to the top).
            targetState = stack,
            contentKey = { "${it.opening}:${it.depth}:${it.top.encode()}" },
            transitionSpec = {
                val dir = pageSlide(initialState, targetState)
                if (swiped || dir == 0) {
                    swiped = false
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    // The new page pushes the old one aside (forward goes left). No fading:
                    // a fade-through leaves the screen blank for a moment, which flashes.
                    slideInHorizontally(tween(280)) { dir * it }
                        .togetherWith(slideOutHorizontally(tween(280)) { -dir * it })
                }
            },
            label = "page",
            modifier = Modifier.graphicsLayer {
                val p = progress
                if (p > 0f) {
                    val scale = 1f - 0.1f * p
                    scaleX = scale
                    scaleY = scale
                    translationX = (if (fromLeft) 1f else -1f) * p * 24.dp.toPx()
                    shape = RoundedCornerShape(32.dp)
                    clip = true
                }
            },
        ) { shown -> PageWithState(states, shown, shown.depth - 1, shown.top, content) }
    }
}

/**
 * Which way the pages slide from [from] to [to]: 1 forward, -1 back, 0 not at all (the same page
 * at the same depth, e.g. search opening a Home row: Home must not slide onto itself).
 */
fun pageSlide(from: BackStack, to: BackStack): Int = when {
    to.depth > from.depth -> 1
    to.depth < from.depth -> -1
    to.top == from.top -> 0
    else -> -1
}

@Composable
private fun PageWithState(states: PageStates, stack: BackStack, place: Int, page: Page, content: @Composable (Page) -> Unit) {
    // Remembered: a page sliding away after Back keeps its own state while it goes.
    val state = remember(stack.opening, place, page) { states.of(stack, place, page) }
    CompositionLocalProvider(LocalPageState provides state) { content(page) }
}
