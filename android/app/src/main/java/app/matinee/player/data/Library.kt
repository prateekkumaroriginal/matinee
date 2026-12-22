package app.matinee.player.data

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import app.matinee.player.bridge.Bridge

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
)

/** Every video on the device, as indexed by MediaStore. */
object Library {
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private var observing = false

    fun init(context: Context) {
        app = context.applicationContext
    }

    /** Tells the library screen when files come and go. Copying many files counts as one change. */
    @Synchronized
    fun observe() {
        if (observing) return
        observing = true
        val report = Runnable { Bridge.libraryChanged() }
        app.contentResolver.registerContentObserver(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true,
            object : ContentObserver(main) {
                override fun onChange(selfChange: Boolean) {
                    main.removeCallbacks(report)
                    main.postDelayed(report, 500)
                }
            },
        )
    }

    fun query(): List<Video> {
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
}
