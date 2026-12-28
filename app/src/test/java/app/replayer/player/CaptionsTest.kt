package app.replayer.player

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntRect
import androidx.media3.common.text.Cue
import app.replayer.player.ui.player.arrange
import app.replayer.player.ui.player.inkBounds
import app.replayer.player.ui.player.repaint
import app.replayer.player.ui.player.riseOf
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptionsTest {
    private val white = 0xFFFFFFFF.toInt()
    private val yellow = 0xFFFFFF00.toInt()
    private val black = 0xFF000000.toInt()
    private val green = 0xFF00FF00.toInt()
    private val area = Size(1000f, 500f)

    @Test fun lettersTakeTheColorAndOutlinesStayDark() {
        assertArrayEquals(intArrayOf(0, black, green, black), repaint(intArrayOf(0, black, white, black), 4, 1, green, 0))
        // Whatever colour the letters had, white means white.
        assertArrayEquals(intArrayOf(black, white), repaint(intArrayOf(black, yellow), 2, 1, white, 0))
    }

    @Test fun boldWidensLettersAndOutline() {
        assertArrayEquals(
            intArrayOf(0, black, white, white, white, black, 0),
            repaint(intArrayOf(0, 0, black, white, black, 0, 0), 7, 1, white, 1),
        )
    }

    @Test fun emptyMarginsAreIgnored() {
        assertEquals(IntRect(1, 1, 3, 2), inkBounds(intArrayOf(0, 0, 0, 0, white, white, 0, 0, 0), 3, 3))
        assertNull(inkBounds(IntArray(9), 3, 3))
    }

    @Test fun dialogueFollowsSizeAndHeight() {
        val box = arrange(listOf(Rect(400f, 440f, 600f, 480f)), listOf(true), area, 2f, 0.1f).single()
        assertEquals(Rect(300f, 370f, 700f, 450f), box)
    }

    @Test fun linesOfOneSubtitleStayApart() {
        val (a, b) = arrange(listOf(Rect(400f, 400f, 600f, 430f), Rect(400f, 440f, 600f, 470f)), listOf(true, true), area, 2f, 0f)
        assertEquals(20f, b.top - a.bottom, 0.01f)
        assertEquals(500f, b.bottom, 0.01f)
    }

    @Test fun picturesNeverOutgrowTheScreen() {
        val box = arrange(listOf(Rect(100f, 440f, 900f, 480f)), listOf(true), area, 2.5f, 0.1f).single()
        assertEquals(0f, box.left, 0.01f)
        assertEquals(1000f, box.right, 0.01f)
    }

    @Test fun signsStayWhereTheyAre() {
        val box = arrange(listOf(Rect(100f, 100f, 200f, 120f)), listOf(false), area, 1f, 0.4f).single()
        assertEquals(Rect(100f, 100f, 200f, 120f), box)
    }

    @Test fun onlyTextAtTheBottomIsMoved() {
        assertEquals(0f, riseOf(0.95f, Cue.LINE_TYPE_FRACTION, 0.95f, 1f)!!, 0.001f)
        assertEquals(0.1f, riseOf(0.85f, Cue.LINE_TYPE_FRACTION, 0.95f, 1f)!!, 0.001f)
        assertNull(riseOf(0.05f, Cue.LINE_TYPE_FRACTION, 0.95f, 1f))
        assertNull(riseOf(Cue.DIMEN_UNSET, Cue.TYPE_UNSET, 0.95f, 1f))
        assertEquals(0f, riseOf(-1f, Cue.LINE_TYPE_NUMBER, 1f, 1f)!!, 0.001f)
    }
}
