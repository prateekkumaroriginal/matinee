package app.replayer.player.playback

import android.os.Build
import android.view.Surface
import android.view.SurfaceControl
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.RequiresApi
import androidx.media3.exoplayer.ExoPlayer

/** Shows whichever video is playing for as long as this view has a surface. */
fun SurfaceView.showVideo() = holder.addCallback(object : SurfaceHolder.Callback {
    override fun surfaceCreated(holder: SurfaceHolder) = Unit
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        Playback.layer?.show(this@showVideo)
    }
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        Playback.layer?.hide(this@showVideo)
    }
})

/**
 * What a player draws on. It exists before any screen does, so a video can be decoded up to its first
 * picture and then simply be put on screen. Moving a running decoder to another surface instead is
 * slow, and leaves the picture black with some decoders.
 */
class VideoLayer(private val player: ExoPlayer) {
    private var view: SurfaceView? = null
    private val floating = if (Build.VERSION.SDK_INT >= 29) Floating() else null

    init {
        floating?.let { player.setVideoSurface(it.surface) }
    }

    /** Moves here from any view it was on. Call again whenever the view's surface appears or changes size. */
    fun show(view: SurfaceView) {
        this.view = view
        if (floating != null && Build.VERSION.SDK_INT >= 29) floating.show(view) else player.setVideoSurfaceView(view)
    }

    /** Does nothing if it has moved on to another view. */
    fun hide(view: SurfaceView) {
        if (this.view !== view) return
        this.view = null
        if (floating != null && Build.VERSION.SDK_INT >= 29) floating.hide() else player.clearVideoSurfaceView(view)
    }

    /** Only once the player is released. */
    fun release() {
        if (floating != null && Build.VERSION.SDK_INT >= 29) floating.release()
    }

    @RequiresApi(29)
    private class Floating {
        private val control = SurfaceControl.Builder().setName("Replayer video").setBufferSize(0, 0).build()
        val surface = Surface(control)

        fun show(view: SurfaceView) {
            if (!view.holder.surface.isValid) return
            val size = view.holder.surfaceFrame
            SurfaceControl.Transaction()
                .reparent(control, view.surfaceControl)
                .setBufferSize(control, size.width(), size.height())
                .setVisibility(control, true)
                .apply()
        }

        fun hide() {
            if (control.isValid) SurfaceControl.Transaction().setVisibility(control, false).reparent(control, null).apply()
        }

        fun release() {
            hide()
            surface.release()
            control.release()
        }
    }
}
