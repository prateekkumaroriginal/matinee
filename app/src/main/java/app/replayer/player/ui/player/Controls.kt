package app.replayer.player.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.replayer.player.data.LoopMode
import app.replayer.player.data.Settings
import app.replayer.player.data.formatSpeed
import app.replayer.player.data.formatTime
import app.replayer.player.playback.Playback

@Composable
fun Controls(ui: PlayerUi, onBack: () -> Unit, onRotate: () -> Unit, onPip: (() -> Unit)?) {
    fun open(panel: Panel) { ui.panel = panel }
    fun touch(action: () -> Unit) { ui.touches++; action() }

    val insets = controlInsets()
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)))
                .windowInsetsPadding(insets)
                .padding(horizontal = 8.dp).padding(top = 6.dp, bottom = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tool(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack)
                Text(
                    Playback.current?.title.orEmpty(), Modifier.weight(1f).padding(horizontal = 6.dp),
                    color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Tool(Icons.Rounded.Audiotrack, "Audio track") { open(Panel.Audio) }
                Tool(Icons.Rounded.Subtitles, "Subtitles") { open(Panel.Subtitles) }
                if (Playback.queue.size > 1) Tool(Icons.AutoMirrored.Rounded.QueueMusic, "Up next") { open(Panel.Queue) }
                Tool(Icons.Rounded.MoreVert, "More") { open(Panel.More) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                Tool(Icons.Rounded.ScreenRotation, "Rotate screen") { touch(onRotate) }
                Tool(Icons.Rounded.Speed, "Playback speed", on = Playback.speed != 1f, label = formatSpeed(Playback.speed).takeIf { Playback.speed != 1f }) { open(Panel.Speed) }
                Tool(Icons.Rounded.Headphones, "Background play", on = Settings.background) {
                    touch {
                        Settings.background = !Settings.background
                        ui.flash(Hud.Label(if (Settings.background) "Background play on" else "Background play off"))
                    }
                }
                Tool(
                    if (Playback.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    if (Playback.muted) "Unmute" else "Mute", on = Playback.muted,
                ) { touch(Playback::toggleMute) }
                Tool(if (Settings.loop == LoopMode.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat", on = Settings.loop != LoopMode.Off) {
                    touch {
                        val next = LoopMode.entries[(Settings.loop.ordinal + 1) % LoopMode.entries.size]
                        Playback.changeLoop(next)
                        ui.flash(Hud.Label("Repeat: ${next.label.lowercase()}"))
                    }
                }
                val sectionLabel = when {
                    Playback.loopStartMs == null -> "A–B"
                    Playback.loopEndMs == null -> "A–?"
                    else -> "A–B"
                }
                TextTool(sectionLabel, "Repeat a section", on = Playback.loopStartMs != null) { touch(Playback::cycleSectionLoop) }
                Tool(Icons.Rounded.GraphicEq, "Equalizer", on = Settings.eqEnabled) { open(Panel.Equalizer) }
                Tool(Icons.Rounded.Bedtime, "Sleep timer", on = Playback.sleepAt != null || Playback.sleepAtEnd) { open(Panel.Sleep) }
                TextTool(if (Settings.softwareDecoder) "SW" else "HW", "Switch decoder", on = Settings.softwareDecoder) {
                    touch {
                        Playback.changeDecoder(!Settings.softwareDecoder)
                        ui.flash(Hud.Label(if (Settings.softwareDecoder) "Software decoder" else "Hardware decoder"))
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))

        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                .windowInsetsPadding(insets)
                .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 10.dp),
        ) {
            var showRemaining by rememberSaveable { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(formatTime(Playback.positionMs), color = Color.White, style = numbers(14))
                SeekBar(ui, Modifier.weight(1f))
                Text(
                    if (showRemaining) "−" + formatTime(Playback.durationMs - Playback.positionMs) else formatTime(Playback.durationMs),
                    Modifier.clip(CircleShape).clickable(onClickLabel = "Switch between length and time left") { showRemaining = !showRemaining }.padding(4.dp),
                    color = Color.White, style = numbers(14),
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f)) {
                    Tool(Icons.Rounded.Lock, "Lock the screen") { ui.locked = true; ui.unlockVisible = true }
                }
                Tool(Icons.Rounded.SkipPrevious, "Previous", size = 34) { touch(Playback::previous) }
                val showPause = Playback.playWhenReady && !Playback.ended && Playback.error == null
                Box(
                    Modifier.padding(horizontal = 14.dp).size(60.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                        .clickable { touch(Playback::togglePlay) },
                    Alignment.Center,
                ) {
                    val icon = when {
                        Playback.ended -> Icons.Rounded.Replay
                        showPause -> Icons.Rounded.Pause
                        else -> Icons.Rounded.PlayArrow
                    }
                    Icon(icon, if (showPause) "Pause" else "Play", Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onPrimary)
                }
                Tool(Icons.Rounded.SkipNext, "Next", size = 34, enabled = Playback.hasNext) { touch(Playback::next) }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                    Tool(Icons.Rounded.AspectRatio, "Picture size: ${ui.fit.label}", on = ui.fit != Fit.Fit) { touch { ui.changeFit(ui.fit.next()) } }
                    if (onPip != null) Tool(Icons.Rounded.PictureInPictureAlt, "Floating window", onClick = onPip)
                }
            }
        }
    }
}

/**
 * What the controls keep clear of. Room for the navigation buttons stays reserved while they are
 * hidden, so the controls don't jump as both fade.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun controlInsets(): WindowInsets =
    if (Settings.navButtons) WindowInsets.displayCutout.union(WindowInsets.navigationBarsIgnoringVisibility.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
    else WindowInsets.displayCutout

@Composable
private fun Tool(
    icon: ImageVector,
    description: String,
    on: Boolean = false,
    label: String? = null,
    size: Int = 24,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val tint = if (on) MaterialTheme.colorScheme.primary else Color.White
    if (label != null) {
        Row(
            Modifier.height(48.dp).clip(CircleShape).clickable(onClickLabel = description, onClick = onClick).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, description, Modifier.size(size.dp), tint = tint)
            Text(label, color = tint, style = numbers(14))
        }
    } else IconButton(onClick, Modifier.size(48.dp).alpha(if (enabled) 1f else 0.35f), enabled = enabled) {
        Icon(icon, description, Modifier.size(size.dp), tint = tint)
    }
}

@Composable
private fun TextTool(text: String, description: String, on: Boolean, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(48.dp).semantics { contentDescription = description }) {
        Text(text, color = if (on) MaterialTheme.colorScheme.primary else Color.White, style = numbers(14), maxLines = 1)
    }
}

@Composable
private fun SeekBar(ui: PlayerUi, modifier: Modifier) {
    val duration = Playback.durationMs
    val accent = MaterialTheme.colorScheme.primary
    var drag by remember { mutableStateOf<Float?>(null) }
    val played = drag ?: if (duration > 0) (Playback.positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f

    Canvas(
        modifier.height(44.dp)
            .semantics {
                contentDescription = "Position"
                stateDescription = "${formatTime(Playback.positionMs)} of ${formatTime(duration)}"
                progressBarRangeInfo = ProgressBarRangeInfo(played, 0f..1f)
                setProgress { Playback.seekNear((it * duration).toLong()); true }
            }
            .pointerInput(duration) {
                if (duration <= 0) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    fun moveTo(x: Float) {
                        val f = (x / size.width).coerceIn(0f, 1f)
                        drag = f
                        Playback.seekNear((f * duration).toLong())
                    }
                    ui.scrubbing = true
                    Playback.setScrubbing(true)
                    try {
                        moveTo(down.position.x)
                        while (true) {
                            val change = awaitPointerEvent().changes.find { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            moveTo(change.position.x)
                        }
                    } finally {
                        Playback.setScrubbing(false)
                        ui.scrubbing = false
                        drag = null
                    }
                }
            },
    ) {
        val bar = 4.dp.toPx()
        val y = center.y - bar / 2
        fun segment(from: Float, to: Float, color: Color) = drawRoundRect(
            color, Offset(size.width * from, y), Size(size.width * (to - from).coerceAtLeast(0f), bar), CornerRadius(bar / 2),
        )
        segment(0f, 1f, Color.White.copy(alpha = 0.25f))
        if (duration > 0) segment(0f, (Playback.bufferedMs.toFloat() / duration).coerceIn(0f, 1f), Color.White.copy(alpha = 0.3f))
        segment(0f, played, accent)
        if (duration > 0) for (mark in listOfNotNull(Playback.loopStartMs, Playback.loopEndMs)) {
            val x = size.width * mark / duration
            drawRoundRect(Color.White, Offset(x - 1.5.dp.toPx(), center.y - 9.dp.toPx()), Size(3.dp.toPx(), 18.dp.toPx()), CornerRadius(2.dp.toPx()))
        }
        drawCircle(accent, (if (drag != null) 10.dp else 7.dp).toPx(), Offset(size.width * played, center.y))
    }
}
