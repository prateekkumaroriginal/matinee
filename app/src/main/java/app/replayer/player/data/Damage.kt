package app.replayer.player.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.media3.common.MediaItem
import androidx.media3.common.ParserException
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.inspector.MetadataRetriever
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/** Finds videos that are incomplete or can't be opened, and remembers the answer until the file changes. */
class DamageCheck(private val context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("damage", Context.MODE_PRIVATE)

    private fun stamp(video: Video) = "${video.sizeBytes}:${video.modifiedAtSec}:"

    /** What an earlier check found, or null if this version of the file hasn't been checked. */
    fun known(video: Video): Boolean? =
        prefs.getString(video.key, null)?.takeIf { it.startsWith(stamp(video)) }?.endsWith("1")

    /** Reads the file. Only call this off the main thread. */
    fun check(video: Video): Boolean {
        val damaged = inspect(video) ?: return false // Couldn't tell: say nothing, and try again next time.
        prefs.edit { putString(video.key, stamp(video) + if (damaged) "1" else "0") }
        return damaged
    }

    fun forgetMissing(videos: List<Video>) {
        val present = videos.mapTo(HashSet()) { it.key }
        val gone = prefs.all.keys - present
        if (gone.isNotEmpty()) prefs.edit { gone.forEach(::remove) }
    }

    private fun inspect(video: Video): Boolean? {
        val cutShort = runCatching {
            context.contentResolver.openFileDescriptor(video.uri, "r")!!.use { file ->
                FileInputStream(file.fileDescriptor).use { isCutShort(it.channel) }
            }
        }.getOrNull() ?: return null
        if (cutShort) return true
        if (video.durationMs > 0 && video.width > 0) return false
        // Android couldn't read it, which is normal for some formats. Ask the player's own reader.
        return MetadataRetriever.Builder(context, MediaItem.fromUri(video.uri)).build().use {
            try {
                it.retrieveTrackGroups().get(10, TimeUnit.SECONDS).length == 0
            } catch (e: ExecutionException) {
                val causes = generateSequence<Throwable>(e) { cause -> cause.cause }
                if (causes.any { c -> c is UnrecognizedInputFormatException || c is ParserException }) true else null
            } catch (_: java.util.concurrent.TimeoutException) {
                null
            }
        }
    }
}

private val mp4Starts = setOf("ftyp", "moov", "mdat", "free", "skip", "wide", "pnot")
private val mp4Essentials = setOf("moov", "mdat", "moof")

/**
 * Whether the file ends before its own headers say it should. MP4 and Matroska files state how long
 * their parts are; for any other format this returns false unless the file is empty.
 */
fun isCutShort(file: FileChannel): Boolean {
    val size = file.size()
    if (size == 0L) return true
    val start = file.bytesAt(0, 8) ?: return false
    return when {
        start.getInt(0) == 0x1A45DFA3 -> matroskaCutShort(file, size)
        start.boxType() in mp4Starts -> mp4CutShort(file, size)
        else -> false
    }
}

private fun FileChannel.bytesAt(position: Long, count: Int): ByteBuffer? {
    val buffer = ByteBuffer.allocate(count)
    while (buffer.hasRemaining()) if (read(buffer, position + buffer.position()) <= 0) return null
    buffer.flip()
    return buffer
}

private fun ByteBuffer.boxType() = String(array(), 4, 4, Charsets.ISO_8859_1)

private fun mp4CutShort(file: FileChannel, size: Long): Boolean {
    var position = 0L
    var indexed = false
    while (true) {
        val header = file.bytesAt(position, 8) ?: break
        val type = header.boxType()
        val length = when (val short = header.getInt(0).toLong() and 0xFFFFFFFFL) {
            0L -> size - position // Runs to the end of the file.
            1L -> file.bytesAt(position + 8, 8)?.getLong(0) ?: return type in mp4Essentials || !indexed
            else -> short
        }
        // Anything else that doesn't fit is stray bytes after the video, which players ignore.
        if (length < 8 || length > size - position) return type in mp4Essentials || !indexed
        if (type == "moov") indexed = true
        position += length
    }
    return !indexed
}

private fun matroskaCutShort(file: FileChannel, size: Long): Boolean {
    var position = 0L
    while (true) {
        val id = file.bytesAt(position, 1)?.get(0)?.toInt()?.and(0xFF) ?: return true
        val idLength = Integer.numberOfLeadingZeros(id) - 23
        if (idLength > 4) return false // Not a valid element, so nothing to go by.
        val isSegment = idLength == 4 && (file.bytesAt(position, 4) ?: return true).getInt(0) == 0x18538067

        val first = file.bytesAt(position + idLength, 1)?.get(0)?.toInt()?.and(0xFF) ?: return true
        val sizeLength = Integer.numberOfLeadingZeros(first) - 23
        if (sizeLength > 8) return false
        val raw = file.bytesAt(position + idLength, sizeLength) ?: return true
        val mask = (1L shl (7 * sizeLength)) - 1
        var length = 0L
        repeat(sizeLength) { length = (length shl 8) or (raw.get(it).toLong() and 0xFF) }
        length = length and mask
        if (length == mask) return false // Length left unknown by the recorder.

        position += idLength + sizeLength
        if (length > size - position) return true
        if (isSegment) return false
        position += length
    }
}
