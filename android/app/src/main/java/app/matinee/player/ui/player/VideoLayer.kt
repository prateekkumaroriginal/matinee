package app.matinee.player.ui.player

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import app.matinee.player.data.Settings
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The picture and its captions. This sits behind the React Native controls rather than inside them:
 * React Native stops drawing whenever the activity is paused, which is how a floating window runs.
 */
class VideoLayer(context: Context) : ViewGroup(context) {
    val surface = SurfaceView(context)
    private val cover = View(context).apply { setBackgroundColor(Color.BLACK) }
    private val captions = SubtitleView(context)
    private val density = resources.displayMetrics.density

    private var size = VideoSize.UNKNOWN
    private var fit = "Fit"
    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f
    private var lift = 0f
    private var rightInset = 0f
    private var lifting: ValueAnimator? = null

    /** Nothing covers the picture in a floating window, so captions go back to the bottom. */
    var floating = false
        set(value) {
            field = value
            applyLift()
            requestLayout()
        }

    init {
        setBackgroundColor(Color.BLACK)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(surface)
        addView(cover)
        addView(captions)
        applyCaptionStyle()
    }

    fun setVideoSize(value: VideoSize) {
        size = value
        // The surface keeps its last frame, so cover it until the new video has one.
        cover.visibility = if (value == VideoSize.UNKNOWN) VISIBLE else GONE
        requestLayout()
    }

    fun setCues(cues: List<Cue>) = captions.setCues(cues)

    /** Pan is in density-independent pixels, as React Native measures touches. */
    fun setPicture(fit: String, zoom: Float, panX: Float, panY: Float) {
        this.fit = fit
        this.zoom = zoom
        this.panX = panX * density
        this.panY = panY * density
        requestLayout()
    }

    /** Keeps captions clear of whatever covers the picture: the bottom controls, or an open panel. */
    fun setCaptionArea(bottomFraction: Float, rightInset: Float) {
        this.rightInset = rightInset * density
        lifting?.cancel()
        lifting = ValueAnimator.ofFloat(lift, bottomFraction).setDuration(200).apply {
            addUpdateListener {
                lift = it.animatedValue as Float
                applyLift()
            }
            start()
        }
        requestLayout()
    }

    fun applyCaptionStyle() {
        captions.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * Settings.subSize)
        captions.setStyle(
            CaptionStyleCompat(
                Settings.subColor,
                Color.argb((Settings.subBackground * 255).roundToInt(), 0, 0, 0),
                Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                Color.BLACK,
                if (Settings.subBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT,
            )
        )
        applyLift()
    }

    private fun applyLift() = captions.setBottomPaddingFraction(if (floating) Settings.subBottom else max(Settings.subBottom, lift))

    fun surfaceBounds(): Rect = Rect().also { surface.getGlobalVisibleRect(it) }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        setMeasuredDimension(w, h)
        val (pw, ph) = pictureSize(w.toFloat(), h.toFloat())
        val zoom = if (floating) 1f else zoom
        surface.measure(exactly((pw * zoom).roundToInt()), exactly((ph * zoom).roundToInt()))
        cover.measure(exactly(w), exactly(h))
        captions.measure(exactly(w - if (floating) 0 else rightInset.roundToInt()), exactly(h))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val left = ((r - l - surface.measuredWidth) / 2f + if (floating) 0f else panX).roundToInt()
        val top = ((b - t - surface.measuredHeight) / 2f + if (floating) 0f else panY).roundToInt()
        surface.layout(left, top, left + surface.measuredWidth, top + surface.measuredHeight)
        cover.layout(0, 0, r - l, b - t)
        captions.layout(0, 0, captions.measuredWidth, captions.measuredHeight)
    }

    private fun exactly(px: Int) = MeasureSpec.makeMeasureSpec(px.coerceAtLeast(0), MeasureSpec.EXACTLY)

    private fun pictureSize(boxW: Float, boxH: Float): Pair<Float, Float> {
        if (size.width == 0 || size.height == 0) return boxW to boxH
        val natural = size.width * size.pixelWidthHeightRatio
        val aspect = when (fit) {
            "Wide" -> 16f / 9
            "Classic" -> 4f / 3
            else -> natural / size.height
        }
        val boxWider = boxW / boxH > aspect
        return when (fit) {
            "Stretch" -> boxW to boxH
            "Original" -> natural to size.height.toFloat()
            "Crop" -> if (boxWider) boxW to boxW / aspect else boxH * aspect to boxH
            else -> if (boxWider) boxH * aspect to boxH else boxW to boxW / aspect
        }
    }
}
