package app.replayer.player.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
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
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.replayer.player.data.History
import app.replayer.player.data.LoopMode
import app.replayer.player.data.Settings
import app.replayer.player.data.Video
import app.replayer.player.data.formatTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

data class PlayItem(val uri: String, val title: String, val path: String? = null) {
    constructor(video: Video) : this(video.key, video.title, video.path)
}

/** A short message shown over the video, optionally with one action. */
class Notice(val text: String, val actionLabel: String? = null, val action: () -> Unit = {})

/**
 * The one player in the app. Both the player screen and [PlaybackService] use it, which is what lets
 * a video carry on as audio when the screen goes away. Main thread only.
 */
object Playback {
    // Video can only be decoded from a keyframe onwards, so landing anywhere else means decoding everything
    // since the last one, which can take seconds. These land on a keyframe if there is one close enough.
    private const val KEYFRAME_REACH_US = 10_000_000L
    private val NEAREST_KEYFRAME = SeekParameters(KEYFRAME_REACH_US, KEYFRAME_REACH_US)

    // Repeats a little rather than skipping any. The slack after keeps a position saved on a keyframe
    // from rounding down to the keyframe before it.
    private val KEYFRAME_BEFORE = SeekParameters(KEYFRAME_REACH_US, 500_000)

    /** Work that can wait is put off this long, so it doesn't hold up a video that is just opening. */
    private const val AFTER_PICTURE_MS = 400L

    private lateinit var app: Context
    private val scope = MainScope()
    private var ticker: Job? = null
    private var opening: Job? = null
    private var filling: Job? = null

    /** Where each player is to resume, until its video is loaded far enough to know the keyframes. */
    private val resumeAt = HashMap<ExoPlayer, Long>()
    private var pendingSubtitleId: String? = null
    private var reportedTrackProblem = false

    /** True while a player screen exists; playback without one only survives in the background. */
    var screenAttached = false

    var player by mutableStateOf<ExoPlayer?>(null)
        private set
    var layer by mutableStateOf<VideoLayer?>(null)
        private set
    var effects by mutableStateOf<AudioEffects?>(null)
        private set

    var queue by mutableStateOf<List<PlayItem>>(emptyList())
        private set
    var index by mutableIntStateOf(0)
        private set
    val current: PlayItem? get() = queue.getOrNull(index)

    var isPlaying by mutableStateOf(false)
        private set
    var playWhenReady by mutableStateOf(false)
        private set
    var buffering by mutableStateOf(false)
        private set
    var ended by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0)
        private set
    var bufferedMs by mutableLongStateOf(0)
        private set
    var durationMs by mutableLongStateOf(0)
        private set
    var videoSize by mutableStateOf(VideoSize.UNKNOWN)
        private set
    var tracks by mutableStateOf(Tracks.EMPTY)
        private set
    var cues by mutableStateOf<List<Cue>>(emptyList())
        private set
    var error by mutableStateOf<PlaybackException?>(null)
        private set
    var notice by mutableStateOf<Notice?>(null)

    var speed by mutableFloatStateOf(1f)
        private set
    var muted by mutableStateOf(false)
        private set
    var subtitleDelayMs by mutableLongStateOf(0)
        private set
    var loopStartMs by mutableStateOf<Long?>(null)
        private set
    var loopEndMs by mutableStateOf<Long?>(null)
        private set

    /** Wall-clock time to stop at, or null. */
    var sleepAt by mutableStateOf<Long?>(null)
        private set
    var sleepAtEnd by mutableStateOf(false)
        private set

    fun init(context: Context) {
        app = context.applicationContext
    }

    /** A player nobody is watching yet. Building one takes long enough to notice, so it is done ahead. */
    private class Spare(val player: ExoPlayer, val layer: VideoLayer, val effects: AudioEffects, val settings: List<Any>) {
        /** The video it has started loading, if any. */
        var uri: String? = null
    }

    private var spare: Spare? = null
    private var priming: Job? = null

    /** While the library is on screen, a video could be opened at any moment. */
    var libraryVisible = false
        set(value) {
            field = value
            if (value) warmUp() else dropSpare()
        }

    private fun warmUp() {
        scope.launch {
            withContext(Dispatchers.IO) { ReplayerRenderers.warmUp() }
            delay(200)
            if (libraryVisible && spare == null) spare = build()
        }
    }

    private fun dropSpare() {
        priming?.cancel()
        spare?.let {
            resumeAt.remove(it.player)
            it.player.release()
            it.layer.release()
            it.effects.release()
        }
        spare = null
    }

    /** What a player takes from the settings when it is built. */
    private fun builtFrom() = listOf<Any>(
        Settings.seekStepSec, Settings.rememberSpeed, Settings.speed, Settings.audioLanguage, Settings.subLanguage,
    )

    private fun build(): Spare {
        val created = ExoPlayer.Builder(app, ReplayerRenderers(app) { subtitleDelayMs })
            .setMediaSourceFactory(DefaultMediaSourceFactory(app).setSubtitleParserFactory(SubtitleParsers()))
            // Files on the phone load faster than they play, so there is no need to build up a reserve first.
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMsForLocalPlayback(1_000, 50_000, 100, 500).build())
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(Settings.seekStepSec * 1000L)
            .setSeekForwardIncrementMs(Settings.seekStepSec * 1000L)
            .build()
        val session = Util.generateAudioSessionIdV21(app)
        created.audioSessionId = session
        created.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                if (!tracks.isEmpty) resumeFromKeyframe(created)
            }
        })
        created.setPlaybackSpeed(if (Settings.rememberSpeed) Settings.speed else 1f)
        created.trackSelectionParameters = created.trackSelectionParameters.buildUpon().apply {
            if (Settings.audioLanguage.isNotEmpty()) setPreferredAudioLanguage(Settings.audioLanguage)
            if (Settings.subLanguage.isNotEmpty()) setPreferredTextLanguage(Settings.subLanguage)
        }.build()
        return Spare(created, VideoLayer(created), AudioEffects(session), builtFrom())
    }

    fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        if (spare?.settings != builtFrom()) dropSpare()
        priming?.cancel()
        val ready = spare ?: build()
        spare = null
        ready.player.addListener(listener)
        player = ready.player
        layer = ready.layer
        effects = ready.effects
        speed = ready.player.playbackParameters.speed
        applyLoop()
        startTicker()
        return ready.player
    }

    /** Makes way for the spare, which has the next video ready. What was set by hand carries over to it. */
    private fun retire() {
        val old = player ?: return
        val oldLayer = layer
        val oldEffects = effects
        val next = spare ?: return
        old.removeListener(listener)
        old.stop()
        next.player.volume = old.volume
        next.player.playbackParameters = old.playbackParameters
        next.player.trackSelectionParameters = old.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false).build()
        oldEffects?.let { next.effects.changeBoost(it.boost) }
        opening?.cancel()
        filling?.cancel()
        ticker?.cancel()
        resumeAt.remove(old)
        player = null
        PlaybackService.instance?.use(ensurePlayer())
        scope.launch {
            // Releasing waits for the decoders to close, which the new video shouldn't have to.
            delay(500)
            old.release()
            oldLayer?.release()
            oldEffects?.release()
        }
    }

    // ---- Opening ----

    /**
     * Starts loading a video that is about to be opened, because a finger is on it. Costs nothing if
     * it isn't: call [unprime], or it is dropped after a while.
     */
    fun prime(item: PlayItem) {
        // In case it is the one playing in the background.
        savePosition()
        if (spare?.settings != builtFrom()) {
            dropSpare()
            spare = build()
        }
        val target = spare ?: return
        unprime()
        val position = savedPosition(item)
        priming = scope.launch(Dispatchers.Main.immediate) {
            val files = subtitleFiles(item, Subtitles.Sidecars.known(app, listOfNotNull(item.path)))
            if (position > 0) resumeAt[target.player] = position else resumeAt.remove(target.player)
            start(target.player, item, files, position, play = false)
            target.uri = item.uri
            delay(2_000)
            target.uri = null
            target.player.stop()
        }
    }

    fun unprime() {
        priming?.cancel()
        priming = null
        spare?.let {
            if (it.uri != null) it.player.stop()
            it.uri = null
        }
    }

    fun open(items: List<PlayItem>, startIndex: Int) {
        savePosition()
        val item = items[startIndex]
        val primed = spare?.uri == item.uri && spare?.settings == builtFrom()
        if (primed) retire()
        val player = ensurePlayer()
        setVideoEnabled(true)
        queue = items
        index = startIndex
        resetPerVideoState()
        videoSize = VideoSize.UNKNOWN
        val position = savedPosition(item)
        if (position > 0) notice = Notice("Resumed at ${formatTime(position)}", "Start over") { seekTo(0) }
        if (primed) {
            opening?.cancel()
            player.playWhenReady = true
            // It has been loading without anyone listening.
            listener.onTracksChanged(player.currentTracks)
            listener.onVideoSizeChanged(player.videoSize)
            listener.onCues(player.currentCues)
            syncState(player)
            player.playerError?.let(listener::onPlayerError)
            fillQueue(player, items, startIndex, null)
        } else {
            if (position > 0) resumeAt[player] = position else resumeAt.remove(player)
            load(player, items, startIndex, position, play = true)
        }
        ensureService()
    }

    /** Only call while the app is on screen: Android refuses service starts from the background. */
    fun ensureService() {
        scope.launch {
            delay(AFTER_PICTURE_MS)
            if (player != null && PlaybackService.instance == null) runCatching { app.startService(Intent(app, PlaybackService::class.java)) }
        }
    }

    private fun load(player: ExoPlayer, items: List<PlayItem>, at: Int, positionMs: Long, play: Boolean) {
        opening?.cancel()
        filling?.cancel()
        // Lets go of the current decoder. Otherwise it is carried over to the new video, which can draw
        // at the old size, and switching between hardware and software would have no effect.
        player.stop()
        opening = scope.launch(Dispatchers.Main.immediate) {
            val paths = items.mapNotNull { it.path }
            val sidecars = Subtitles.Sidecars.known(app, paths) ?: withContext(Dispatchers.IO) { Subtitles.Sidecars(app, paths) }
            start(player, items[at], subtitleFiles(items[at], sidecars), positionMs, play)
            fillQueue(player, items, at, sidecars)
        }
    }

    private fun start(player: ExoPlayer, item: PlayItem, subtitles: List<File>, positionMs: Long, play: Boolean) {
        player.setMediaItem(mediaItem(item, subtitles), positionMs)
        player.playWhenReady = play
        player.prepare()
    }

    /** Leaves the main thread only if there is something to copy, since getting back on it takes a while. */
    private suspend fun subtitleFiles(item: PlayItem, sidecars: Subtitles.Sidecars?): List<File> {
        val attached = attachedFiles(item)
        val found = sidecars?.alreadyImported(item.path) ?: withContext(Dispatchers.IO) {
            (sidecars ?: Subtitles.Sidecars(app, listOfNotNull(item.path))).import(item.path)
        }
        return (attached + found).distinct()
    }

    private fun attachedFiles(item: PlayItem): List<File> =
        History[item.uri]?.subtitles.orEmpty().map(::File).filter { it.exists() }.reversed()

    /**
     * Adds the rest of the queue around the video at [at], which is already loading by itself. A folder
     * can hold hundreds of videos and subtitles, too many to wait for.
     */
    private fun fillQueue(player: ExoPlayer, items: List<PlayItem>, at: Int, known: Subtitles.Sidecars?) {
        filling?.cancel()
        if (items.size == 1) return
        filling = scope.launch {
            delay(AFTER_PICTURE_MS)
            val attached = items.map(::attachedFiles)
            val mediaItems = withContext(Dispatchers.IO) {
                val sidecars = known ?: Subtitles.Sidecars(app, items.mapNotNull { it.path })
                items.mapIndexed { i, item ->
                    ensureActive()
                    mediaItem(item, if (i == at) emptyList() else (attached[i] + sidecars.import(item.path)).distinct())
                }
            }
            player.addMediaItems(mediaItems.drop(at + 1))
            player.addMediaItems(0, mediaItems.take(at))
        }
    }

    /** Until the queue is filled the player knows only one video, so moving to another means opening it. */
    private fun openWhileFilling(i: Int): Boolean {
        if (filling?.isActive != true) return false
        open(queue, i)
        return true
    }

    private fun mediaItem(item: PlayItem, subtitles: List<File>): MediaItem = MediaItem.Builder()
        .setUri(item.uri)
        .setMediaId(item.uri)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).build())
        .setSubtitleConfigurations(subtitles.mapIndexed { i, file -> Subtitles.configuration(file, selected = i == 0) })
        .build()

    private fun savedPosition(item: PlayItem): Long {
        val saved = History[item.uri]?.positionMs ?: 0
        return if (Settings.resume && saved >= 5_000) saved else 0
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
    }

    /** Re-opens the current video in place, for changes the player can't pick up on the fly. */
    private fun reload() {
        val p = player ?: return
        error = null
        load(p, queue, index, positionMs, playWhenReady)
    }

    fun retry() {
        error = null
        player?.prepare()
        player?.play()
    }

    /** Stops everything and frees the player. */
    fun shutdown() {
        val p = player ?: return
        savePosition()
        opening?.cancel()
        filling?.cancel()
        ticker?.cancel()
        player = null
        PlaybackService.instance?.close()
        effects?.release()
        effects = null
        p.removeListener(listener)
        resumeAt.remove(p)
        p.release()
        layer?.release()
        layer = null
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
        if (libraryVisible) warmUp()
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

    /** Starts sooner than [seekTo], but may land a few seconds away from [ms]. */
    fun seekNear(ms: Long) = seekTo(ms, NEAREST_KEYFRAME)

    /** Like [seekNear], but always lands on the side of [fromMs] that [ms] is on. */
    fun seekNear(ms: Long, fromMs: Long) {
        val atLeastUs = abs(ms - fromMs) * 1000 / 2
        seekTo(ms, if (ms >= fromMs) SeekParameters(atLeastUs, KEYFRAME_REACH_US) else SeekParameters(KEYFRAME_REACH_US, atLeastUs))
    }

    fun seekTo(ms: Long) = seekTo(ms, SeekParameters.EXACT)

    private fun seekTo(ms: Long, landing: SeekParameters) {
        val p = player ?: return
        val target = ms.coerceIn(0, if (durationMs > 0) durationMs else Long.MAX_VALUE)
        positionMs = target
        ended = false
        resumeAt.remove(p)
        p.setSeekParameters(landing)
        p.seekTo(target)
    }

    fun seekBy(ms: Long) = seekNear(positionMs + ms, fromMs = positionMs)

    /** While scrubbing, playback is held and the picture follows the finger. */
    fun setScrubbing(active: Boolean) {
        player?.setScrubbingModeEnabled(active)
    }

    val hasNext: Boolean get() = index < queue.lastIndex || (Settings.loop == LoopMode.All && queue.size > 1) || Settings.shuffle && queue.size > 1
    val hasPrevious: Boolean get() = queue.isNotEmpty()

    fun next() {
        if (!openWhileFilling(if (index < queue.lastIndex) index + 1 else 0)) player?.seekToNextMediaItem()
    }

    fun previous() {
        // Same behaviour as a CD player: restart first, then step back.
        if (positionMs <= 5_000 && index > 0 && openWhileFilling(index - 1)) return
        if (positionMs > 5_000 || player?.hasPreviousMediaItem() != true) seekTo(0) else player?.seekToPreviousMediaItem()
    }

    fun jumpTo(i: Int) {
        if (i != index && openWhileFilling(i)) return
        player?.seekToDefaultPosition(i)
        player?.play()
    }

    fun changeSpeed(value: Float) {
        speed = value.coerceIn(0.25f, 4f)
        Settings.speed = speed
        player?.setPlaybackSpeed(speed)
    }

    /** Speeds up while a finger is held down, without touching the chosen speed. */
    fun holdSpeed(active: Boolean) {
        player?.setPlaybackSpeed(if (active) maxOf(2f, speed * 2).coerceAtMost(4f) else speed)
    }

    fun toggleMute() {
        muted = !muted
        player?.volume = if (muted) 0f else 1f
    }

    fun unmute() {
        if (muted) toggleMute()
    }

    fun changeLoop(mode: LoopMode) {
        Settings.loop = mode
        applyLoop()
    }

    fun changeShuffle(on: Boolean) {
        Settings.shuffle = on
        applyLoop()
    }

    fun applyLoop() {
        val p = player ?: return
        p.repeatMode = when (Settings.loop) {
            LoopMode.Off -> Player.REPEAT_MODE_OFF
            LoopMode.One -> Player.REPEAT_MODE_ONE
            LoopMode.All -> Player.REPEAT_MODE_ALL
        }
        p.shuffleModeEnabled = Settings.shuffle
        p.pauseAtEndOfMediaItems = sleepAtEnd || (!Settings.autoNext && Settings.loop == LoopMode.Off)
    }

    /** First press marks A, second marks B and starts looping, third clears. */
    fun cycleSectionLoop() {
        val a = loopStartMs
        when {
            a == null -> {
                loopStartMs = positionMs
                notice = Notice("Loop starts at ${formatTime(positionMs)}. Tap again to set the end.")
            }
            loopEndMs == null && positionMs > a + 500 -> {
                loopEndMs = positionMs
                notice = Notice("Looping ${formatTime(a)} to ${formatTime(positionMs)}")
                seekTo(a)
            }
            else -> {
                loopStartMs = null
                loopEndMs = null
                notice = Notice("Section loop off")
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

    /** The shape of the picture, which is known a little before there is one. */
    val expectedSize: VideoSize
        get() {
            if (videoSize != VideoSize.UNKNOWN) return videoSize
            val format = trackGroups(C.TRACK_TYPE_VIDEO).find { it.isSelected }?.getTrackFormat(0) ?: return VideoSize.UNKNOWN
            if (format.width <= 0 || format.height <= 0) return VideoSize.UNKNOWN
            return if (format.rotationDegrees % 180 == 0) VideoSize(format.width, format.height, format.pixelWidthHeightRatio)
            else VideoSize(format.height, format.width, 1 / format.pixelWidthHeightRatio)
        }

    fun trackGroups(type: Int): List<Tracks.Group> = tracks.groups.filter { it.type == type }

    fun selectTrack(group: Tracks.Group) {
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

    val subtitlesOff: Boolean
        get() = trackGroups(C.TRACK_TYPE_TEXT).none { it.isSelected }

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
                notice = Notice("Can't read that file. Use .srt, .vtt, .ass, .ssa or .ttml subtitles.")
                return@launch
            }
            History.addSubtitle(item.uri, item.title, file.path)
            pendingSubtitleId = Subtitles.ID_PREFIX + file.path
            reload()
            notice = Notice("Added ${file.name}")
        }
    }

    fun changeSubtitleDelay(ms: Long) {
        subtitleDelayMs = ms.coerceIn(-60_000, 60_000)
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
    }

    private fun syncState(p: ExoPlayer) {
        isPlaying = p.isPlaying
        playWhenReady = p.playWhenReady
        buffering = p.playbackState == Player.STATE_BUFFERING
        ended = p.playbackState == Player.STATE_ENDED
        syncPosition(p)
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
            player?.let(::syncState)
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
                val position = savedPosition(item)
                resumeAt.remove(p)
                if (position > 0) {
                    notice = Notice("Resumed at ${formatTime(position)}", "Start over") { seekTo(0) }
                    p.seekTo(position)
                    resumeAt[p] = position
                }
            }
            // An error leaves the player stopped, and skipping ahead alone doesn't restart it.
            if (p.playbackState == Player.STATE_IDLE) p.prepare()
        }

        override fun onVideoSizeChanged(size: VideoSize) {
            if (size.width > 0 && size.height > 0) videoSize = size
        }

        override fun onCues(group: CueGroup) {
            cues = group.cues
        }

        override fun onTracksChanged(newTracks: Tracks) {
            tracks = newTracks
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
        }
    }

    /** ExoPlayer starts at the exact position it is given, so this moves it before any decoding happens. */
    private fun resumeFromKeyframe(p: ExoPlayer) {
        val target = resumeAt.remove(p) ?: return
        p.setSeekParameters(KEYFRAME_BEFORE)
        p.seekTo(target)
    }

    private fun reportUnplayableTracks(tracks: Tracks) {
        if (reportedTrackProblem || tracks.isEmpty) return
        fun broken(type: Int) = tracks.containsType(type) && !tracks.isTypeSupported(type, true)
        val what = when {
            broken(C.TRACK_TYPE_VIDEO) -> "picture"
            broken(C.TRACK_TYPE_AUDIO) -> "sound"
            else -> return
        }
        reportedTrackProblem = true
        val type = if (what == "picture") C.TRACK_TYPE_VIDEO else C.TRACK_TYPE_AUDIO
        val codec = tracks.groups.first { it.type == type }.getTrackFormat(0).let(::codecName)
        notice = Notice("This phone can't decode the $what ($codec).")
    }
}
