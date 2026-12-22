package app.matinee.player.data

import android.content.Context
import android.content.SharedPreferences
import app.matinee.player.bridge.Bridge
import java.util.concurrent.ConcurrentHashMap
import kotlin.properties.PropertyDelegateProvider
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * User preferences. The app's screens are written in TypeScript and change these through [update];
 * they are stored here because playback needs them when no screen is open. Each property's name is
 * its key, and the TypeScript side has the same list in src/stores/settings.ts.
 */
object Settings {
    private lateinit var prefs: SharedPreferences
    private val defaults = LinkedHashMap<String, Any>()
    private val values = ConcurrentHashMap<String, Any>()

    // Library
    val theme by pref("System")
    val accent by pref("Vermilion")
    val grid by pref(false)
    val sortBy by pref("Name")
    val sortDescending by pref(false)
    val recentUrls by pref("")

    // Playback
    val resume by pref(true)
    val autoNext by pref(true)
    val background by pref(false)
    val pipOnHome by pref(true)
    val orientation by pref("MatchVideo")
    var softwareDecoder by pref(false)
    val loop by pref("Off")
    val shuffle by pref(false)
    val rememberSpeed by pref(false)
    var speed by pref(1f)

    // Gestures
    val gestureSeek by pref(true)
    val gestureBrightness by pref(true)
    val gestureVolume by pref(true)
    val gestureZoom by pref(true)
    val gestureDoubleTap by pref(true)
    val gestureHoldSpeed by pref(true)
    val seekStepSec by pref(10)
    var brightness by pref(-1f)

    // Subtitles
    val subSize by pref(1f)
    val subColor by pref(0xFFFFFFFF.toInt())
    val subBackground by pref(0f)
    val subBold by pref(false)
    val subBottom by pref(0.06f)
    var subLanguage by pref("")
    var audioLanguage by pref("")

    // Equalizer
    var eqEnabled by pref(false)
    var eqPreset by pref(-1)
    var eqBands by pref("")
    val bassBoost by pref(0)

    fun init(context: Context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        for ((key, default) in defaults) values[key] = runCatching { read(key, default) }.getOrDefault(default)
    }

    fun all(): Map<String, Any> = HashMap(values)

    /** Stores changes made on screen. Numbers arrive as doubles, whatever they are here. */
    fun update(patch: Map<String, Any?>) {
        val editor = prefs.edit()
        for ((key, value) in patch) {
            val typed: Any = when (defaults[key]) {
                is Boolean -> value as? Boolean
                is Int -> (value as? Number)?.toInt()
                is Float -> (value as? Number)?.toFloat()
                is String -> value as? String
                else -> null
            } ?: continue
            values[key] = typed
            editor.write(key, typed)
        }
        editor.apply()
    }

    private fun read(key: String, default: Any): Any = when (default) {
        is Boolean -> prefs.getBoolean(key, default)
        is Int -> prefs.getInt(key, default)
        is Float -> prefs.getFloat(key, default)
        else -> prefs.getString(key, default as String)!!
    }

    private fun SharedPreferences.Editor.write(key: String, value: Any) {
        when (value) {
            is Boolean -> putBoolean(key, value)
            is Int -> putInt(key, value)
            is Float -> putFloat(key, value)
            is String -> putString(key, value)
        }
    }

    private fun <T : Any> pref(default: T) = PropertyDelegateProvider<Settings, ReadWriteProperty<Settings, T>> { _, property ->
        defaults[property.name] = default
        object : ReadWriteProperty<Settings, T> {
            @Suppress("UNCHECKED_CAST")
            override fun getValue(thisRef: Settings, property: KProperty<*>): T = values[property.name] as T

            /** A change made by the engine itself, so the screens have to be told. */
            override fun setValue(thisRef: Settings, property: KProperty<*>, value: T) {
                if (values.put(property.name, value) == value) return
                prefs.edit().apply { write(property.name, value) }.apply()
                Bridge.settingsChanged()
            }
        }
    }
}
