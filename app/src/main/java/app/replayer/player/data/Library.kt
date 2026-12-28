package app.replayer.player.data

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.replayer.player.playback.Subtitles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Video(
    val uri: Uri,
    val name: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val addedAtSec: Long,
    val modifiedAtSec: Long,
    val folderId: String,
    val folderName: String,
    val path: String,
    val mimeType: String,
) {
    val key: String get() = uri.toString()
    val title: String get() = name.substringBeforeLast('.')
    val isNew: Boolean
        get() = System.currentTimeMillis() / 1000 - addedAtSec < 7 * 86_400 && (History[key]?.playedAt ?: 0L) == 0L
}

data class Folder(val id: String, val name: String, val videos: List<Video>) {
    val sizeBytes = videos.sumOf { it.sizeBytes }
    val newCount: Int get() = videos.count { it.isNew }
}

/** Every video on the device, as indexed by MediaStore. Refreshes itself when files change. */
object Library {
    private lateinit var app: Context
    private lateinit var damage: DamageCheck
    private val scope = MainScope()
    private var job: Job? = null
    private var subtitleJob: Job? = null
    private var observing = false

    var videos by mutableStateOf<List<Video>>(emptyList())
        private set
    /** Keys of the videos that are incomplete or can't be opened. Fills in as files are checked. */
    var damaged by mutableStateOf<Set<String>>(emptySet())
        private set
    /** The videos to list: all of them, or only the healthy ones if that is what the user prefers. */
    val visible: List<Video>
        get() = if (Settings.showDamaged) videos else videos.filterNot { it.key in damaged }
    var loading by mutableStateOf(true)
        private set

    fun init(context: Context) {
        app = context.applicationContext
        damage = DamageCheck(app)
    }

    fun refresh(debounceMs: Long = 0) {
        if (!observing) {
            observing = true
            app.contentResolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) = refresh(debounceMs = 500)
                },
            )
            app.contentResolver.registerContentObserver(
                MediaStore.Files.getContentUri("external"), true,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) = refreshSubtitles(debounceMs = 500)
                },
            )
        }
        refreshSubtitles(debounceMs)
        job?.cancel()
        job = scope.launch {
            delay(debounceMs)
            val (found, known) = withContext(Dispatchers.IO) {
                val list = runCatching { query() }.getOrNull()
                if (list != null) damage.forgetMissing(list)
                list.orEmpty().let { it to it.associateWith(damage::known) }
            }
            damaged = known.filterValues { it == true }.keys.mapTo(HashSet()) { it.key }
            videos = found
            loading = false
            for (video in found) if (known[video] == null) {
                if (withContext(Dispatchers.IO) { runCatching { damage.check(video) }.getOrDefault(false) }) damaged += video.key
            }
        }
    }

    private fun refreshSubtitles(debounceMs: Long) {
        subtitleJob?.cancel()
        subtitleJob = scope.launch {
            delay(debounceMs)
            withContext(Dispatchers.IO) { Subtitles.refreshIndex(app) }
        }
    }

    fun find(uri: String): Video? = videos.find { it.key == uri }

    fun sorted(list: List<Video>): List<Video> {
        val order: Comparator<Video> = when (Settings.sortBy) {
            SortBy.Name -> compareBy(NaturalOrder) { it.name }
            SortBy.Date -> compareBy { it.addedAtSec }
            SortBy.Length -> compareBy { it.durationMs }
            SortBy.Size -> compareBy { it.sizeBytes }
        }
        return list.sortedWith(if (Settings.sortDescending) order.reversed() else order)
    }

    fun folders(): List<Folder> = visible.groupBy { it.folderId }
        .map { (id, list) -> Folder(id, list.first().folderName, sorted(list)) }
        .sortedWith(compareBy(NaturalOrder) { it.name })

    private fun query(): List<Video> {
        @Suppress("DEPRECATION")
        val columns = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.BUCKET_ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DATE_MODIFIED,
        )
        val base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val result = ArrayList<Video>()
        app.contentResolver.query(base, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val path = c.getString(9).orEmpty()
                result += Video(
                    uri = ContentUris.withAppendedId(base, c.getLong(0)),
                    name = c.getString(1) ?: path.substringAfterLast('/').ifEmpty { "Untitled" },
                    durationMs = c.getLong(2),
                    sizeBytes = c.getLong(3),
                    width = c.getInt(4),
                    height = c.getInt(5),
                    addedAtSec = c.getLong(6),
                    modifiedAtSec = c.getLong(11),
                    folderId = c.getString(7) ?: "root",
                    folderName = c.getString(8) ?: "Internal storage",
                    path = path,
                    mimeType = c.getString(10) ?: "video/*",
                )
            }
        }
        return result
    }

    /** Whether the system lets an app ask to rename or delete files it does not own. */
    val canModify get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
}
