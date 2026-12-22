package app.matinee.player.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class SortBy(val label: String) { Name("Name"), Date("Date added"), Length("Length"), Size("Size") }
enum class ThemeMode(val label: String) { System("Match system"), Dark("Dark"), Light("Light") }
enum class Orientation(val label: String) { MatchVideo("Match the video"), AutoRotate("Follow the phone"), Landscape("Always landscape") }
enum class LoopMode(val label: String) { Off("Off"), One("This video"), All("Whole list") }

/** User preferences. Every property is Compose state, so reading one in a composable subscribes to it. */
object Settings {
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    }

    // Library
    var theme by enumPref("theme", ThemeMode.System)
    var grid by pref("grid", false)
    var sortBy by enumPref("sortBy", SortBy.Name)
    var sortDescending by pref("sortDescending", false)
    var recentUrls by pref("recentUrls", "")

    // Playback
    var resume by pref("resume", true)
    var autoNext by pref("autoNext", true)
    var background by pref("background", false)
    var pipOnHome by pref("pipOnHome", true)
    var orientation by enumPref("orientation", Orientation.MatchVideo)
    var softwareDecoder by pref("softwareDecoder", false)
    var loop by enumPref("loop", LoopMode.Off)
    var shuffle by pref("shuffle", false)
    var rememberSpeed by pref("rememberSpeed", false)
    var speed by pref("speed", 1f)

    // Gestures
    var gestureSeek by pref("gestureSeek", true)
    var gestureBrightness by pref("gestureBrightness", true)
    var gestureVolume by pref("gestureVolume", true)
    var gestureZoom by pref("gestureZoom", true)
    var gestureDoubleTap by pref("gestureDoubleTap", true)
    var gestureHoldSpeed by pref("gestureHoldSpeed", true)
    var seekStepSec by pref("seekStepSec", 10)
    var brightness by pref("brightness", -1f)

    // Subtitles
    var subSize by pref("subSize", 1f)
    var subColor by pref("subColor", 0xFFFFFFFF.toInt())
    var subBackground by pref("subBackground", 0f)
    var subBold by pref("subBold", false)
    var subBottom by pref("subBottom", 0.06f)
    var subLanguage by pref("subLanguage", "")
    var audioLanguage by pref("audioLanguage", "")

    // Equalizer
    var eqEnabled by pref("eqEnabled", false)
    var eqPreset by pref("eqPreset", -1)
    var eqBands by pref("eqBands", "")
    var bassBoost by pref("bassBoost", 0)

    private fun <T : Any> pref(key: String, default: T) = Pref({ read(key, default) }, { write(key, it) })

    private inline fun <reified E : Enum<E>> enumPref(key: String, default: E) = Pref(
        { enumValues<E>().find { it.name == prefs.getString(key, null) } ?: default },
        { prefs.edit().putString(key, it.name).apply() },
    )

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> read(key: String, default: T): T = when (default) {
        is Boolean -> prefs.getBoolean(key, default)
        is Int -> prefs.getInt(key, default)
        is Float -> prefs.getFloat(key, default)
        is String -> prefs.getString(key, default)!!
        else -> error("Unsupported preference type")
    } as T

    private fun write(key: String, value: Any) = prefs.edit().apply {
        when (value) {
            is Boolean -> putBoolean(key, value)
            is Int -> putInt(key, value)
            is Float -> putFloat(key, value)
            is String -> putString(key, value)
        }
    }.apply()

    private class Pref<T : Any>(
        private val load: () -> T,
        private val store: (T) -> Unit,
    ) : ReadWriteProperty<Any?, T> {
        private var state: MutableState<T>? = null
        private fun state() = state ?: mutableStateOf(load()).also { state = it }
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state().value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state().value = value
            store(value)
        }
    }
}
