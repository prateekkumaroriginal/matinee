package app.replayer.player.playback

import android.content.Context
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererConfiguration
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.text.TextOutput
import app.replayer.player.data.Settings

/**
 * Android's own decoders first, with the bundled FFmpeg audio decoders covering what the phone can't
 * play (AC3, E-AC3, DTS, TrueHD...). Subtitle renderers are wrapped so their timing can be shifted.
 */
class ReplayerRenderers(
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

    /**
     * Runs a subtitle renderer against a clock that is [delayMs] behind the video, and lets it finish
     * with the video. ExoPlayer otherwise waits for the last subtitle, however long after the end it is.
     */
    private class ShiftedRenderer(renderer: Renderer, private val delayMs: () -> Long) : ForwardingRenderer(renderer) {
        private var timeline = Timeline.EMPTY
        private var period: MediaSource.MediaPeriodId? = null
        private var offsetUs = 0L
        private var positionUs = 0L

        override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
            this.positionUs = positionUs
            super.render(positionUs - delayMs() * 1000, elapsedRealtimeUs)
        }

        override fun isEnded() = super.isEnded() || leftUs() <= 0

        override fun hasReadStreamToEnd() = super.hasReadStreamToEnd() || leftUs() <= READ_AHEAD_US

        private fun leftUs(): Long {
            val index = period?.let { timeline.getIndexOfPeriod(it.periodUid) } ?: C.INDEX_UNSET
            if (index == C.INDEX_UNSET) return Long.MAX_VALUE
            val durationUs = timeline.getPeriod(index, Timeline.Period()).durationUs
            return if (durationUs == C.TIME_UNSET) Long.MAX_VALUE else offsetUs + durationUs - positionUs
        }

        override fun resetPosition(positionUs: Long, sampleStreamIsResetToKeyFrame: Boolean) {
            this.positionUs = positionUs
            super.resetPosition(positionUs, sampleStreamIsResetToKeyFrame)
        }

        override fun setTimeline(timeline: Timeline) {
            this.timeline = timeline
            super.setTimeline(timeline)
        }

        override fun enable(
            configuration: RendererConfiguration,
            formats: Array<out Format>,
            stream: SampleStream,
            positionUs: Long,
            joining: Boolean,
            mayRenderStartOfStream: Boolean,
            startPositionUs: Long,
            offsetUs: Long,
            mediaPeriodId: MediaSource.MediaPeriodId,
        ) {
            this.positionUs = positionUs
            this.offsetUs = offsetUs
            period = mediaPeriodId
            super.enable(
                configuration, formats, stream, positionUs, joining, mayRenderStartOfStream,
                startPositionUs, offsetUs, mediaPeriodId,
            )
        }

        override fun replaceStream(
            formats: Array<out Format>,
            stream: SampleStream,
            startPositionUs: Long,
            offsetUs: Long,
            mediaPeriodId: MediaSource.MediaPeriodId,
        ) {
            this.offsetUs = offsetUs
            period = mediaPeriodId
            super.replaceStream(formats, stream, startPositionUs, offsetUs, mediaPeriodId)
        }
    }

    companion object {
        /** How far ahead ExoPlayer's own subtitle renderer reads. */
        private const val READ_AHEAD_US = 1_000_000L

        /** Asks the phone which decoders it has, which is slow the first time. */
        fun warmUp() {
            for (type in listOf(
                MimeTypes.VIDEO_H264, MimeTypes.VIDEO_H265, MimeTypes.VIDEO_AV1, MimeTypes.VIDEO_VP9,
                MimeTypes.AUDIO_AAC, MimeTypes.AUDIO_AC3, MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_OPUS, MimeTypes.AUDIO_MPEG,
            )) MediaCodecUtil.warmDecoderInfoCache(type, false, false)
        }
    }
}
