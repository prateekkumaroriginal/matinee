package app.replayer.player

import app.replayer.player.ui.slide
import org.junit.Assert.assertEquals
import org.junit.Test

class SlideTest {
    private val list = listOf("a", "b", "c", "d", "e")

    @Test fun selectsEverythingPassedOver() {
        assertEquals(setOf("b", "c", "d"), slide(emptySet(), list, "b", 3, select = true))
        assertEquals(setOf("a", "b"), slide(emptySet(), list, "b", 0, select = true))
        assertEquals(setOf("b"), slide(emptySet(), list, "b", 1, select = true))
    }

    @Test fun keepsWhatWasSelectedBefore() {
        // Sliding back from "e" to "c" leaves "e" selected only because it was before the slide.
        assertEquals(setOf("e", "b", "c"), slide(setOf("e"), list, "b", 2, select = true))
    }

    @Test fun startingOnASelectedItemUnselects() {
        assertEquals(setOf("a", "e"), slide(list.toSet(), list, "b", 3, select = false))
    }

    @Test fun survivesTheListChanging() {
        assertEquals(setOf("a"), slide(setOf("a"), list, "gone", 3, select = true))
        assertEquals(setOf("d", "e"), slide(emptySet(), list, "d", 99, select = true))
    }
}
