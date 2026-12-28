package app.replayer.player

import app.replayer.player.playback.PgsDecoder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PgsTest {
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
    private fun segment(type: Int, vararg body: Int) = bytes(type, body.size shr 8, body.size and 255, *body)

    /** A 200 × 100 canvas showing shapes at the given x, y. */
    private fun screen(state: Int, vararg objects: Triple<Int, Int, Int>) = segment(
        0x16, 0, 200, 0, 100, 0x10, 0, 1, state, 0, 0, objects.size,
        *objects.flatMap { (id, x, y) -> listOf(0, id, 0, 0, 0, x, 0, y) }.toIntArray(),
    )
    private val palette = segment(0x14, 0, 0, 1, 255, 128, 128, 255, 2, 0, 128, 128, 255)
    private fun shape(id: Int, w: Int, h: Int, vararg data: Int) =
        segment(0x15, 0, id, 0, 0xC0, 0, 0, data.size + 4, 0, w, 0, h, *data)
    private val dialogue = shape(0, 3, 1, 1, 2, 1, 0, 0)
    private val sign = shape(1, 2, 2, 0, 0x82, 2, 0, 0, 0, 2, 0, 0)
    private val end = segment(0x80)

    @Test fun twoPicturesKeepTheirOwnPlaceAndImage() {
        val (a, b) = PgsDecoder().decode(screen(0x80, Triple(0, 50, 90), Triple(1, 60, 5)) + palette + dialogue + sign + end)
        assertEquals(listOf(50, 90, 3, 1), listOf(a.x, a.y, a.width, a.height))
        assertArrayEquals(intArrayOf(white, black, white), a.pixels)
        assertEquals(listOf(60, 5, 2, 2), listOf(b.x, b.y, b.width, b.height))
        assertArrayEquals(intArrayOf(black, black, 0, 0), b.pixels)
        assertEquals(200 to 100, a.planeWidth to a.planeHeight)
    }

    @Test fun laterMomentsReusePicturesUntilAFreshStart() {
        val decoder = PgsDecoder()
        decoder.decode(screen(0x80, Triple(0, 50, 90)) + palette + dialogue + end)
        assertEquals(70, decoder.decode(screen(0, Triple(0, 70, 90)) + end).single().x)
        assertTrue(decoder.decode(screen(0x80, Triple(0, 70, 90)) + end).isEmpty())
    }

    @Test fun splitPicturesAreJoined() {
        val first = segment(0x15, 0, 0, 0, 0x80, 0, 0, 9, 0, 3, 0, 1, 1)
        val rest = segment(0x15, 0, 0, 0, 0x40, 2, 1, 0, 0)
        val picture = PgsDecoder().decode(screen(0x80, Triple(0, 0, 0)) + palette + first + rest + end).single()
        assertArrayEquals(intArrayOf(white, black, white), picture.pixels)
    }

    @Test fun emptyScreenClearsAndDamageIsHarmless() {
        assertTrue(PgsDecoder().decode(screen(0x80) + palette + end).isEmpty())
        val whole = screen(0x80, Triple(0, 50, 90), Triple(1, 60, 5)) + palette + dialogue + sign + end
        for (length in whole.indices) PgsDecoder().decode(whole.copyOf(length))
    }
}
