package app.replayer.player.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * A grid whose items can be selected by holding one and sliding over others without lifting.
 * [keys] are the items' keys in the order shown. Items must pass their holds to the given function.
 */
@Composable
fun SelectableGrid(
    columns: GridCells,
    keys: List<String>,
    pick: Selection,
    padding: PaddingValues,
    content: LazyGridScope.(onHold: (String) -> Unit) -> Unit,
) {
    val state = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val slider = remember { Slider(state) }
    SideEffect {
        slider.keys = keys
        slider.pick = pick
    }
    LazyVerticalGrid(
        columns,
        Modifier.fillMaxSize().pointerInput(rtl) {
            val edge = 72.dp.toPx()
            val topSpeed = 1000.dp.toPx()
            awaitEachGesture {
                // Watch before the items do. The item under the finger decides when a touch is a hold.
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                slider.release()
                var sliding: Job? = null
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val finger = event.changes.find { it.id == down.id } ?: break
                        if (!finger.pressed) break
                        if (!slider.holding) continue
                        event.changes.forEach { it.consume() }
                        if (sliding == null && (finger.position - down.position).getDistance() < viewConfiguration.touchSlop) continue
                        val x = if (rtl) size.width - finger.position.x else finger.position.x
                        slider.moveTo(Offset(x, finger.position.y))
                        if (sliding == null) sliding = scope.launch { slider.scrollAtEdges(edge, topSpeed) }
                    }
                } finally {
                    sliding?.cancel()
                    slider.release()
                }
            }
        },
        state,
        padding,
    ) { content(slider::hold) }
}

private class Slider(private val grid: LazyGridState) {
    var keys: List<String> = emptyList()
    lateinit var pick: Selection

    private var anchor: String? = null
    private var before: Set<String> = emptySet()
    private var selecting = true
    private var finger = Offset.Zero

    val holding get() = anchor != null

    fun hold(key: String) {
        anchor = key
        before = pick.keys
        selecting = key !in before
        pick.toggle(key)
    }

    fun release() {
        anchor = null
    }

    fun moveTo(position: Offset) {
        finger = position
        update()
    }

    private fun update() {
        val key = anchor ?: return
        val to = itemAt(finger) ?: return
        val now = slide(before, keys, key, to, selecting)
        if (now != pick.keys) pick.replace(now)
    }

    /** The item nearest to the finger, so gaps and the space after the last item count too. */
    private fun itemAt(position: Offset): Int? {
        val layout = grid.layoutInfo
        val y = position.y + layout.viewportStartOffset
        return layout.visibleItemsInfo.minWithOrNull(
            compareBy(
                { maxOf(it.offset.y - y, y - (it.offset.y + it.size.height), 0f) },
                { abs(it.offset.x + it.size.width / 2f - position.x) },
            )
        )?.index
    }

    /** Keeps the list moving while the finger rests near its top or bottom, faster closer to the edge. */
    suspend fun scrollAtEdges(edge: Float, topSpeed: Float) {
        var last = withFrameNanos { it }
        while (true) { // Until cancelled, which withFrameNanos notices.
            val now = withFrameNanos { it }
            val seconds = (now - last) / 1e9f
            last = now
            val height = grid.layoutInfo.viewportSize.height
            val push = when {
                finger.y < edge -> (finger.y - edge) / edge
                finger.y > height - edge -> (finger.y - (height - edge)) / edge
                else -> continue
            }
            grid.scrollBy(push.coerceIn(-1f, 1f) * topSpeed * seconds)
            update()
        }
    }
}

/**
 * The selection after a slide from [anchor] to the item at index [to]: what was selected [before],
 * with everything in between added, or removed when the slide began on a selected item.
 */
fun slide(before: Set<String>, keys: List<String>, anchor: String, to: Int, select: Boolean): Set<String> {
    val from = keys.indexOf(anchor)
    if (from < 0) return before
    val end = to.coerceIn(keys.indices)
    val passed = keys.subList(minOf(from, end), maxOf(from, end) + 1)
    return if (select) before + passed else before - passed.toSet()
}
