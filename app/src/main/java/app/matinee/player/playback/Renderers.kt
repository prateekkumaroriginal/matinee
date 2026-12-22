package app.matinee.player.playback

import android.content.Context
import android.os.Looper
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.text.TextOutput
import app.matinee.player.data.Settings

/**
 * Android's own decoders first, with the bundled FFmpeg audio decoders covering what the phone can't
 * play (AC3, E-AC3, DTS, TrueHD...). Subtitle renderers are wrapped so their timing can be shifted.
 */
class MatineeRenderers(
    context: Context,
    private val subtitleDelayMs: () -> Long,
) : DefaultRenderersFactory(context) {

    init {
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
        setEnableDecoderFallback(true)
        setMediaCodecSelector(MediaCodecSelector { mimeType, secure, tunneling ->
            val decoders = MediaCodecUtil.getDecoderInfos(mimeType, secure, tunneling)
            if (Settings.softwareDecoder && MimeTypes.isVideo(mimeType)) {
                decoders.sortedByDescending { it.softwareOnly }
            } else {
                decoders
            }
        })
    }

    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>,
    ) {
        val inner = ArrayList<Renderer>()
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, inner)
        inner.mapTo(out) { ShiftedRenderer(it, subtitleDelayMs) }
    }

    /** Runs a renderer against a clock that is [delayMs] behind the video. */
    private class ShiftedRenderer(renderer: Renderer, private val delayMs: () -> Long) : ForwardingRenderer(renderer) {
        override fun render(positionUs: Long, elapsedRealtimeUs: Long) =
            super.render(positionUs - delayMs() * 1000, elapsedRealtimeUs)
    }
}
