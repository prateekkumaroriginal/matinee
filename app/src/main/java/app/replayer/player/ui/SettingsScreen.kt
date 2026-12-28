package app.replayer.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.replayer.player.data.Accent
import app.replayer.player.data.History
import app.replayer.player.data.Orientation
import app.replayer.player.data.Settings
import app.replayer.player.data.ThemeMode
import app.replayer.player.playback.Playback

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()), Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).padding(bottom = 32.dp)) {
                Section("Playback") {
                    Toggle("Resume where I left off", Settings.resume) { Settings.resume = it }
                    Toggle("Play the next video automatically", Settings.autoNext) { Settings.autoNext = it; Playback.applyLoop() }
                    Toggle("Shrink to a floating window on Home", Settings.pipOnHome, "Off: playback pauses, or carries on as sound if background play is on") { Settings.pipOnHome = it }
                    Toggle("Background play", Settings.background, "Keep the sound going when you leave the player") { Settings.background = it }
                    Toggle("Remember playback speed", Settings.rememberSpeed) { Settings.rememberSpeed = it }
                    Pick("Screen rotation", Orientation.entries, Settings.orientation, { it.label }) { Settings.orientation = it }
                    Toggle("Show navigation buttons on tap", Settings.navButtons, "Android's back, home and recents buttons come and go with the player controls") { Settings.navButtons = it }
                    Toggle("Software video decoder", Settings.softwareDecoder, "Slower and uses more battery. Try it if a video shows glitches.") { Settings.softwareDecoder = it }
                }
                Section("Gestures") {
                    Toggle("Swipe sideways to seek", Settings.gestureSeek) { Settings.gestureSeek = it }
                    Toggle("Swipe left side for brightness", Settings.gestureBrightness) { Settings.gestureBrightness = it }
                    Toggle("Swipe right side for volume", Settings.gestureVolume) { Settings.gestureVolume = it }
                    Toggle("Double-tap to skip or pause", Settings.gestureDoubleTap) { Settings.gestureDoubleTap = it }
                    Toggle("Hold for double speed", Settings.gestureHoldSpeed) { Settings.gestureHoldSpeed = it }
                    Toggle("Pinch to zoom", Settings.gestureZoom) { Settings.gestureZoom = it }
                    Pick("Double-tap skip", listOf(5, 10, 15, 20, 30, 60), Settings.seekStepSec, { "$it seconds" }) { Settings.seekStepSec = it }
                }
                Section("Appearance") {
                    Pick("Theme", ThemeMode.entries, Settings.theme, { it.label }) { Settings.theme = it }
                    AccentPicker()
                }
                Section("Library") {
                    Toggle("Show incomplete or damaged videos", Settings.showDamaged, "Videos that were cut short or can't be opened") { Settings.showDamaged = it }
                    Line("Access to videos", "Change what Replayer may see, in Android's settings", onClick = context::openAppSettings)
                    Line("Clear watch history", "Also forgets where each video stopped", onClick = { confirmClear = true })
                }
            }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear watch history?") },
        text = { Text("Every video goes back to the start, and subtitles you attached are detached. The videos themselves are not touched.") },
        confirmButton = { TextButton({ History.clear(); confirmClear = false }) { Text("Clear history") } },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, Modifier.padding(start = 20.dp, top = 24.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Column(content = content)
}

@Composable
private fun AccentPicker() {
    val dark = isDarkTheme()
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text("Accent color", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyLarge)
        Text(
            Settings.accent.label, Modifier.padding(horizontal = 20.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            maxItemsInEachRow = 4,
        ) {
            for (accent in Accent.entries) {
                val colors = colorsFor(accent, dark)
                val selected = Settings.accent == accent
                Box(
                    Modifier.size(52.dp).clip(CircleShape)
                        .selectable(selected, role = Role.RadioButton) { Settings.accent = accent }
                        .semantics { contentDescription = accent.label },
                    Alignment.Center,
                ) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(colors.primary), Alignment.Center) {
                        if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(22.dp), tint = colors.onPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, detail: String? = null, onChange: (Boolean) -> Unit) {
    Line(label, detail, Modifier.toggleable(value, role = Role.Switch, onValueChange = onChange)) { Switch(value, null) }
}

@Composable
private fun <T> Pick(label: String, options: List<T>, value: T, name: (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Line(label, name(value), onClick = { open = true })
        DropdownMenu(open, { open = false }) {
            for (o in options) DropdownMenuItem({ Text(name(o), color = if (o == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) }, { onPick(o); open = false })
        }
    }
}

@Composable
private fun Line(label: String, detail: String?, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(
        (if (onClick != null) modifier.clickable(onClick = onClick) else modifier)
            .fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}
