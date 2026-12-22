package app.matinee.player

import app.matinee.player.playback.Subtitles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitlesTest {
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
