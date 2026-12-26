package app.matinee.player.ui.player

import android.content.Context
import android.graphics.Rect
import android.graphics.Typeface
import android.media.AudioManager
import android.view.SurfaceView
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.VideoSize
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import app.matinee.player.data.Settings
import app.matinee.player.data.formatSpeed
import app.matinee.player.data.formatTime
import app.matinee.player.playback.Playback
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Fit(val label: String) {
    Fit("Fit to screen"), Crop("Crop to fill"), Stretch("Stretch"), Original("100%"), Wide("16:9"), Classic("4:3");

    fun next() = entries[(ordinal + 1) % entries.size]
}

enum class Panel { Audio, Subtitles, Speed, Sleep, Equalizer, Queue, Info, More }

/** What the finger is doing right now, echoed on screen. */
sealed interface Hud {
    data class Level(val icon: ImageVector, val percent: Int, val fraction: Float, val boosted: Boolean, val onLeft: Boolean) : Hud
    data class Seek(val targetMs: Long, val deltaMs: Long) : Hud
    data class Skip(val seconds: Int, val forward: Boolean) : Hud
    data class Label(val text: String) : Hud
}

@Stable
class PlayerUi {
    var controls by mutableStateOf(true)
    var locked by mutableStateOf(false)
    var unlockVisible by mutableStateOf(false)
    var panel by mutableStateOf<Panel?>(null)
    var hud by mutableStateOf<Hud?>(null)
    var hudToken by mutableIntStateOf(0)
    var fit by mutableStateOf(Fit.Fit)
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)

    /** Bumped by every touch on a control, to restart the hide timer. */
    var touches by mutableIntStateOf(0)
    var scrubbing by mutableStateOf(false)

    fun flash(value: Hud) {
        hud = value
        hudToken++
    }

    fun changeFit(value: Fit) {
        fit = value
        zoom = 1f
        pan = Offset.Zero
        flash(Hud.Label(value.label))
    }
}

/** System volume from 0 to 1, then amplification from 1 to 2. */
private class Volume(context: Context) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val steps = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

    fun get(): Float = when {
        Playback.muted -> 0f
        else -> manager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / steps + (Playback.effects?.boost ?: 0f)
    }

    fun set(value: Float) {
        Playback.unmute()
        val step = (min(value, 1f) * steps).roundToInt()
        if (step != manager.getStreamVolume(AudioManager.STREAM_MUSIC)) {
            // Do Not Disturb can forbid this on some phones.
            runCatching { manager.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0) }
        }
        Playback.effects?.changeBoost(max(0f, value - 1f))
    }
}

@Composable
fun PlayerScreen(
    inPip: Boolean,
    onBack: () -> Unit,
    onRotate: () -> Unit,
    onPip: (() -> Unit)?,
    onPickSubtitle: () -> Unit,
    onVideoBounds: (Rect) -> Unit,
    brightness: () -> Float,
    onBrightness: (Float) -> Unit,
    onNavigationButtons: (Boolean) -> Unit,
) {
    val ui = remember { PlayerUi() }
    val context = LocalContext.current
    val volume = remember { Volume(context) }

    // Controls leave on their own once the video is running and nobody is using them.
    LaunchedEffect(ui.controls, ui.touches, ui.panel, ui.scrubbing, Playback.isPlaying) {
        if (ui.controls && ui.panel == null && !ui.scrubbing && Playback.isPlaying) {
            delay(3500)
            ui.controls = false
        }
    }
    LaunchedEffect(ui.hudToken) {
        delay(700)
        ui.hud = null
    }
    LaunchedEffect(ui.locked, ui.unlockVisible) {
        if (ui.unlockVisible) {
            delay(2500)
            ui.unlockVisible = false
        }
    }
    LaunchedEffect(Playback.current?.uri) {
        ui.zoom = 1f
        ui.pan = Offset.Zero
    }

    val controlsShown = ui.controls && ui.panel == null && !ui.locked && !inPip
    val navigationButtons = controlsShown && Settings.navButtons
    LaunchedEffect(navigationButtons) { onNavigationButtons(navigationButtons) }

    BackHandler(ui.locked) { ui.unlockVisible = true }
    BackHandler(ui.panel != null) { ui.panel = null }

    val gestures = remember {
        object : GestureHandler {
            private var start = 0f
            private var startMs = 0L

            // A tap outside an open panel closes it at once, without waiting for a second tap.
            override val doubleTapEnabled get() = Settings.gestureDoubleTap && ui.panel == null

            override fun onStart(drag: Drag): Boolean {
                if (Playback.player == null || Playback.error != null) return false
                when (drag) {
                    Drag.Seek -> {
                        if (!Settings.gestureSeek || Playback.durationMs <= 0) return false
                        startMs = Playback.positionMs
                        Playback.setScrubbing(true)
                    }
                    Drag.Brightness -> {
                        if (!Settings.gestureBrightness) return false
                        start = brightness()
                    }
                    Drag.Volume -> {
                        if (!Settings.gestureVolume) return false
                        start = volume.get()
                    }
                    Drag.Hold -> {
                        if (!Settings.gestureHoldSpeed || !Playback.isPlaying) return false
                        Playback.holdSpeed(true)
                        ui.controls = false
                        ui.hud = Hud.Label("${formatSpeed(max(2f, Playback.speed * 2).coerceAtMost(4f))} speed")
                    }
                    Drag.Zoom -> if (!Settings.gestureZoom) return false
                }
                return true
            }

            override fun onDrag(drag: Drag, fraction: Float) {
                when (drag) {
                    Drag.Seek -> {
                        val span = min(Playback.durationMs, 120_000L)
                        val target = (startMs + (fraction * span).toLong()).coerceIn(0, Playback.durationMs)
                        Playback.seekTo(target)
                        ui.hud = Hud.Seek(target, target - startMs)
                    }
                    Drag.Brightness -> {
                        val value = (start + fraction * 1.3f).coerceIn(0f, 1f)
                        onBrightness(value)
                        ui.hud = Hud.Level(Icons.Rounded.BrightnessMedium, (value * 100).roundToInt(), value, false, onLeft = true)
                    }
                    Drag.Volume -> {
                        val limit = if (Playback.effects?.hasBoost == true) 2f else 1f
                        val value = (start + fraction * 1.3f).coerceIn(0f, limit)
                        volume.set(value)
                        val icon = if (value == 0f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp
                        ui.hud = Hud.Level(icon, (value * 100).roundToInt(), value / limit, value > 1f, onLeft = false)
                    }
                    else -> Unit
                }
            }

            override fun onZoom(zoom: Float, pan: Offset) {
                ui.zoom = (ui.zoom * zoom).coerceIn(0.5f, 6f)
                ui.pan += pan
                ui.hud = Hud.Label("${(ui.zoom * 100).roundToInt()}%")
            }

            override fun onEnd(drag: Drag) {
                when (drag) {
                    Drag.Seek -> Playback.setScrubbing(false)
                    Drag.Hold -> Playback.holdSpeed(false)
                    Drag.Zoom -> if (ui.zoom in 0.95f..1.05f) {
                        ui.zoom = 1f
                        ui.pan = Offset.Zero
                    }
                    else -> Unit
                }
                ui.hud?.let(ui::flash)
            }

            override fun onTap() {
                if (ui.panel != null) ui.panel = null else ui.controls = !ui.controls
            }

            override fun onDoubleTap(zone: Zone) {
                if (zone == Zone.Center) return Playback.togglePlay()
                val step = Settings.seekStepSec
                val forward = zone == Zone.Right
                Playback.seekBy(if (forward) step * 1000L else -step * 1000L)
                val previous = (ui.hud as? Hud.Skip)?.takeIf { it.forward == forward }?.seconds ?: 0
                ui.flash(Hud.Skip(previous + step, forward))
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VideoSurface(ui, onVideoBounds)
        Captions(controls = ui.controls && !inPip && !ui.locked, panel = ui.panel != null && !inPip)
        if (inPip) return@Box

        if (ui.locked) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { ui.unlockVisible = !ui.unlockVisible } })
            AnimatedVisibility(ui.unlockVisible, Modifier.align(Alignment.CenterStart), enter = fadeIn(), exit = fadeOut()) {
                Button({ ui.locked = false; ui.unlockVisible = false; ui.controls = true }, Modifier.padding(start = 40.dp)) {
                    Icon(Icons.Rounded.LockOpen, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Unlock")
                }
            }
            return@Box
        }

        Box(
            Modifier.fillMaxSize().playerGestures(gestures).semantics {
                onClick("Show or hide controls") { gestures.onTap(); true }
            }
        )
        AnimatedVisibility(controlsShown, enter = fadeIn(), exit = fadeOut()) {
            Controls(ui, onBack, onRotate, onPip)
        }
        if (Playback.buffering && Playback.error == null && ui.hud == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(48.dp), color = Color.White)
        }
        HudOverlay(ui.hud, belowToolbar = controlsShown)
        NoticeBar()
        Playback.error?.let { ErrorCard(it) }
        PanelHost(ui, onPickSubtitle)
    }
}

@Composable
private fun VideoSurface(ui: PlayerUi, onVideoBounds: (Rect) -> Unit) {
    val player = Playback.player
    val size = Playback.videoSize
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.Center) {
        val (w, h) = pictureSize(ui.fit, size, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val density = LocalDensity.current
        AndroidView(
            factory = ::SurfaceView,
            update = { player?.setVideoSurfaceView(it) },
            onRelease = { Playback.player?.clearVideoSurfaceView(it) },
            modifier = Modifier
                .offset { IntOffset(ui.pan.x.roundToInt(), ui.pan.y.roundToInt()) }
                .requiredSize(with(density) { (w * ui.zoom).toDp() }, with(density) { (h * ui.zoom).toDp() })
                .onGloballyPositioned {
                    val b = it.boundsInWindow()
                    onVideoBounds(Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()))
                },
        )
        // The surface keeps its last frame, so cover it until the new video has one.
        if (size == VideoSize.UNKNOWN) Box(Modifier.fillMaxSize().background(Color.Black))
    }
}

private fun pictureSize(fit: Fit, video: VideoSize, boxW: Float, boxH: Float): Pair<Float, Float> {
    if (video.width == 0 || video.height == 0) return boxW to boxH
    val natural = video.width * video.pixelWidthHeightRatio
    val aspect = when (fit) {
        Fit.Wide -> 16f / 9
        Fit.Classic -> 4f / 3
        else -> natural / video.height
    }
    val boxWider = boxW / boxH > aspect
    return when (fit) {
        Fit.Stretch -> boxW to boxH
        Fit.Original -> natural to video.height.toFloat()
        Fit.Crop -> if (boxWider) boxW to boxW / aspect else boxH * aspect to boxH
        else -> if (boxWider) boxH * aspect to boxH else boxW to boxW / aspect
    }
}

@Composable
private fun Captions(controls: Boolean, panel: Boolean) = BoxWithConstraints(Modifier.fillMaxSize()) {
    // Stay clear of whatever is covering the picture: the bottom controls, or an open panel.
    val landscape = maxWidth > maxHeight
    val navigation = controlInsets().asPaddingValues().calculateBottomPadding()
    val covered = when {
        panel -> if (landscape) 0f else BOTTOM_PANEL_FRACTION + 0.02f
        controls -> (146.dp + navigation) / maxHeight
        else -> 0f
    }
    val lift by animateFloatAsState(covered, label = "captionLift")
    AndroidView(
        factory = { SubtitleView(it).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO } },
        update = { view ->
            view.setCues(Playback.cues)
            view.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * Settings.subSize)
            view.setBottomPaddingFraction(max(Settings.subBottom, lift))
            view.setStyle(
                CaptionStyleCompat(
                    Settings.subColor,
                    Color.Black.copy(alpha = Settings.subBackground).toArgbInt(),
                    android.graphics.Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    android.graphics.Color.BLACK,
                    if (Settings.subBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT,
                )
            )
        },
        modifier = Modifier.fillMaxSize().padding(end = if (panel && landscape) SidePanelWidth else 0.dp),
    )
}

private fun Color.toArgbInt() = android.graphics.Color.argb(alpha, red, green, blue)

private val scrim = Color.Black.copy(alpha = 0.62f)

@Composable
private fun BoxScope.HudOverlay(hud: Hud?, belowToolbar: Boolean) {
    when (hud) {
        null -> Unit
        is Hud.Label -> Text(
            hud.text,
            Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.displayCutout).padding(top = if (belowToolbar) 116.dp else 40.dp).clip(CircleShape).background(scrim).padding(horizontal = 18.dp, vertical = 8.dp),
            color = Color.White, style = MaterialTheme.typography.titleMedium,
        )
        is Hud.Seek -> Column(
            Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp)).background(scrim).padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(formatTime(hud.targetMs), color = Color.White, style = numbers(34))
            Text(
                (if (hud.deltaMs >= 0) "+" else "−") + formatTime(kotlin.math.abs(hud.deltaMs)),
                color = MaterialTheme.colorScheme.primary, style = numbers(17),
            )
        }
        is Hud.Skip -> Column(
            Modifier.align(if (hud.forward) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 72.dp)
                .clip(CircleShape).background(scrim).size(104.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(if (hud.forward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind, null, Modifier.size(32.dp), tint = Color.White)
            Text("${hud.seconds}s", color = Color.White, style = numbers(17))
        }
        // Drawn on the far side from the finger, where the hand doesn't cover it.
        is Hud.Level -> Column(
            Modifier.align(if (hud.onLeft) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 56.dp)
                .clip(RoundedCornerShape(16.dp)).background(scrim).padding(vertical = 14.dp).width(56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val color = if (hud.boosted) MaterialTheme.colorScheme.primary else Color.White
            Text("${hud.percent}", color = color, style = numbers(17))
            Box(Modifier.padding(vertical = 10.dp).size(6.dp, 116.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)), Alignment.BottomCenter) {
                Box(Modifier.fillMaxWidth().fillMaxHeight(hud.fraction).background(color))
            }
            Icon(hud.icon, null, Modifier.size(22.dp), tint = Color.White)
        }
    }
}

/** Fixed-width digits, so times don't jitter as they count. */
fun numbers(size: Int, weight: FontWeight = FontWeight.SemiBold) =
    TextStyle(fontSize = size.sp, fontWeight = weight, fontFeatureSettings = "tnum")

@Composable
private fun BoxScope.NoticeBar() {
    val notice = Playback.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(4500)
            if (Playback.notice === notice) Playback.notice = null
        }
    }
    if (notice == null) return
    Row(
        Modifier.align(Alignment.BottomCenter).windowInsetsPadding(controlInsets()).padding(bottom = 128.dp, start = 24.dp, end = 24.dp)
            .clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(start = 18.dp, end = if (notice.actionLabel != null) 4.dp else 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            notice.text, Modifier.padding(vertical = 14.dp).weight(1f, fill = false),
            color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium,
        )
        if (notice.actionLabel != null) TextButton({ notice.action(); Playback.notice = null }) { Text(notice.actionLabel) }
    }
}

@Composable
private fun BoxScope.ErrorCard(error: PlaybackException) {
    val (title, body) = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "This video is gone" to "The file was moved or deleted."
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "No access to this video" to "Open it again from the library or your file manager."
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "Can't reach the server" to "Check your connection and the address, then try again."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "The server refused the video" to "The link may have expired or need a sign-in."
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
            "Can't open this file" to "It's damaged or in a format Matinee doesn't support."
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
            "The decoder gave up" to "The ${if (Settings.softwareDecoder) "hardware" else "software"} decoder may handle this video."
        else -> "Playback stopped" to error.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' ')
    }
    Column(
        Modifier.align(Alignment.Center).padding(24.dp).widthIn(max = 400.dp).clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            body, Modifier.padding(top = 6.dp, bottom = 18.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (error.errorCode in 4000..4999) {
                val software = Settings.softwareDecoder
                Button({ Playback.changeDecoder(!software) }) { Text(if (software) "Use hardware" else "Use software") }
            } else Button(Playback::retry) { Text("Try again") }
            if (Playback.hasNext) OutlinedButton(Playback::next) { Text("Skip video") }
        }
    }
}
