package app.replayer.player.ui.player

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.text.SpannableString
import android.text.style.CharacterStyle
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import app.replayer.player.data.Settings
import app.replayer.player.playback.Playback
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Cues that end below this fraction of the picture are dialogue, and follow the height setting. */
private const val LOW = 0.75f

/** Where Media3 puts ASS lines that don't ask for an exact spot. */
private val assDefaults = setOf(0.05f, 0.5f, 0.95f)

/**
 * Draws the current subtitles in the user's style. Files can carry their own colours, sizes and
 * positions (ASS), or be ready-made pictures (PGS, VobSub, DVB), and SubtitleView would let those win.
 */
@Composable
internal fun Captions(controls: Boolean, panel: Boolean) = BoxWithConstraints(Modifier.fillMaxSize()) {
    // Stay clear of whatever is covering the picture: the bottom controls, or an open panel.
    val landscape = maxWidth > maxHeight
    val navigation = controlInsets().asPaddingValues().calculateBottomPadding()
    val covered = when {
        panel -> if (landscape) 0f else BOTTOM_PANEL_FRACTION + 0.02f
        controls -> (146.dp + navigation) / maxHeight
        else -> 0f
    }
    val lift by animateFloatAsState(covered, label = "captionLift")

    val side = if (panel && landscape) SidePanelWidth else 0.dp
    val screen = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
    val area = screen.copy(width = screen.width - with(LocalDensity.current) { side.toPx() })
    val cues = Playback.cues
    val pictures = remember(cues, Settings.subColor, Settings.subBold, Settings.subBackground) {
        cues.mapNotNull { Picture.of(it, Settings.subColor, Settings.subBold, Settings.subBackground) }
    }

    AndroidView(
        factory = { SubtitleView(it).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO } },
        update = { view ->
            val bottom = max(Settings.subBottom, lift)
            view.setCues(
                restyleText(cues.filter { it.bitmap == null }, Settings.subSize, bottom) +
                    placePictures(pictures, Playback.videoSize, screen, area, Settings.subSize, bottom)
            )
            view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * Settings.subSize)
            view.setBottomPaddingFraction(bottom)
            view.setStyle(
                CaptionStyleCompat(
                    Settings.subColor,
                    Color.Black.copy(alpha = Settings.subBackground).toArgb(),
                    android.graphics.Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    android.graphics.Color.BLACK,
                    if (Settings.subBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT,
                )
            )
        },
        modifier = Modifier.fillMaxSize().padding(end = side),
    )
}

// ---- Text ----

private fun restyleText(cues: List<Cue>, size: Float, bottom: Float): List<Cue> {
    val lowest = cues.filter { it.lineType == Cue.LINE_TYPE_FRACTION }.maxOfOrNull { it.line } ?: 1f
    return cues.map { cue ->
        val out = cue.buildUpon().clearWindowColor()
        cue.text?.let { out.setText(plain(it)) }
        val rise = if (cue.verticalType == Cue.TYPE_UNSET) riseOf(cue.line, cue.lineType, lowest, size) else null
        if (rise != null) out.setLine(1 - bottom - rise, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_END)
        // A sign placed over the picture keeps its proportions. Everything else is normal size.
        val sign = rise == null && cue.lineType == Cue.LINE_TYPE_FRACTION && cue.line !in assDefaults
        if (cue.textSize != Cue.DIMEN_UNSET) {
            if (sign) out.setTextSize(cue.textSize * size, cue.textSizeType) else out.setTextSize(Cue.DIMEN_UNSET, Cue.TYPE_UNSET)
        }
        out.build()
    }
}

/** How far a line sits above the lowest dialogue, or null when it isn't dialogue at the bottom. */
internal fun riseOf(line: Float, lineType: Int, lowest: Float, size: Float): Float? = when {
    line == Cue.DIMEN_UNSET -> null
    // WebVTT counts lines up from the bottom: -1, -2...
    lineType == Cue.LINE_TYPE_NUMBER -> if (line < 0) (-1 - line) * SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * size * 1.2f else null
    line >= LOW -> lowest - line
    else -> null
}

/** Drops the file's own colours, sizes and weight, but keeps italics and underlines: those carry meaning. */
private fun plain(text: CharSequence): CharSequence {
    val out = SpannableString(text)
    for (span in out.getSpans(0, out.length, CharacterStyle::class.java)) {
        if (span is UnderlineSpan || span is StrikethroughSpan) continue
        val start = out.getSpanStart(span)
        val end = out.getSpanEnd(span)
        val flags = out.getSpanFlags(span)
        out.removeSpan(span)
        if (span is StyleSpan && span.style and Typeface.ITALIC != 0) out.setSpan(StyleSpan(Typeface.ITALIC), start, end, flags)
    }
    return out
}

// ---- Pictures ----

/** A picture subtitle in the user's colours. [box] and [plane] are in the pixels it was drawn for. */
private class Picture(val bitmap: Bitmap, val box: Rect, val plane: Size?) {
    companion object {
        fun of(cue: Cue, color: Int, bold: Boolean, background: Float): Picture? {
            val source = cue.bitmap ?: return null
            val w = source.width
            val h = source.height
            val pixels = IntArray(w * h).also { source.getPixels(it, 0, w, 0, 0, w, h) }
            val ink = inkBounds(pixels, w, h) ?: return null

            val planeW = if (cue.size > 0) w / cue.size else w.toFloat()
            val plane = if (cue.bitmapHeight > 0) Size(planeW, h / cue.bitmapHeight) else null
            val planeH = plane?.height ?: (planeW * 9 / 16)
            val x = anchored(cue.position, cue.positionAnchor, planeW, w)
            val y = anchored(cue.line, cue.lineAnchor, planeH, h)

            val thicken = if (bold) (planeH / 540).roundToInt().coerceAtLeast(1) else 0
            val pad = max(thicken, if (background > 0) (planeH / 90).roundToInt() else 0)
            val outW = ink.width + 2 * pad
            val outH = ink.height + 2 * pad
            val cropped = IntArray(outW * outH)
            for (row in 0 until ink.height) {
                pixels.copyInto(cropped, (row + pad) * outW + pad, (row + ink.top) * w + ink.left, (row + ink.top) * w + ink.right)
            }
            val text = Bitmap.createBitmap(repaint(cropped, outW, outH, color, thicken), outW, outH, Bitmap.Config.ARGB_8888)
            val bitmap = if (background <= 0) text else Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888).also {
                Canvas(it).apply {
                    drawColor(Color.Black.copy(alpha = background).toArgb())
                    drawBitmap(text, 0f, 0f, null)
                }
            }
            val left = x + ink.left - pad
            val top = y + ink.top - pad
            return Picture(bitmap, Rect(left, top, left + outW, top + outH), plane)
        }

        private fun anchored(at: Float, anchor: Int, extent: Float, length: Int): Float {
            val start = if (at == Cue.DIMEN_UNSET) 0f else at * extent
            return when (anchor) {
                Cue.ANCHOR_TYPE_END -> start - length
                Cue.ANCHOR_TYPE_MIDDLE -> start - length / 2f
                else -> start
            }
        }
    }
}

private fun placePictures(pictures: List<Picture>, video: VideoSize, screen: Size, area: Size, size: Float, bottom: Float): List<Cue> {
    if (pictures.isEmpty()) return emptyList()
    val (videoW, videoH) = pictureSize(Fit.Fit, video, screen.width, screen.height)
    val low = pictures.map { it.box.bottom >= LOW * (it.plane?.height ?: (it.box.bottom)) }
    val boxes = pictures.map { picture ->
        // The canvas can be taller or wider than a video whose black bars were cut off, so let it overhang.
        val plane = picture.plane ?: Size(video.width.toFloat(), video.height.toFloat())
        val aspect = plane.width * video.pixelWidthHeightRatio / plane.height
        val planeW = max(videoW, videoH * aspect)
        val planeH = planeW / aspect
        val sx = planeW / plane.width
        val sy = planeH / plane.height
        val left = (area.width - planeW) / 2
        val top = (area.height - planeH) / 2
        Rect(left + picture.box.left * sx, top + picture.box.top * sy, left + picture.box.right * sx, top + picture.box.bottom * sy)
    }
    return arrange(boxes, low, area, size, bottom).mapIndexed { i, box ->
        Cue.Builder().setBitmap(pictures[i].bitmap)
            .setPosition(box.left / area.width).setPositionAnchor(Cue.ANCHOR_TYPE_START)
            .setLine(box.top / area.height, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_START)
            .setSize(box.width / area.width).setBitmapHeight(box.height / area.height)
            .build()
    }
}

/**
 * Resizes subtitle pictures and keeps them inside [area]. The [low] ones move together, so the lines of
 * one subtitle stay apart, and end [bottom] above the lower edge. The rest grow around their own middle.
 */
internal fun arrange(boxes: List<Rect>, low: List<Boolean>, area: Size, size: Float, bottom: Float): List<Rect> {
    val floor = area.height * (1 - bottom)
    val dialogue = boxes.filterIndexed { i, _ -> low[i] }.reduceOrNull { a, b ->
        Rect(min(a.left, b.left), min(a.top, b.top), max(a.right, b.right), max(a.bottom, b.bottom))
    }
    return boxes.mapIndexed { i, box ->
        val group = if (low[i]) dialogue!! else box
        val scale = minOf(size, area.width / group.width, (if (low[i]) floor else area.height) / group.height)
        val w = group.width * scale
        val h = group.height * scale
        val left = (group.center.x - w / 2).coerceIn(0f, max(0f, area.width - w))
        val top = if (low[i]) floor - h else (group.center.y - h / 2).coerceIn(0f, max(0f, area.height - h))
        val x = left + (box.left - group.left) * scale
        val y = top + (box.top - group.top) * scale
        Rect(x, y, x + box.width * scale, y + box.height * scale)
    }
}

/** The part of a picture that isn't transparent, or null when there is none. */
internal fun inkBounds(pixels: IntArray, w: Int, h: Int): IntRect? {
    var left = w
    var top = h
    var right = 0
    var bottom = 0
    for (y in 0 until h) for (x in 0 until w) {
        if (pixels[y * w + x] ushr 24 == 0) continue
        if (x < left) left = x
        if (x >= right) right = x + 1
        if (y < top) top = y
        bottom = y + 1
    }
    return if (right == 0) null else IntRect(left, top, right, bottom)
}

/**
 * Recolours lettering that is only available as pixels. The brightest parts are the letters and become
 * [color]; darker parts are their outline and stay dark. [thicken] widens both by that many pixels.
 */
internal fun repaint(pixels: IntArray, w: Int, h: Int, color: Int, thicken: Int): IntArray {
    fun light(p: Int) = ((p shr 16 and 255) * 77 + (p shr 8 and 255) * 151 + (p and 255) * 28) shr 8
    val peak = pixels.maxOfOrNull { if (it ushr 24 >= 128) light(it) else 0 }?.coerceAtLeast(1) ?: return pixels
    var alpha = IntArray(pixels.size) { pixels[it] ushr 24 }
    var fill = IntArray(pixels.size) { alpha[it] * min(light(pixels[it]), peak) / peak }
    if (thicken > 0) {
        alpha = spread(alpha, w, h, thicken)
        fill = spread(fill, w, h, thicken)
    }
    return IntArray(pixels.size) {
        val a = alpha[it]
        if (a == 0) return@IntArray 0
        fun channel(shift: Int) = ((color shr shift and 255) * fill[it] / a) shl shift
        (a shl 24) or channel(16) or channel(8) or channel(0)
    }
}

/** Gives every pixel the highest value within [radius], first along rows, then along columns. */
private fun spread(values: IntArray, w: Int, h: Int, radius: Int): IntArray {
    val rows = IntArray(values.size) {
        val x = it % w
        (max(0, x - radius)..min(w - 1, x + radius)).maxOf { near -> values[it - x + near] }
    }
    return IntArray(values.size) {
        val x = it % w
        val y = it / w
        (max(0, y - radius)..min(h - 1, y + radius)).maxOf { near -> rows[near * w + x] }
    }
}
