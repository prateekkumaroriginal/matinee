package app.replayer.player.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

object Thumbnails {
    private val cache = object : LruCache<String, Bitmap>(32 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    private val slots = Semaphore(4)

    fun cached(uri: Uri): Bitmap? = cache[uri.toString()]

    suspend fun load(context: Context, uri: Uri): Bitmap? = cached(uri) ?: slots.withPermit {
        withContext(Dispatchers.IO) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 29) {
                    context.contentResolver.loadThumbnail(uri, Size(480, 270), null)
                } else {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, uri)
                        retriever.getFrameAtTime(10_000_000)?.let { frame ->
                            val width = minOf(480, frame.width)
                            Bitmap.createScaledBitmap(frame, width, width * frame.height / frame.width, true)
                        }
                    } finally {
                        retriever.release()
                    }
                }
            }.getOrNull()?.also { cache.put(uri.toString(), it) }
        }
    }
}

@Composable
fun rememberThumbnail(uri: Uri): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState(Thumbnails.cached(uri), uri) { value = Thumbnails.load(context, uri) }
    return bitmap?.asImageBitmap()
}
