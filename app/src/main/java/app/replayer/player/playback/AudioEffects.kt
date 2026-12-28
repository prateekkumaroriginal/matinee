package app.replayer.player.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import app.replayer.player.data.Settings

/** Equalizer, bass boost and the louder-than-100% volume boost, bound to one audio session. */
class AudioEffects(sessionId: Int) {
    class Band(val index: Short, val centerHz: Int)

    // Any of these can be missing on a given phone, in which case the matching control is hidden.
    private val equalizer = runCatching { Equalizer(0, sessionId) }.getOrNull()
    private val bass = runCatching { BassBoost(0, sessionId) }.getOrNull()?.takeIf { it.strengthSupported }
    private val loudness = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()

    val hasEqualizer get() = equalizer != null
    val hasBass get() = bass != null
    val hasBoost get() = loudness != null

    val bands: List<Band> = runCatching {
        equalizer?.let { eq -> List(eq.numberOfBands.toInt()) { Band(it.toShort(), eq.getCenterFreq(it.toShort()) / 1000) } }
    }.getOrNull().orEmpty()

    /** Band gain limits, in millibels. */
    val range: IntRange = runCatching { equalizer?.bandLevelRange?.let { it[0]..it[1] } }.getOrNull() ?: -1500..1500

    val presets: List<String> = runCatching {
        equalizer?.let { eq -> List(eq.numberOfPresets.toInt()) { eq.getPresetName(it.toShort()) } }
    }.getOrNull().orEmpty()

    /** 0 = normal volume, 1 = maximum boost (about four times the amplitude). */
    var boost by mutableFloatStateOf(0f)
        private set

    init {
        applySettings()
    }

    fun changeBoost(value: Float) {
        boost = if (loudness == null) 0f else value.coerceIn(0f, 1f)
        runCatching {
            loudness?.setTargetGain((boost * MAX_BOOST_MB).toInt())
            loudness?.enabled = boost > 0f
        }
    }

    fun levels(): List<Int> {
        val saved = Settings.eqBands.split(',').mapNotNull { it.toIntOrNull() }
        return List(bands.size) { saved.getOrElse(it) { 0 } }
    }

    fun setLevel(band: Int, level: Int) {
        Settings.eqBands = levels().toMutableList().also { it[band] = level }.joinToString(",")
        Settings.eqPreset = -1
        Settings.eqEnabled = true
        applySettings()
    }

    fun usePreset(preset: Int) {
        runCatching {
            equalizer?.usePreset(preset.toShort())
            Settings.eqBands = bands.joinToString(",") { equalizer!!.getBandLevel(it.index).toString() }
        }
        Settings.eqPreset = preset
        Settings.eqEnabled = true
        applySettings()
    }

    fun applySettings() {
        runCatching {
            equalizer?.let { eq ->
                levels().forEachIndexed { i, level -> eq.setBandLevel(i.toShort(), level.coerceIn(range).toShort()) }
                eq.enabled = Settings.eqEnabled
            }
        }
        runCatching {
            bass?.setStrength(Settings.bassBoost.toShort())
            bass?.enabled = Settings.eqEnabled && Settings.bassBoost > 0
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bass?.release() }
        runCatching { loudness?.release() }
    }

    private companion object {
        const val MAX_BOOST_MB = 1200
    }
}
