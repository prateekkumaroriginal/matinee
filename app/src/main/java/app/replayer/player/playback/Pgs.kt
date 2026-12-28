package app.replayer.player.playback

import android.graphics.Bitmap
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue
import androidx.media3.common.util.Consumer
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.Util
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import java.util.zip.Inflater

/** Media3's subtitle parsers, except for Blu-ray pictures (PGS): its own keeps only one picture at a time. */
class SubtitleParsers : SubtitleParser.Factory {
    private val standard = DefaultSubtitleParserFactory()

    override fun supportsFormat(format: Format) = standard.supportsFormat(format)
    override fun getCueReplacementBehavior(format: Format) = standard.getCueReplacementBehavior(format)
    override fun create(format: Format): SubtitleParser =
        if (format.sampleMimeType == MimeTypes.APPLICATION_PGS) PgsParser() else standard.create(format)
}

private class PgsParser : SubtitleParser {
    private val decoder = PgsDecoder()
    private val input = ParsableByteArray()
    private val inflated = ParsableByteArray()
    private val inflater = Inflater()

    override fun getCueReplacementBehavior() = Format.CUE_REPLACEMENT_BEHAVIOR_REPLACE

    override fun reset() = decoder.reset()

    override fun parse(data: ByteArray, offset: Int, length: Int, options: SubtitleParser.OutputOptions, output: Consumer<CuesWithTiming>) {
        input.reset(data, offset + length)
        input.position = offset
        if (Util.maybeInflate(input, inflated, inflater)) input.reset(inflated.data, inflated.limit())
        val cues = decoder.decode(input.data, input.position, input.limit()).map {
            Cue.Builder()
                .setBitmap(Bitmap.createBitmap(it.pixels, it.width, it.height, Bitmap.Config.ARGB_8888))
                .setPosition(it.x.toFloat() / it.planeWidth).setPositionAnchor(Cue.ANCHOR_TYPE_START)
                .setLine(it.y.toFloat() / it.planeHeight, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_START)
                .setSize(it.width.toFloat() / it.planeWidth).setBitmapHeight(it.height.toFloat() / it.planeHeight)
                .build()
        }
        output.accept(CuesWithTiming(cues, C.TIME_UNSET, C.TIME_UNSET))
    }
}

/** One picture, placed on a canvas of [planeWidth] × [planeHeight]. */
class PgsPicture(
    val x: Int, val y: Int, val width: Int, val height: Int, val pixels: IntArray,
    val planeWidth: Int, val planeHeight: Int,
)

/**
 * Turns PGS segments into pictures. Later moments may reuse pictures and palettes sent earlier, so
 * those are kept until the stream starts afresh.
 */
class PgsDecoder {
    private class Shape(val width: Int, val height: Int, var data: ByteArray)
    private class Placement(val shape: Int, val x: Int, val y: Int, val crop: IntArray?)

    private val shapes = HashMap<Int, Shape>()
    private val palettes = HashMap<Int, IntArray>()

    fun reset() {
        shapes.clear()
        palettes.clear()
    }

    fun decode(bytes: ByteArray, from: Int = 0, to: Int = bytes.size): List<PgsPicture> {
        var planeW = 0
        var planeH = 0
        var palette = 0
        var placements = emptyList<Placement>()
        var at = from
        while (at + 3 <= to) {
            val type = bytes.u8(at)
            val start = at + 3
            val end = start + bytes.u16(at + 1)
            if (end > to) break
            when (type) {
                PALETTE -> if (end - start >= 2) readPalette(bytes, start, end)
                SHAPE -> if (end - start >= 4) readShape(bytes, start, end)
                SCREEN -> if (end - start >= 11) {
                    planeW = bytes.u16(start)
                    planeH = bytes.u16(start + 2)
                    if (bytes.u8(start + 7) and 0xC0 == EPOCH_START) reset()
                    palette = bytes.u8(start + 9)
                    placements = readPlacements(bytes, start + 11, end, bytes.u8(start + 10))
                }
            }
            at = end
        }
        val colors = palettes[palette] ?: return emptyList()
        return placements.mapNotNull { draw(it, colors, planeW, planeH) }
    }

    private fun readPlacements(bytes: ByteArray, start: Int, end: Int, count: Int) = buildList {
        var at = start
        repeat(count) {
            if (at + 8 > end) return@buildList
            val cropped = bytes.u8(at + 3) and 0x80 != 0 && at + 16 <= end
            val crop = if (cropped) IntArray(4) { bytes.u16(at + 8 + it * 2) } else null
            add(Placement(bytes.u16(at), bytes.u16(at + 4), bytes.u16(at + 6), crop))
            at += if (cropped) 16 else 8
        }
    }

    private fun readPalette(bytes: ByteArray, start: Int, end: Int) {
        val colors = palettes.getOrPut(bytes.u8(start)) { IntArray(256) }
        for (at in start + 2..end - 5 step 5) {
            val y = bytes.u8(at + 1)
            val cr = bytes.u8(at + 2) - 128
            val cb = bytes.u8(at + 3) - 128
            val r = (y + 1.402f * cr).toInt().coerceIn(0, 255)
            val g = (y - 0.34414f * cb - 0.71414f * cr).toInt().coerceIn(0, 255)
            val b = (y + 1.772f * cb).toInt().coerceIn(0, 255)
            colors[bytes.u8(at)] = (bytes.u8(at + 4) shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    /** Large pictures are split over several segments. Only the first says how big the picture is. */
    private fun readShape(bytes: ByteArray, start: Int, end: Int) {
        val id = bytes.u16(start)
        if (bytes.u8(start + 3) and 0x80 != 0) {
            if (end - start < 11) return
            shapes[id] = Shape(bytes.u16(start + 7), bytes.u16(start + 9), bytes.copyOfRange(start + 11, end))
        } else {
            shapes[id]?.let { it.data += bytes.copyOfRange(start + 4, end) }
        }
    }

    private fun draw(place: Placement, colors: IntArray, planeW: Int, planeH: Int): PgsPicture? {
        val shape = shapes[place.shape] ?: return null
        val w = shape.width
        val h = shape.height
        if (w !in 1..planeW || h !in 1..planeH) return null
        val pixels = unpack(shape, colors)
        val (left, top, cw, ch) = place.crop ?: return PgsPicture(place.x, place.y, w, h, pixels, planeW, planeH)
        if (cw == 0 || ch == 0 || left + cw > w || top + ch > h) return null
        val part = IntArray(cw * ch) { pixels[(top + it / cw) * w + left + it % cw] }
        return PgsPicture(place.x, place.y, cw, ch, part, planeW, planeH)
    }

    /** Run-length coding: a colour, or 0 followed by a run. "0 0" ends the row. */
    private fun unpack(shape: Shape, colors: IntArray): IntArray {
        val out = IntArray(shape.width * shape.height)
        val data = shape.data
        var i = 0
        var at = 0
        fun next() = if (at < data.size) data.u8(at++) else 0
        while (at < data.size && i < out.size) {
            val color = next()
            if (color != 0) {
                out[i++] = colors[color]
                continue
            }
            val flags = next()
            if (flags == 0) {
                i = (i + shape.width - 1) / shape.width * shape.width
                continue
            }
            val length = if (flags and 0x40 == 0) flags and 0x3F else (flags and 0x3F shl 8) or next()
            val run = colors[if (flags and 0x80 == 0) 0 else next()]
            val stop = minOf(i + length, out.size)
            out.fill(run, i, stop)
            i = stop
        }
        return out
    }

    private companion object {
        const val PALETTE = 0x14
        const val SHAPE = 0x15
        const val SCREEN = 0x16
        const val EPOCH_START = 0x80

        fun ByteArray.u8(at: Int) = this[at].toInt() and 0xFF
        fun ByteArray.u16(at: Int) = (u8(at) shl 8) or u8(at + 1)
    }
}
