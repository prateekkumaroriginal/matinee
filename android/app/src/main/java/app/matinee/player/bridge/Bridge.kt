package app.matinee.player.bridge

import app.matinee.player.data.History
import app.matinee.player.data.HistoryEntry
import app.matinee.player.data.Settings
import app.matinee.player.data.Video
import app.matinee.player.playback.PlayItem
import app.matinee.player.playback.Playback

/** Carries news from the engine to the TypeScript side, if it is running. */
object Bridge {
    @Volatile
    var module: MatineeModule? = null

    /** Screens on display. With none, nobody is looking and position updates would only cost battery. */
    var screens = 0

    fun settingsChanged() = send { settings(Settings.all()) }
    fun libraryChanged() = send { libraryChanged() }
    fun historyChanged(entry: HistoryEntry) = send { history(describe(entry)) }
    fun playerState() = send { playerState(Playback.describeState()) }
    fun queue() = send { queue(Playback.queue.map(::describe)) }
    fun playerBack() = send { playerBack() }

    fun progress() {
        if (screens > 0) send { progress(Playback.describeProgress()) }
    }

    /** True once the TypeScript side is up and listening. */
    val ready: Boolean get() = module?.listening == true

    private inline fun send(block: MatineeModule.Sender.() -> Unit) {
        module?.takeIf { it.listening }?.let { it.sender.block() }
    }

    fun history(): List<Map<String, Any?>> = History.entries.values.map(::describe)

    fun describe(item: PlayItem): Map<String, Any?> = buildMap {
        put("uri", item.uri)
        put("title", item.title)
        item.path?.let { put("path", it) }
    }

    private fun describe(e: HistoryEntry): Map<String, Any?> = mapOf(
        "uri" to e.uri, "title" to e.title, "positionMs" to e.positionMs, "durationMs" to e.durationMs,
        "playedAt" to e.playedAt, "finished" to e.finished,
    )

    fun describe(v: Video): Map<String, Any?> = mapOf(
        "uri" to v.uri.toString(), "name" to v.name, "durationMs" to v.durationMs, "sizeBytes" to v.sizeBytes,
        "width" to v.width, "height" to v.height, "addedAtSec" to v.addedAtSec, "folderId" to v.folderId,
        "folderName" to v.folderName, "path" to v.path, "mimeType" to v.mimeType,
    )
}
