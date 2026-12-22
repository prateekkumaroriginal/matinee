package app.matinee.player.bridge

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import app.matinee.player.codegen.NativeMatineeSpec
import app.matinee.player.data.History
import app.matinee.player.data.Library
import app.matinee.player.data.Settings
import app.matinee.player.data.Thumbnails
import app.matinee.player.playback.PlayItem
import app.matinee.player.playback.Playback
import app.matinee.player.ui.MainActivity
import app.matinee.player.ui.player.PlayerActivity
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReadableArray
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.WritableArray
import com.facebook.react.bridge.WritableMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What src/native/NativeMatinee.ts can call. Calls arrive off the main thread; the player needs it. */
class MatineeModule(private val context: ReactApplicationContext) : NativeMatineeSpec(context) {
    private val main = Handler(Looper.getMainLooper())
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    val listening: Boolean get() = mEventEmitterCallback != null
    val sender = Sender()

    init {
        Bridge.module = this
    }

    override fun invalidate() {
        if (Bridge.module === this) Bridge.module = null
        background.cancel()
        super.invalidate()
    }

    /** The generated emit functions are protected, so this opens them to [Bridge]. */
    inner class Sender {
        fun settings(all: Map<String, Any>) = emitOnSettings(map(all))
        fun libraryChanged() = emitOnLibraryChanged()
        fun history(entry: Map<String, Any?>) = emitOnHistory(map(entry))
        fun playerState(state: Map<String, Any?>) = emitOnPlayerState(map(state))
        fun progress(progress: Map<String, Any?>) = emitOnProgress(map(progress))
        fun queue(items: List<Map<String, Any?>>) = emitOnQueue(array(items))
        fun playerBack() = emitOnPlayerBack()
    }

    private fun map(value: Map<String, Any?>): WritableMap = Arguments.makeNativeMap(value)
    private fun array(value: List<Any?>): WritableArray = Arguments.makeNativeArray(value)
    private fun ui(block: () -> Unit) {
        main.post(block)
    }

    private fun item(map: ReadableMap) =
        PlayItem(map.getString("uri")!!, map.getString("title").orEmpty(), if (map.hasKey("path")) map.getString("path") else null)

    // ---- Settings ----

    override fun getSettings(): WritableMap = map(Settings.all())

    override fun updateSettings(patch: ReadableMap) {
        val changes = patch.toHashMap()
        // Stored at once, so whatever is called next already sees the new values.
        Settings.update(changes)
        ui { Playback.settingsChanged(changes.keys) }
    }

    override fun setBarStyle(dark: Boolean) = ui { MainActivity.current?.setBarStyle(dark) }

    // ---- Library ----

    override fun queryVideos(promise: Promise) {
        Library.observe()
        background.launch {
            val videos = runCatching { Library.query() }.getOrDefault(emptyList())
            promise.resolve(array(videos.map(Bridge::describe)))
        }
    }

    override fun getThumbnail(uri: String, version: String, promise: Promise) {
        background.launch { promise.resolve(Thumbnails.file(context, Uri.parse(uri), version)?.let { "file://${it.path}" }.orEmpty()) }
    }

    override fun renameVideo(uri: String, name: String, promise: Promise) = ui {
        val activity = MainActivity.current ?: return@ui promise.resolve("cancelled")
        activity.rename(Uri.parse(uri), name, promise::resolve)
    }

    override fun deleteVideo(uri: String, promise: Promise) = ui {
        val activity = MainActivity.current ?: return@ui promise.resolve(false)
        activity.delete(Uri.parse(uri)) { deleted ->
            if (deleted) History.remove(uri)
            promise.resolve(deleted)
        }
    }

    override fun shareVideo(uri: String, mimeType: String) = ui { MainActivity.current?.share(Uri.parse(uri), mimeType) }

    // ---- Watch history ----

    override fun getHistory(): WritableArray = array(Bridge.history())
    override fun removeHistory(uri: String) = History.remove(uri)
    override fun clearHistory() = History.clear()

    // ---- Opening and closing ----

    override fun openPlayer(items: ReadableArray, index: Double) {
        val list = List(items.size()) { item(items.getMap(it)!!) }
        ui { PlayerActivity.start(MainActivity.current ?: context, list, index.toInt()) }
    }

    override fun reopenPlayer() = ui { PlayerActivity.reopen(MainActivity.current ?: context) }
    override fun closePlayer() = ui { PlayerActivity.current?.finish() }

    override fun playSoundOnly(item: ReadableMap) {
        val sound = item(item)
        ui {
            Playback.open(listOf(sound), 0)
            Playback.setVideoEnabled(false)
        }
    }

    override fun shutdown() = ui { Playback.shutdown() }

    // ---- Transport ----

    override fun getPlayerState(): WritableMap = map(Playback.describeState())
    override fun getProgress(): WritableMap = map(Playback.describeProgress())
    override fun getQueue(): WritableArray = array(Playback.queue.map(Bridge::describe))
    override fun togglePlay() = ui { Playback.togglePlay() }
    override fun retry() = ui { Playback.retry() }
    override fun seekTo(ms: Double) = ui { Playback.seekTo(ms.toLong()) }
    override fun seekBy(ms: Double) = ui { Playback.seekBy(ms.toLong()) }
    override fun setScrubbing(active: Boolean) = ui { Playback.setScrubbing(active) }
    override fun next() = ui { Playback.next() }
    override fun previous() = ui { Playback.previous() }
    override fun jumpTo(index: Double) = ui { Playback.jumpTo(index.toInt()) }
    override fun setSpeed(speed: Double) = ui { Playback.changeSpeed(speed.toFloat()) }
    override fun setHoldSpeed(active: Boolean) = ui { Playback.holdSpeed(active) }
    override fun toggleMute() = ui { Playback.toggleMute() }
    override fun cycleSectionLoop() = ui { Playback.cycleSectionLoop() }
    override fun sleepIn(minutes: Double) = ui { Playback.sleepIn(minutes.toInt()) }
    override fun sleepAtEndOfVideo() = ui { Playback.sleepAtEndOfVideo() }
    override fun cancelSleep() = ui { Playback.cancelSleep() }
    override fun setSoftwareDecoder(software: Boolean) = ui { Playback.changeDecoder(software) }

    // ---- Tracks ----

    override fun selectTrack(index: Double) = ui { Playback.selectTrack(index.toInt()) }
    override fun turnSubtitlesOff() = ui { Playback.turnSubtitlesOff() }
    override fun pickSubtitle() = ui { PlayerActivity.current?.chooseSubtitle() }
    override fun setSubtitleDelay(ms: Double) = ui { Playback.changeSubtitleDelay(ms.toLong()) }

    // ---- Sound ----

    override fun getAudioEffects(): WritableMap {
        val fx = Playback.effects
        return map(
            mapOf(
                "hasEqualizer" to (fx?.hasEqualizer == true),
                "hasBass" to (fx?.hasBass == true),
                "hasBoost" to (fx?.hasBoost == true),
                "bands" to fx?.bands.orEmpty().map { it.centerHz },
                "min" to (fx?.range?.first ?: -1500),
                "max" to (fx?.range?.last ?: 1500),
                "presets" to fx?.presets.orEmpty(),
            )
        )
    }

    override fun applyEqualizerPreset(preset: Double) = ui { Playback.effects?.usePreset(preset.toInt()) }

    override fun getVolume(): Double {
        if (Playback.muted) return 0.0
        val phone = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toDouble() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return phone + (Playback.effects?.boost ?: 0f)
    }

    override fun setVolume(value: Double) = ui {
        Playback.unmute()
        val step = (min(value, 1.0) * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).roundToInt()
        if (step != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) {
            // Do Not Disturb can forbid this on some phones.
            runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0) }
        }
        Playback.effects?.changeBoost(max(0.0, value - 1).toFloat())
    }

    // ---- Screen ----

    override fun canFloat(): Boolean = PlayerActivity.canFloat(context)
    override fun getBrightness(): Double = PlayerActivity.current?.currentBrightness()?.toDouble() ?: 0.5
    override fun setBrightness(value: Double) = ui { PlayerActivity.current?.changeBrightness(value.toFloat()) }
    override fun rotate() = ui { PlayerActivity.current?.rotate() }
    override fun floatWindow() = ui { PlayerActivity.current?.enterPip() }

    override fun setPicture(fit: String, zoom: Double, panX: Double, panY: Double) = ui {
        PlayerActivity.current?.video?.setPicture(fit, zoom.toFloat(), panX.toFloat(), panY.toFloat())
    }

    override fun setCaptionArea(bottomFraction: Double, rightInset: Double) = ui {
        PlayerActivity.current?.video?.setCaptionArea(bottomFraction.toFloat(), rightInset.toFloat())
    }

    companion object {
        const val NAME = "Matinee"
    }
}
