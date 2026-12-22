package app.matinee.player.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import app.matinee.player.bridge.Bridge
import app.matinee.player.data.History
import app.matinee.player.data.Settings
import app.matinee.player.ui.player.VideoLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class PlayItem(val uri: String, val title: String, val path: String? = null)

/** Something to tell the viewer. The wording lives on the TypeScript side, in src/player/notices.ts. */
class Notice(val type: String, val startMs: Long = 0, val endMs: Long = 0, val text: String = "") {
    val id = ++count

    private companion object {
        var count = 0
    }
}

/**
 * The one player in the app. Both the player screen and [PlaybackService] use it, which is what lets
 * a video carry on as audio when the screen goes away. Main thread only.
 */
object Playback {
    private lateinit var app: Context
    private val scope = MainScope()
    private var ticker: Job? = null
    private var opening: Job? = null
    private var pendingSubtitleId: String? = null
    private var reportedTrackProblem = false

    /** True while a player screen exists; playback without one only survives in the background. */
    var screenAttached = false

    // Read from other threads through describeState and describeProgress, hence volatile throughout.
    @Volatile var player: ExoPlayer? = null
        private set
    @Volatile var effects: AudioEffects? = null
        private set
    @Volatile var queue: List<PlayItem> = emptyList()
        private set(value) {
            field = value
            Bridge.queue()
        }
    @Volatile var index = 0
        private set
    val current: PlayItem? get() = queue.getOrNull(index)

    @Volatile var isPlaying = false
        private set
    @Volatile var playWhenReady = false
        private set
    @Volatile private var buffering = false
    @Volatile var ended = false
        private set
    @Volatile private var positionMs = 0L
    @Volatile private var bufferedMs = 0L
    @Volatile private var durationMs = 0L
    @Volatile var error: PlaybackException? = null
        private set
    @Volatile private var tracks = Tracks.EMPTY
    @Volatile private var notice: Notice? = null
    @Volatile private var speed = 1f
    @Volatile var muted = false
        private set
    @Volatile private var subtitleDelayMs = 0L
    @Volatile private var loopStartMs: Long? = null
    @Volatile private var loopEndMs: Long? = null

    /** Wall-clock time to stop at, or null. */
    @Volatile private var sleepAt: Long? = null
    @Volatile private var sleepAtEnd = false

    var videoSize: VideoSize = VideoSize.UNKNOWN
        private set(value) {
            field = value
            screen?.setVideoSize(value)
        }
    private var cues: List<Cue> = emptyList()
        set(value) {
            field = value
            screen?.setCues(value)
        }

    /** Where the picture is drawn, while a player screen exists. */
    var screen: VideoLayer? = null
        set(value) {
            field?.let { player?.clearVideoSurfaceView(it.surface) }
            field = value
            value?.setVideoSize(videoSize)
            value?.setCues(cues)
            value?.let { player?.setVideoSurfaceView(it.surface) }
        }

    // ---- Telling the rest of the app ----

    /** Called on the main thread after anything but the position has changed. */
    var onChange: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())
    private val announce = Runnable {
        onChange?.invoke()
        Bridge.playerState()
        Bridge.progress()
    }

    /** Several changes in a row are announced once. */
    private fun changed() {
        main.removeCallbacks(announce)
        main.post(announce)
    }

    private fun tell(notice: Notice) {
        this.notice = notice
        changed()
    }

    fun describeProgress(): Map<String, Any?> =
        mapOf("positionMs" to positionMs, "bufferedMs" to bufferedMs, "durationMs" to durationMs)

    fun describeState(): Map<String, Any?> = buildMap {
        put("index", index)
        put("isPlaying", isPlaying)
        put("playWhenReady", playWhenReady)
        put("buffering", buffering)
        put("ended", ended)
        put("hasNext", hasNext)
        put("speed", speed)
        put("muted", muted)
        put("subtitleDelayMs", subtitleDelayMs)
        put("loopStartMs", loopStartMs ?: -1L)
        put("loopEndMs", loopEndMs ?: -1L)
        put("sleepAt", sleepAt ?: 0L)
        put("sleepAtEnd", sleepAtEnd)
        put("tracks", tracks.groups.mapIndexedNotNull(::describeTrack))
        error?.let { put("error", mapOf("code" to it.errorCode, "name" to it.errorCodeName)) }
        notice?.let { put("notice", mapOf("id" to it.id, "type" to it.type, "startMs" to it.startMs, "endMs" to it.endMs, "text" to it.text)) }
    }

    private fun describeTrack(at: Int, group: Tracks.Group): Map<String, Any?>? {
        val type = when (group.type) {
            C.TRACK_TYPE_VIDEO -> "video"
            C.TRACK_TYPE_AUDIO -> "audio"
            C.TRACK_TYPE_TEXT -> "text"
            else -> return null
        }
        val f = group.getTrackFormat(0)
        return buildMap {
            put("index", at)
            put("type", type)
            f.sampleMimeType?.let { put("mime", it) }
            // JavaScript on Android has no table of language names, so they are looked up here.
            f.language?.takeIf { it != C.LANGUAGE_UNDETERMINED }
                ?.let { put("language", Locale.forLanguageTag(it).displayName.ifEmpty { it }) }
            f.label?.let { put("label", it) }
            put("selected", group.isSelected)
            put("supported", group.isTrackSupported(0, true))
            put("channels", known(f.channelCount))
            put("sampleRate", known(f.sampleRate))
            put("width", known(f.width))
            put("height", known(f.height))
            put("frameRate", f.frameRate.coerceAtLeast(0f))
            put("bitrate", known(f.bitrate))
        }
    }

    private fun known(value: Int) = if (value == Format.NO_VALUE) 0 else value

    /** Reacts to preferences changed on screen, for the ones that matter while something is playing. */
    fun settingsChanged(keys: Set<String>) {
        if (keys.any { it.startsWith("eq") || it == "bassBoost" }) effects?.applySettings()
        if (keys.any { it.startsWith("sub") }) screen?.applyCaptionStyle()
        if (keys.any { it == "loop" || it == "shuffle" || it == "autoNext" }) applyLoop()
        changed()
    }

    fun init(context: Context) {
        app = context.applicationContext
    }

    fun ensurePlayer(): ExoPlayer = player ?: ExoPlayer.Builder(app, MatineeRenderers(app) { subtitleDelayMs })
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .setSeekBackIncrementMs(Settings.seekStepSec * 1000L)
        .setSeekForwardIncrementMs(Settings.seekStepSec * 1000L)
        .build()
        .also { created ->
            val session = Util.generateAudioSessionIdV21(app)
            created.audioSessionId = session
            created.addListener(listener)
            player = created
            screen?.let { created.setVideoSurfaceView(it.surface) }
            effects = AudioEffects(session)
            applyLoop()
            speed = if (Settings.rememberSpeed) Settings.speed else 1f
            created.setPlaybackSpeed(speed)
            created.trackSelectionParameters = created.trackSelectionParameters.buildUpon().apply {
                if (Settings.audioLanguage.isNotEmpty()) setPreferredAudioLanguage(Settings.audioLanguage)
                if (Settings.subLanguage.isNotEmpty()) setPreferredTextLanguage(Settings.subLanguage)
            }.build()
            startTicker()
        }

    // ---- Opening ----

    fun open(items: List<PlayItem>, startIndex: Int) {
        savePosition()
        val player = ensurePlayer()
        setVideoEnabled(true)
        queue = items
        index = startIndex
        resetPerVideoState()
        videoSize = VideoSize.UNKNOWN
        load(player, items, startIndex, resumePosition(items[startIndex]), play = true)
        ensureService()
        changed()
    }

    /** Only call while the app is on screen: Android refuses service starts from the background. */
    fun ensureService() {
        if (PlaybackService.instance == null) app.startService(Intent(app, PlaybackService::class.java))
    }

    private fun load(player: ExoPlayer, items: List<PlayItem>, at: Int, positionMs: Long, play: Boolean) {
        opening?.cancel()
        // Lets go of the current decoder. Otherwise it is carried over to the new video, which can draw
        // at the old size, and switching between hardware and software would have no effect.
        player.stop()
        opening = scope.launch {
            val attached = items.map { item -> History[item.uri]?.subtitles.orEmpty() }
            val mediaItems = withContext(Dispatchers.IO) {
                val sidecars = Subtitles.findSidecars(app, items.mapNotNull { it.path })
                items.mapIndexed { i, item -> mediaItem(item, attached[i], sidecars[item.path].orEmpty()) }
            }
            player.setMediaItems(mediaItems, at, positionMs)
            player.prepare()
            player.playWhenReady = play
        }
    }

    private fun mediaItem(item: PlayItem, attached: List<String>, sidecars: List<File>): MediaItem {
        val files = (attached.map(::File).filter { it.exists() }.reversed() + sidecars).distinct()
        return MediaItem.Builder()
            .setUri(item.uri)
            .setMediaId(item.uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).build())
            .setSubtitleConfigurations(files.mapIndexed { i, file -> Subtitles.configuration(file, selected = i == 0) })
            .build()
    }

    private fun resumePosition(item: PlayItem): Long {
        val saved = History[item.uri]?.positionMs ?: 0
        if (!Settings.resume || saved < 5_000) return 0
        tell(Notice("resumed", startMs = saved))
        return saved
    }

    private fun resetPerVideoState() {
        error = null
        ended = false
        cues = emptyList()
        loopStartMs = null
        loopEndMs = null
        subtitleDelayMs = 0
        reportedTrackProblem = false
        notice = null
        changed()
    }

    /** Re-opens the current video in place, for changes the player can't pick up on the fly. */
    private fun reload() {
        val p = player ?: return
        error = null
        load(p, queue, index, positionMs, playWhenReady)
        changed()
    }

    fun retry() {
        error = null
        player?.prepare()
        player?.play()
        changed()
    }

    /** Stops everything and frees the player. */
    fun shutdown() {
        val p = player ?: return
        savePosition()
        opening?.cancel()
        ticker?.cancel()
        player = null
        PlaybackService.instance?.close()
        effects?.release()
        effects = null
        p.removeListener(listener)
        p.release()
        queue = emptyList()
        isPlaying = false
        playWhenReady = false
        buffering = false
        tracks = Tracks.EMPTY
        muted = false
        soundOnly = false
        sleepAt = null
        sleepAtEnd = false
        resetPerVideoState()
    }

    // ---- Transport ----

    fun togglePlay() {
        val p = player ?: return
        if (error != null) return retry()
        Util.handlePlayPauseButtonAction(p)
    }

    fun pause() {
        player?.pause()
    }

    fun seekTo(ms: Long) {
        val p = player ?: return
        val target = ms.coerceIn(0, if (durationMs > 0) durationMs else Long.MAX_VALUE)
        positionMs = target
        ended = false
        p.seekTo(target)
        Bridge.progress()
    }

    fun seekBy(ms: Long) = seekTo(positionMs + ms)

    /** While scrubbing, playback is held and the picture follows the finger. */
    fun setScrubbing(active: Boolean) {
        player?.setScrubbingModeEnabled(active)
    }

    private val hasNext: Boolean get() = index < queue.lastIndex || (Settings.loop == "All" || Settings.shuffle) && queue.size > 1

    fun next() {
        player?.seekToNextMediaItem()
    }

    fun previous() {
        // Same behaviour as a CD player: restart first, then step back.
        if (positionMs > 5_000 || player?.hasPreviousMediaItem() != true) seekTo(0) else player?.seekToPreviousMediaItem()
    }

    fun jumpTo(i: Int) {
        player?.seekToDefaultPosition(i)
        player?.play()
    }

    fun changeSpeed(value: Float) {
        speed = value.coerceIn(0.25f, 4f)
        Settings.speed = speed
        player?.setPlaybackSpeed(speed)
        changed()
    }

    /** Speeds up while a finger is held down, without touching the chosen speed. */
    fun holdSpeed(active: Boolean) {
        player?.setPlaybackSpeed(if (active) maxOf(2f, speed * 2).coerceAtMost(4f) else speed)
    }

    fun toggleMute() {
        muted = !muted
        player?.volume = if (muted) 0f else 1f
        changed()
    }

    fun unmute() {
        if (muted) toggleMute()
    }

    private fun applyLoop() {
        val p = player ?: return
        p.repeatMode = when (Settings.loop) {
            "One" -> Player.REPEAT_MODE_ONE
            "All" -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
        p.shuffleModeEnabled = Settings.shuffle
        p.pauseAtEndOfMediaItems = sleepAtEnd || (!Settings.autoNext && Settings.loop == "Off")
        changed()
    }

    /** First press marks A, second marks B and starts looping, third clears. */
    fun cycleSectionLoop() {
        val a = loopStartMs
        when {
            a == null -> {
                loopStartMs = positionMs
                tell(Notice("loopStart", startMs = positionMs))
            }
            loopEndMs == null && positionMs > a + 500 -> {
                loopEndMs = positionMs
                tell(Notice("loop", startMs = a, endMs = positionMs))
                seekTo(a)
            }
            else -> {
                loopStartMs = null
                loopEndMs = null
                tell(Notice("loopOff"))
            }
        }
    }

    fun sleepIn(minutes: Int) {
        sleepAt = System.currentTimeMillis() + minutes * 60_000L
        sleepAtEnd = false
        applyLoop()
    }

    fun sleepAtEndOfVideo() {
        sleepAt = null
        sleepAtEnd = true
        applyLoop()
    }

    fun cancelSleep() {
        sleepAt = null
        sleepAtEnd = false
        applyLoop()
    }

    fun changeDecoder(software: Boolean) {
        Settings.softwareDecoder = software
        reload()
    }

    /** True while the picture is switched off and only the sound is playing. */
    var soundOnly = false
        private set

    /** Drops the picture while in the background, so only the sound costs battery. */
    fun setVideoEnabled(enabled: Boolean) {
        val p = player ?: return
        soundOnly = !enabled
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !enabled).build()
    }

    // ---- Tracks ----

    fun selectTrack(at: Int) = tracks.groups.getOrNull(at)?.let(::selectTrack) ?: Unit

    private fun selectTrack(group: Tracks.Group) {
        val p = player ?: return
        val language = group.getTrackFormat(0).language
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(group.type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
            .apply {
                // Carry the language over to the next episode, where the override no longer applies.
                if (language != null && group.type == C.TRACK_TYPE_AUDIO) {
                    setPreferredAudioLanguage(language)
                    Settings.audioLanguage = language
                } else if (language != null && group.type == C.TRACK_TYPE_TEXT) {
                    setPreferredTextLanguage(language)
                    Settings.subLanguage = language
                }
            }
            .build()
    }

    fun turnSubtitlesOff() {
        val p = player ?: return
        cues = emptyList()
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
    }

    fun addSubtitle(uri: Uri) {
        val item = current ?: return
        scope.launch {
            val file = withContext(Dispatchers.IO) { Subtitles.import(app, uri) }
            if (file == null) {
                tell(Notice("subtitleUnreadable"))
                return@launch
            }
            History.addSubtitle(item.uri, item.title, file.path)
            pendingSubtitleId = Subtitles.ID_PREFIX + file.path
            reload()
            tell(Notice("subtitleAdded", text = file.name))
        }
    }

    fun changeSubtitleDelay(ms: Long) {
        subtitleDelayMs = ms.coerceIn(-60_000, 60_000)
        changed()
    }

    // ---- Internals ----

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            var ticks = 0
            while (isActive) {
                delay(200)
                val p = player ?: break
                syncPosition(p)
                val a = loopStartMs
                val b = loopEndMs
                if (a != null && b != null && positionMs >= b) seekTo(a)
                sleepAt?.let {
                    if (System.currentTimeMillis() >= it) {
                        cancelSleep()
                        p.pause()
                    }
                }
                if (isPlaying && ++ticks % 25 == 0) savePosition()
            }
        }
    }

    private fun syncPosition(p: ExoPlayer) {
        if (opening?.isActive == true) return
        positionMs = p.currentPosition.coerceAtLeast(0)
        bufferedMs = p.bufferedPosition.coerceAtLeast(0)
        durationMs = p.duration.takeIf { it != C.TIME_UNSET } ?: 0
        Bridge.progress()
    }

    fun savePosition() {
        val p = player ?: return
        val item = current ?: return
        // Only trust the player's clock when it is actually on this video.
        if (p.currentMediaItem?.mediaId != item.uri || p.playbackState == Player.STATE_IDLE) return
        val duration = p.duration.takeIf { it != C.TIME_UNSET } ?: 0
        if (duration > 0 || p.currentPosition > 0) History.recordPosition(item.uri, item.title, p.currentPosition, duration)
    }

    private val listener = object : Player.Listener {
        override fun onEvents(p: Player, events: Player.Events) {
            isPlaying = p.isPlaying
            playWhenReady = p.playWhenReady
            buffering = p.playbackState == Player.STATE_BUFFERING
            ended = p.playbackState == Player.STATE_ENDED
            player?.let(::syncPosition)
            changed()
        }

        override fun onIsPlayingChanged(playing: Boolean) {
            if (!playing) savePosition()
        }

        override fun onPlayWhenReadyChanged(play: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && sleepAtEnd) cancelSleep()
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            if (old.mediaItemIndex == new.mediaItemIndex) return
            val item = queue.getOrNull(old.mediaItemIndex) ?: return
            if (old.mediaItem?.mediaId != item.uri) return
            // Finished on its own: remember it as watched. Skipped: remember where.
            val known = if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) old.positionMs else durationMs
            History.recordPosition(item.uri, item.title, old.positionMs, known)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && reason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) return
            val p = player ?: return
            if (p.currentMediaItemIndex == index) return
            index = p.currentMediaItemIndex
            resetPerVideoState()
            current?.let { item ->
                val resumeAt = resumePosition(item)
                if (resumeAt > 0) p.seekTo(resumeAt)
            }
            // An error leaves the player stopped, and skipping ahead alone doesn't restart it.
            if (p.playbackState == Player.STATE_IDLE) p.prepare()
        }

        override fun onVideoSizeChanged(size: VideoSize) {
            if (size.width > 0 && size.height > 0) videoSize = size
            changed()
        }

        override fun onCues(group: CueGroup) {
            cues = group.cues
        }

        override fun onTracksChanged(newTracks: Tracks) {
            tracks = newTracks
            changed()
            pendingSubtitleId?.let { id ->
                // A merged source prefixes track ids with its position, hence endsWith.
                newTracks.groups.find { it.type == C.TRACK_TYPE_TEXT && it.getTrackFormat(0).id?.endsWith(id) == true }?.let {
                    pendingSubtitleId = null
                    selectTrack(it)
                }
            }
            reportUnplayableTracks(newTracks)
        }

        override fun onPlayerError(e: PlaybackException) {
            error = e
            changed()
        }
    }

    private fun reportUnplayableTracks(tracks: Tracks) {
        if (reportedTrackProblem || tracks.isEmpty) return
        fun broken(type: Int) = tracks.containsType(type) && !tracks.isTypeSupported(type, true)
        val (notice, type) = when {
            broken(C.TRACK_TYPE_VIDEO) -> "noPicture" to C.TRACK_TYPE_VIDEO
            broken(C.TRACK_TYPE_AUDIO) -> "noSound" to C.TRACK_TYPE_AUDIO
            else -> return
        }
        reportedTrackProblem = true
        val format = tracks.groups.first { it.type == type }.getTrackFormat(0)
        tell(Notice(notice, text = format.sampleMimeType.orEmpty()))
    }
}
