package com.gesturemate.app

import androidx.compose.foundation.ScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.saveable.Saver

/** How far a page is scrolled: its content and its collapsing title bar. */
@OptIn(ExperimentalMaterial3Api::class)
class PageState(val scroll: ScrollState, val bar: TopAppBarState)

/** The state of the page being shown, given to it by [PagesHost]. Null outside the host. */
val LocalPageState = compositionLocalOf<PageState?> { null }

/**
 * Where each open page is scrolled to, so Back lands where you were on the page underneath, as in
 * Android's own Settings. Held outside the pages because a page covered by another leaves the
 * screen, and its own remembered state with it. Keyed by the page's place in the stack and the
 * stack's opening: a page that's closed and opened again, or opened afresh from outside (the
 * panel's Edit button), starts at the top. Saved positions are keyed by place only, because a
 * stack restored after rotation is a new opening of the same pages.
 */
@OptIn(ExperimentalMaterial3Api::class)
class PageStates(saved: Map<String, FloatArray> = emptyMap()) {
    private val restored = saved.toMutableMap()
    private val live = mutableMapOf<String, PageState>()

    fun of(stack: BackStack, place: Int, page: Page): PageState {
        val key = key(place, page)
        return live.getOrPut("${stack.opening}:$key") {
            val s = restored.remove(key)
            PageState(
                ScrollState(s?.get(0)?.toInt() ?: 0),
                // The bar's limit is saved too: a bar restored fully collapsed never measures it
                // again, and without it the bar counts as expanded and shows no title.
                TopAppBarState(s?.getOrNull(3) ?: -Float.MAX_VALUE, s?.get(1) ?: 0f, s?.get(2) ?: 0f),
            )
        }
    }

    /** Forgets pages that are no longer in [stack]. */
    fun keep(stack: BackStack) {
        val open = stack.pages.mapIndexed { i, p -> key(i, p) }.toSet()
        live.keys.retainAll(open.map { "${stack.opening}:$it" }.toSet())
        restored.keys.retainAll(open)
    }

    fun save(): HashMap<String, FloatArray> {
        val out = HashMap<String, FloatArray>(restored)
        live.forEach { (k, s) -> out[k.substringAfter(':')] = floatArrayOf(s.scroll.value.toFloat(), s.bar.heightOffset, s.bar.contentOffset, s.bar.heightOffsetLimit) }
        return out
    }

    private fun key(place: Int, page: Page) = "$place:${page.encode()}"

    companion object {
        val saver = Saver<PageStates, HashMap<String, FloatArray>>(save = { it.save() }, restore = { PageStates(it) })
    }
}
