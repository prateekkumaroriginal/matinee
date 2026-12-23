package app.matinee.player.data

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
    private val scope = MainScope()
    private var job: Job? = null
    private var observing = false

    var videos by mutableStateOf<List<Video>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set

    fun init(context: Context) {
        app = context.applicationContext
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
        }
        job?.cancel()
        job = scope.launch {
            delay(debounceMs)
            videos = withContext(Dispatchers.IO) { runCatching { query() }.getOrDefault(emptyList()) }
            loading = false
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

    fun folders(): List<Folder> = videos.groupBy { it.folderId }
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
