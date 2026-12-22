package app.matinee.player

import app.matinee.player.data.NaturalOrder
import app.matinee.player.data.formatSpeed
import app.matinee.player.data.formatTime
import app.matinee.player.playback.Subtitles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test fun times() {
        assertEquals("0:00", formatTime(0))
        assertEquals("1:15", formatTime(75_000))
        assertEquals("1:01:15", formatTime(3_675_000))
    }

    @Test fun speeds() {
        assertEquals("1×", formatSpeed(1f))
        assertEquals("1.25×", formatSpeed(1.25f))
        assertEquals("0.5×", formatSpeed(0.5f))
    }

    @Test fun episodesSortByNumber() {
        val names = listOf("Show 10.mkv", "Show 2.mkv", "show 1.mkv", "Show 02b.mkv")
        assertEquals(listOf("show 1.mkv", "Show 2.mkv", "Show 02b.mkv", "Show 10.mkv"), names.sortedWith(NaturalOrder))
    }

    @Test fun naturalOrderSurvivesHugeNumbers() {
        val a = "clip 99999999999999999999999"
        assertTrue(NaturalOrder.compare(a, a + "0") < 0)
        assertEquals(0, NaturalOrder.compare(a, a))
    }

    @Test fun sidecarNames() {
        assertTrue(Subtitles.matches("Film", "Film.srt"))
        assertTrue(Subtitles.matches("Film", "film.en.SRT"))
        assertFalse(Subtitles.matches("Film", "Film 2.srt"))
        assertFalse(Subtitles.matches("Film", "Film.txt"))
    }

    @Test fun sidecarLanguage() {
        assertEquals("en", Subtitles.languageOf("Film.en.srt"))
        assertNull(Subtitles.languageOf("Film.srt"))
        assertNull(Subtitles.languageOf("Film.zzz.srt"))
    }

    @Test fun legacyEncodings() {
        assertEquals("Café", Subtitles.decode("Café".toByteArray(Charsets.UTF_8), "fr"))
        assertEquals("Café", Subtitles.decode("Café".toByteArray(charset("windows-1252")), "fr"))
        assertEquals("Привет", Subtitles.decode("Привет".toByteArray(charset("windows-1251")), "ru"))
        assertEquals("Hi", Subtitles.decode(byteArrayOf(-1, -2) + "Hi".toByteArray(Charsets.UTF_16LE), "en"))
    }
}
