package app.replayer.player.playback

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.util.Locale

/** Finds, imports and describes subtitle files that sit outside the video. */
object Subtitles {
    const val ID_PREFIX = "file:"
    private const val MAX_BYTES = 10 * 1024 * 1024
    private val types = mapOf(
        "srt" to MimeTypes.APPLICATION_SUBRIP,
        "vtt" to MimeTypes.TEXT_VTT,
        "ass" to MimeTypes.TEXT_SSA,
        "ssa" to MimeTypes.TEXT_SSA,
        "ttml" to MimeTypes.APPLICATION_TTML,
        "dfxp" to MimeTypes.APPLICATION_TTML,
    )

    /** Needed to see .ass files next to videos, or null where access to videos already covers it. */
    val AUDIO_ACCESS = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else null

    private class Sidecar(val uri: Uri, val dir: String, val name: String, val modifiedAtSec: Long)

    /** Every subtitle file on the device, kept up to date by the library. Null until first looked for. */
    @Volatile private var index: List<Sidecar>? = null

    fun refreshIndex(context: Context) {
        index = indexed(context)
    }

    /**
     * Subtitle files next to the videos that share their name, e.g. "Film.srt" or "Film.en.srt" for
     * "Film.mkv". Creating this may search the device, and importing copies files.
     */
    class Sidecars(private val context: Context, videoPaths: List<String>) {
        private val candidates = run {
            val dirs = videoPaths.mapTo(HashSet()) { it.substringBeforeLast('/') }
            if (dirs.isEmpty()) emptyList() else (index ?: indexed(context)).filter { it.dir in dirs }
        }

        private fun of(videoPath: String?): List<Sidecar> {
            if (videoPath == null) return emptyList()
            val dir = videoPath.substringBeforeLast('/')
            val stem = videoPath.substringAfterLast('/').substringBeforeLast('.')
            return candidates.filter { it.dir == dir && matches(stem, it.name) }.sortedBy { it.name.length }
        }

        private fun upToDateCopy(sidecar: Sidecar): File? =
            copyOf(context, sidecar.uri, sidecar.name).takeIf { it.lastModified() / 1000 > sidecar.modifiedAtSec }

        /** Copies of the ones that belong to this video, or null if any still has to be imported. */
        fun alreadyImported(videoPath: String?): List<File>? = of(videoPath).map { upToDateCopy(it) ?: return null }

        fun import(videoPath: String?): List<File> =
            of(videoPath).mapNotNull { upToDateCopy(it) ?: import(context, it.uri, it.name) }

        companion object {
            /** Null if finding them would mean searching the device first. */
            fun known(context: Context, videoPaths: List<String>): Sidecars? =
                if (index != null || videoPaths.isEmpty()) Sidecars(context, videoPaths) else null
        }
    }

    fun matches(videoStem: String, subtitleName: String): Boolean =
        subtitleName.startsWith(videoStem, ignoreCase = true) &&
            subtitleName.getOrNull(videoStem.length) == '.' &&
            isSupported(subtitleName)

    fun isSupported(name: String) = name.substringAfterLast('.', "").lowercase() in types

    /** "Film.en.srt" -> "en", or null when the name carries no language. */
    fun languageOf(name: String): String? {
        val tag = name.substringBeforeLast('.').substringAfterLast('.', "")
        return tag.takeIf { it.length in 2..3 && Locale.forLanguageTag(it).displayLanguage != it }
    }

    private fun indexed(context: Context): List<Sidecar> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val files = MediaStore.Files.getContentUri("external")
        val columns = arrayOf(
            MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DATA, MediaStore.Files.FileColumns.DATE_MODIFIED,
        )
        // Goes by name, because Android files .ass under audio. It only shows us those with [AUDIO_ACCESS].
        val where = types.keys.joinToString(" OR ") { "${MediaStore.Files.FileColumns.DATA} LIKE '%.$it'" }
        return runCatching {
            context.contentResolver.query(files, columns, where, null, null)?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val path = c.getString(1) ?: continue
                        add(Sidecar(ContentUris.withAppendedId(files, c.getLong(0)), path.substringBeforeLast('/'), path.substringAfterLast('/'), c.getLong(2)))
                    }
                }
            }
        }.getOrNull().orEmpty()
    }

    /** Copies a subtitle into private storage as UTF-8, so odd encodings and expired grants don't matter. */
    fun import(context: Context, uri: Uri, name: String = displayName(context, uri)): File? = runCatching {
        if (!isSupported(name)) return null
        val bytes = context.contentResolver.openInputStream(uri)!!.use { input ->
            input.readNBytesCompat(MAX_BYTES)
        }
        copyOf(context, uri, name).apply {
            parentFile?.mkdirs()
            writeText(decode(bytes))
        }
    }.getOrNull()

    private fun copyOf(context: Context, uri: Uri, name: String) =
        File(context.filesDir, "subtitles/${Integer.toHexString(uri.toString().hashCode())}/${name.replace('/', '_')}")

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val n = read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** Honours a byte-order mark, then tries strict UTF-8, then the usual legacy encoding for the locale. */
    fun decode(bytes: ByteArray, language: String = Locale.getDefault().language): String {
        fun has(vararg bom: Int) = bytes.size >= bom.size && bom.indices.all { bytes[it] == bom[it].toByte() }
        return when {
            has(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            has(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            has(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            else -> try {
                Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            } catch (_: CharacterCodingException) {
                String(bytes, legacyCharset(language))
            }
        }
    }

    private fun legacyCharset(language: String): Charset {
        val name = when (language) {
            "ru", "uk", "bg", "sr", "be", "mk" -> "windows-1251"
            "pl", "cs", "sk", "hu", "ro", "hr", "sl" -> "windows-1250"
            "el" -> "windows-1253"
            "tr" -> "windows-1254"
            "he", "iw" -> "windows-1255"
            "ar", "fa", "ur" -> "windows-1256"
            "vi" -> "windows-1258"
            "th" -> "TIS-620"
            "zh" -> "GB18030"
            "ja" -> "Shift_JIS"
            "ko" -> "EUC-KR"
            else -> "windows-1252"
        }
        return runCatching { Charset.forName(name) }.getOrDefault(Charsets.ISO_8859_1)
    }

    fun configuration(file: File, selected: Boolean): MediaItem.SubtitleConfiguration =
        MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(file))
            .setId(ID_PREFIX + file.path)
            .setMimeType(types[file.extension.lowercase()])
            .setLanguage(languageOf(file.name))
            .setLabel(file.name)
            .setSelectionFlags(if (selected) C.SELECTION_FLAG_DEFAULT else 0)
            .build()

    fun displayName(context: Context, uri: Uri): String {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0)?.let { name -> return name }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifEmpty { null } ?: uri.toString()
    }
}
