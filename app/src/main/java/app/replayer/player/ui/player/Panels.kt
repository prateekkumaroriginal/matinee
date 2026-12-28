package app.replayer.player.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Format
import app.replayer.player.data.Settings
import app.replayer.player.data.formatSpeed
import app.replayer.player.data.formatTime
import app.replayer.player.playback.Playback
import app.replayer.player.playback.audioDetail
import app.replayer.player.playback.codecName
import app.replayer.player.playback.trackTitle
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

val SidePanelWidth = 372.dp
const val BOTTOM_PANEL_FRACTION = 0.6f

/** Settings slide in beside the picture in landscape and below it in portrait, so the video stays visible. */
@Composable
fun BoxScope.PanelHost(ui: PlayerUi, onPickSubtitle: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        var last by remember { mutableStateOf(Panel.More) }
        ui.panel?.let { last = it }
        AnimatedVisibility(
            ui.panel != null,
            Modifier.align(if (landscape) Alignment.CenterEnd else Alignment.BottomCenter),
            enter = fadeIn() + if (landscape) slideInHorizontally { it / 3 } else slideInVertically { it / 3 },
            exit = fadeOut() + if (landscape) slideOutHorizontally { it / 3 } else slideOutVertically { it / 3 },
        ) {
            val shape = if (landscape) RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp) else RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                Column(
                    (if (landscape) Modifier.width(SidePanelWidth).fillMaxHeight() else Modifier.fillMaxWidth().heightIn(max = this@BoxWithConstraints.maxHeight * BOTTOM_PANEL_FRACTION))
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .pointerInput(Unit) { detectTapGestures { } } // keep taps from reaching the video
                        .windowInsetsPadding(
                            WindowInsets.displayCutout.only(if (landscape) WindowInsetsSides.End + WindowInsetsSides.Vertical else WindowInsetsSides.Horizontal)
                        ),
                ) {
                    AnimatedContent(last, transitionSpec = { androidx.compose.animation.ContentTransform(fadeIn(), fadeOut()) }, label = "panel") { panel ->
                        PanelContent(panel, ui, onPickSubtitle)
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelContent(panel: Panel, ui: PlayerUi, onPickSubtitle: () -> Unit) {
    Column {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (panel == Panel.Info) IconButton({ ui.panel = Panel.More }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text(
                when (panel) {
                    Panel.Audio -> "Audio track"
                    Panel.Subtitles -> "Subtitles"
                    Panel.Speed -> "Playback speed"
                    Panel.Sleep -> "Sleep timer"
                    Panel.Equalizer -> "Equalizer"
                    Panel.Queue -> "Up next"
                    Panel.Info -> "Video details"
                    Panel.More -> "More"
                },
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            )
            IconButton({ ui.panel = null }) { Icon(Icons.Rounded.Close, "Close") }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            when (panel) {
                Panel.Audio -> AudioPanel()
                Panel.Subtitles -> SubtitlePanel(onPickSubtitle)
                Panel.Speed -> SpeedPanel()
                Panel.Sleep -> SleepPanel(ui)
                Panel.Equalizer -> EqualizerPanel()
                Panel.Queue -> QueuePanel(ui)
                Panel.Info -> InfoPanel()
                Panel.More -> MorePanel(ui)
            }
        }
    }
}

@Composable
private fun Option(title: String, detail: String? = null, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, enabled, Role.RadioButton, onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun Switched(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = onChange).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(value, null)
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.padding(start = 20.dp, top = 18.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Hint(text: String) {
    Text(text, Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Labelled(label: String, value: String, range: ClosedFloatingPointRange<Float>, current: Float, onChange: (Float) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        Row(Modifier.padding(top = 10.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(value, style = numbers(15), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(current, onChange, Modifier.semantics { contentDescription = label }, valueRange = range)
    }
}

@Composable
private fun AudioPanel() {
    val groups = Playback.trackGroups(C.TRACK_TYPE_AUDIO)
    if (groups.isEmpty()) return Hint("This video has no sound.")
    groups.forEachIndexed { i, group ->
        val format = group.getTrackFormat(0)
        val playable = group.isTrackSupported(0, true)
        Option(
            trackTitle(format, i), audioDetail(format) + if (playable) "" else " · not supported by this phone",
            selected = group.isSelected, enabled = playable,
        ) { Playback.selectTrack(group) }
    }
}

private val subtitleColors = listOf(
    0xFFFFFFFF to "White", 0xFFFFE14D to "Yellow", 0xFF7CE38B to "Green", 0xFF6FD3FF to "Blue", 0xFFBFC4CC to "Grey",
)

@Composable
private fun SubtitlePanel(onPickSubtitle: () -> Unit) {
    val groups = Playback.trackGroups(C.TRACK_TYPE_TEXT)
    Option("Off", selected = Playback.subtitlesOff, onClick = Playback::turnSubtitlesOff)
    groups.forEachIndexed { i, group ->
        Option(trackTitle(group.getTrackFormat(0), i), selected = group.isSelected, enabled = group.isTrackSupported(0, true)) { Playback.selectTrack(group) }
    }
    TextButton(onPickSubtitle, Modifier.padding(horizontal = 8.dp)) {
        Icon(Icons.Rounded.Add, null, Modifier.size(20.dp))
        Text("Add subtitle file", Modifier.padding(start = 8.dp))
    }

    Heading("Timing")
    Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val delay = Playback.subtitleDelayMs
        IconButton({ Playback.changeSubtitleDelay(delay - 100) }) { Icon(Icons.Rounded.Remove, "Show subtitles earlier") }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(String.format(Locale.US, "%+.1f s", delay / 1000f).let { if (delay == 0L) "0.0 s" else it }, style = numbers(20))
            Text(
                when { delay > 0 -> "Later, from the next line on"; delay < 0 -> "Earlier, from the next line on"; else -> "In sync with the file" },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton({ Playback.changeSubtitleDelay(delay + 100) }) { Icon(Icons.Rounded.Add, "Show subtitles later") }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceBetween) {
        TextButton({ Playback.changeSubtitleDelay(Playback.subtitleDelayMs - 1000) }) { Text("−1 s") }
        TextButton({ Playback.changeSubtitleDelay(0) }, enabled = Playback.subtitleDelayMs != 0L) { Text("Reset") }
        TextButton({ Playback.changeSubtitleDelay(Playback.subtitleDelayMs + 1000) }) { Text("+1 s") }
    }

    Heading("Appearance")
    Labelled("Size", "${(Settings.subSize * 100).roundToInt()}%", 0.5f..2.5f, Settings.subSize) { Settings.subSize = it }
    Labelled("Height above the bottom", "${(Settings.subBottom * 100).roundToInt()}%", 0f..0.5f, Settings.subBottom) { Settings.subBottom = it }
    Labelled("Background", "${(Settings.subBackground * 100).roundToInt()}%", 0f..1f, Settings.subBackground) { Settings.subBackground = it }
    Switched("Bold", Settings.subBold) { Settings.subBold = it }
    Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((argb, name) in subtitleColors) {
            val selected = Settings.subColor == argb.toInt()
            Box(
                Modifier.size(48.dp).clip(CircleShape).selectable(selected, role = Role.RadioButton) { Settings.subColor = argb.toInt() }
                    .semantics { contentDescription = "$name subtitles" },
                Alignment.Center,
            ) {
                val ring = if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier
                Box(ring.padding(5.dp).size(28.dp).clip(CircleShape).background(Color(argb)))
            }
        }
    }
}

@Composable
private fun SpeedPanel() {
    Labelled("Speed", formatSpeed(Playback.speed), 0.25f..4f, Playback.speed) { Playback.changeSpeed((it * 20).roundToInt() / 20f) }
    FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (s in listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f)) {
            FilterChip(Playback.speed == s, { Playback.changeSpeed(s) }, { Text(formatSpeed(s)) })
        }
    }
    Hint("Voices keep their pitch. To speed up for a moment, hold a finger on the video.")
}

@Composable
private fun SleepPanel(ui: PlayerUi) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val at = Playback.sleepAt
    if (at != null) Hint("Pausing in ${formatTime((at - now).coerceAtLeast(0))}")
    Option("Off", selected = at == null && !Playback.sleepAtEnd, onClick = Playback::cancelSleep)
    Option("When this video ends", selected = Playback.sleepAtEnd) { Playback.sleepAtEndOfVideo(); ui.panel = null }
    for (m in listOf(15, 30, 45, 60, 90)) Option("In $m minutes", selected = false) { Playback.sleepIn(m); ui.panel = null }
}

@Composable
private fun EqualizerPanel() {
    val fx = Playback.effects
    if (fx == null || !fx.hasEqualizer) return Hint("This phone doesn't offer an equalizer to apps.")
    Switched("Use equalizer", Settings.eqEnabled) { Settings.eqEnabled = it; fx.applySettings() }
    if (fx.presets.isNotEmpty()) Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        fx.presets.forEachIndexed { i, name -> FilterChip(Settings.eqPreset == i, { fx.usePreset(i) }, { Text(name) }) }
    }
    val levels = fx.levels()
    fx.bands.forEachIndexed { i, band ->
        val name = if (band.centerHz >= 1000) String.format(Locale.US, "%.1f kHz", band.centerHz / 1000f).replace(".0", "") else "${band.centerHz} Hz"
        Labelled(
            name, String.format(Locale.US, "%+.0f dB", levels[i] / 100f),
            fx.range.first.toFloat()..fx.range.last.toFloat(), levels[i].toFloat(),
        ) { fx.setLevel(i, it.roundToInt()) }
    }
    if (fx.hasBass) Labelled("Bass boost", "${Settings.bassBoost / 10}%", 0f..1000f, Settings.bassBoost.toFloat()) {
        Settings.bassBoost = it.roundToInt()
        Settings.eqEnabled = true
        fx.applySettings()
    }
}

@Composable
private fun QueuePanel(ui: PlayerUi) {
    Playback.queue.forEachIndexed { i, item ->
        Option(item.title, selected = i == Playback.index) { Playback.jumpTo(i); ui.panel = null }
    }
}

@Composable
private fun InfoPanel() {
    @Composable
    fun line(label: String, value: String) = Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }

    fun bitrate(f: Format) = f.bitrate.takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f Mbps", it / 1e6) }
    line("Title", Playback.current?.title.orEmpty())
    line("Location", Playback.current?.run { path ?: uri }.orEmpty())
    line("Length", formatTime(Playback.durationMs))
    Playback.trackGroups(C.TRACK_TYPE_VIDEO).firstOrNull()?.getTrackFormat(0)?.let { f ->
        val rate = f.frameRate.takeIf { it > 0 }?.let { String.format(Locale.US, "%.2f fps", it) }
        line("Video", listOfNotNull(codecName(f), "${f.width} × ${f.height}", rate, bitrate(f)).joinToString(" · "))
    }
    Playback.trackGroups(C.TRACK_TYPE_AUDIO).forEachIndexed { i, g -> line("Audio ${i + 1}", trackTitle(g.getTrackFormat(0), i) + " · " + audioDetail(g.getTrackFormat(0))) }
    Playback.trackGroups(C.TRACK_TYPE_TEXT).forEachIndexed { i, g -> line("Subtitle ${i + 1}", trackTitle(g.getTrackFormat(0), i)) }
}

@Composable
private fun MorePanel(ui: PlayerUi) {
    @Composable
    fun link(icon: ImageVector, label: String, onClick: () -> Unit) = Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }

    link(Icons.Rounded.Info, "Video details") { ui.panel = Panel.Info }
    if (Playback.queue.size > 1) Row(
        Modifier.fillMaxWidth().toggleable(Settings.shuffle, role = Role.Switch) { Playback.changeShuffle(it) }.padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Shuffle, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Shuffle", Modifier.weight(1f).padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
        Switch(Settings.shuffle, null)
    }
    Heading("Picture size")
    for (f in Fit.entries) Option(f.label, selected = ui.fit == f) { ui.changeFit(f) }
}
