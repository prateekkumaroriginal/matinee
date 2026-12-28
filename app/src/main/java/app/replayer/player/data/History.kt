package app.replayer.player.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateMapOf
import org.json.JSONArray
import org.json.JSONObject

data class HistoryEntry(
    val uri: String,
    val title: String,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val playedAt: Long = 0,
    val finished: Boolean = false,
    /** Files the user attached by hand; copies live in the app's private storage. */
    val subtitles: List<String> = emptyList(),
) {
    val progress: Float
        get() = if (finished) 1f else if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** What has been watched and where it stopped, keyed by video uri. */
object History {
    private const val MAX_ENTRIES = 1000
    private lateinit var prefs: SharedPreferences
    val entries = mutableStateMapOf<String, HistoryEntry>()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("history", Context.MODE_PRIVATE)
        for ((uri, raw) in prefs.all) {
            runCatching { entries[uri] = decode(uri, raw as String) }
        }
    }

    operator fun get(uri: String): HistoryEntry? = entries[uri]

    fun recordPosition(uri: String, title: String, positionMs: Long, durationMs: Long) {
        // The last few seconds are credits: treat them as watched rather than resuming into them.
        val finished = durationMs > 0 && positionMs >= durationMs - minOf(5_000L, durationMs / 20)
        put(
            (entries[uri] ?: HistoryEntry(uri, title)).copy(
                title = title,
                positionMs = if (finished) 0 else positionMs,
                durationMs = durationMs,
                playedAt = System.currentTimeMillis(),
                finished = finished,
            )
        )
    }

    fun addSubtitle(uri: String, title: String, path: String) {
        val entry = entries[uri] ?: HistoryEntry(uri, title)
        put(entry.copy(subtitles = (entry.subtitles - path) + path))
    }

    fun remove(uri: String) {
        entries.remove(uri)
        prefs.edit().remove(uri).apply()
    }

    fun clear() {
        entries.clear()
        prefs.edit().clear().apply()
    }

    fun recent(): List<HistoryEntry> = entries.values.filter { it.playedAt > 0 }.sortedByDescending { it.playedAt }

    private fun put(entry: HistoryEntry) {
        entries[entry.uri] = entry
        val editor = prefs.edit().putString(entry.uri, encode(entry))
        if (entries.size > MAX_ENTRIES) {
            entries.values.minByOrNull { it.playedAt }?.let {
                entries.remove(it.uri)
                editor.remove(it.uri)
            }
        }
        editor.apply()
    }

    private fun encode(e: HistoryEntry) = JSONObject()
        .put("t", e.title).put("p", e.positionMs).put("d", e.durationMs)
        .put("at", e.playedAt).put("f", e.finished).put("s", JSONArray(e.subtitles)).toString()

    private fun decode(uri: String, raw: String): HistoryEntry {
        val o = JSONObject(raw)
        val subs = o.optJSONArray("s")
        return HistoryEntry(
            uri, o.getString("t"), o.getLong("p"), o.getLong("d"), o.getLong("at"), o.getBoolean("f"),
            List(subs?.length() ?: 0) { subs!!.getString(it) },
        )
    }
}
