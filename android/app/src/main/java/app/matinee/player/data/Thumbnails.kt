package app.matinee.player.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/** Still frames, kept as small JPEGs in the cache folder so React Native can show them by path. */
object Thumbnails {
    private val slots = Semaphore(4)

    /** [version] changes when the file behind [uri] does. */
    suspend fun file(context: Context, uri: Uri, version: String): File? = withContext(Dispatchers.IO) {
        val name = Integer.toHexString("$uri|$version".hashCode()) + "-" + uri.lastPathSegment.orEmpty().filter(Char::isLetterOrDigit).takeLast(20)
        val file = File(context.cacheDir, "thumbnails/$name.jpg")
        if (file.exists()) return@withContext file
        slots.withPermit {
            runCatching {
                val bitmap = frame(context, uri) ?: return@runCatching null
                file.parentFile!!.mkdirs()
                // Written aside first, so a half-finished picture is never shown.
                val partial = File(file.path + ".part")
                partial.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 82, it) }
                file.takeIf { partial.renameTo(it) }
            }.getOrNull()
        }
    }

    private fun frame(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= 29) return context.contentResolver.loadThumbnail(uri, Size(480, 270), null)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val frame = retriever.getFrameAtTime(10_000_000) ?: return null
            val width = minOf(480, frame.width)
            return Bitmap.createScaledBitmap(frame, width, width * frame.height / frame.width, true)
        } finally {
            retriever.release()
        }
    }
}
