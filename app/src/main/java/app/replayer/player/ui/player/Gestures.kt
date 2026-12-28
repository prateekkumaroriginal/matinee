package app.replayer.player.ui.player

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

enum class Zone { Left, Center, Right }
enum class Drag { Seek, Brightness, Volume, Hold, Zoom }

interface GestureHandler {
    val doubleTapEnabled: Boolean

    /** Return false when a gesture is switched off; the touch is then ignored until the finger lifts. */
    fun onStart(drag: Drag): Boolean

    /** [fraction] of the screen covered since the drag began: right and up are positive. */
    fun onDrag(drag: Drag, fraction: Float)
    fun onZoom(zoom: Float, pan: Offset)
    fun onEnd(drag: Drag)
    fun onTap()
    fun onDoubleTap(zone: Zone)
}

/** One finger seeks, dims or changes volume; two fingers zoom; holding still speeds up. */
fun Modifier.playerGestures(handler: GestureHandler): Modifier = pointerInput(handler) {
    // Swipes that start at the very top or bottom belong to the system bars.
    val systemEdge = 28.dp.toPx()

    fun zoneOf(x: Float) = when {
        x < size.width * 0.35f -> Zone.Left
        x > size.width * 0.65f -> Zone.Right
        else -> Zone.Center
    }

    awaitEachGesture {
        val down = awaitFirstDown()
        val fromEdge = down.position.y < systemEdge || down.position.y > size.height - systemEdge
        val slop = viewConfiguration.touchSlop
        val holdDeadline = SystemClock.uptimeMillis() + viewConfiguration.longPressTimeoutMillis
        var origin = down.position
        var active: Drag? = null
        var ignored = false

        try {
            while (true) {
                val event = if (active == null && !ignored) {
                    withTimeoutOrNull((holdDeadline - SystemClock.uptimeMillis()).coerceAtLeast(1)) { awaitPointerEvent() }
                } else {
                    awaitPointerEvent()
                }
                if (event == null) {
                    if (handler.onStart(Drag.Hold)) active = Drag.Hold else ignored = true
                    continue
                }
                val pressed = event.changes.filter { it.pressed }
                if (pressed.isEmpty()) break

                if (active == null && !ignored) {
                    val delta = pressed.first().position - down.position
                    if (pressed.size >= 2) {
                        if (handler.onStart(Drag.Zoom)) active = Drag.Zoom else ignored = true
                    } else if (delta.getDistance() > slop) {
                        val drag = when {
                            abs(delta.x) > abs(delta.y) -> Drag.Seek
                            down.position.x < size.width / 2 -> Drag.Brightness
                            else -> Drag.Volume
                        }
                        origin = pressed.first().position
                        if (!fromEdge && handler.onStart(drag)) active = drag else ignored = true
                    }
                }
                val finger = pressed.find { it.id == down.id }
                when (val drag = active) {
                    Drag.Zoom -> if (pressed.size >= 2) handler.onZoom(event.calculateZoom(), event.calculatePan())
                    Drag.Seek -> if (finger != null) handler.onDrag(drag, (finger.position.x - origin.x) / size.width)
                    Drag.Brightness, Drag.Volume ->
                        if (finger != null) handler.onDrag(drag, (origin.y - finger.position.y) / size.height)
                    Drag.Hold, null -> Unit
                }
                event.changes.forEach { it.consume() }
            }
        } finally {
            active?.let(handler::onEnd)
        }

        if (active != null || ignored) return@awaitEachGesture
        if (!handler.doubleTapEnabled) return@awaitEachGesture handler.onTap()

        var next = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown() }
            ?: return@awaitEachGesture handler.onTap()
        while (true) {
            next.consume()
            val zone = zoneOf(next.position.x)
            handler.onDoubleTap(zone)
            waitForUpOrCancellation()
            if (zone == Zone.Center) break
            // Keep tapping to keep skipping.
            next = withTimeoutOrNull(600) { awaitFirstDown() } ?: break
        }
    }
}
