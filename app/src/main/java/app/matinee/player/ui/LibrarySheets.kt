package app.matinee.player.ui

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.matinee.player.data.History
import app.matinee.player.data.Library
import app.matinee.player.data.Settings
import app.matinee.player.data.SortBy
import app.matinee.player.data.Video
import app.matinee.player.data.formatSize
import app.matinee.player.data.formatTime
import app.matinee.player.playback.PlayItem
import app.matinee.player.ui.player.PlayerActivity
import java.text.DateFormat
import java.util.Date

@Composable
private fun SheetRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(20.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun SortSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            for (by in SortBy.entries) Choice(by.label, Settings.sortBy == by) { Settings.sortBy = by }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            val (up, down) = when (Settings.sortBy) {
                SortBy.Name -> "A to Z" to "Z to A"
                SortBy.Date -> "Oldest first" to "Newest first"
                SortBy.Length -> "Shortest first" to "Longest first"
                SortBy.Size -> "Smallest first" to "Largest first"
            }
            Choice(up, !Settings.sortDescending) { Settings.sortDescending = false }
            Choice(down, Settings.sortDescending) { Settings.sortDescending = true }
        }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick)
        Text(label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun VideoSheet(video: Video, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var renaming by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf(video.title) }

    val delete = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            History.remove(video.key)
            Library.refresh()
        }
        onDismiss()
    }
    val rename = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            val extension = video.name.substringAfterLast('.', "")
            val fullName = if (extension.isEmpty()) newName.trim() else "${newName.trim()}.$extension"
            val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, fullName) }
            val ok = runCatching { context.contentResolver.update(video.uri, values, null, null) > 0 }.getOrDefault(false)
            if (!ok) Toast.makeText(context, "Couldn't rename. That name may already be taken.", Toast.LENGTH_LONG).show()
            Library.refresh()
        }
        onDismiss()
    }

    when {
        renaming -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Rename video") },
            text = { OutlinedTextField(newName, { newName = it.replace('/', ' ') }, Modifier.fillMaxWidth(), singleLine = true) },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank() && newName.trim() != video.title,
                    onClick = {
                        if (Build.VERSION.SDK_INT >= 30) {
                            val request = MediaStore.createWriteRequest(context.contentResolver, listOf(video.uri))
                            rename.launch(IntentSenderRequest.Builder(request.intentSender).build())
                        }
                    },
                ) { Text("Rename") }
            },
            dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
        )

        showInfo -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(video.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    InfoLine("Folder", video.path.substringBeforeLast('/'))
                    InfoLine("Length", formatTime(video.durationMs))
                    InfoLine("Size", formatSize(video.sizeBytes))
                    if (video.width > 0) InfoLine("Resolution", "${video.width} × ${video.height}")
                    InfoLine("Type", video.mimeType)
                    InfoLine("Added", DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(video.addedAtSec * 1000)))
                }
            },
            confirmButton = { TextButton(onDismiss) { Text("Close") } },
        )

        else -> ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                Text(
                    video.title, Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                SheetRow(Icons.Rounded.Headphones, "Play sound only") {
                    onDismiss()
                    PlayerActivity.playSoundOnly(PlayItem(video))
                }
                if ((History[video.key]?.playedAt ?: 0) > 0) SheetRow(Icons.Rounded.Replay, "Forget watch progress") {
                    History.remove(video.key)
                    onDismiss()
                }
                SheetRow(Icons.Rounded.Share, "Share") {
                    val send = Intent(Intent.ACTION_SEND).setType(video.mimeType)
                        .putExtra(Intent.EXTRA_STREAM, video.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(send, null))
                    onDismiss()
                }
                SheetRow(Icons.Rounded.Info, "Details") { showInfo = true }
                if (Library.canModify) {
                    SheetRow(Icons.Rounded.Edit, "Rename") { renaming = true }
                    SheetRow(Icons.Rounded.Delete, "Delete") {
                        if (Build.VERSION.SDK_INT >= 30) {
                            // Android shows its own confirmation before anything is removed.
                            val request = MediaStore.createDeleteRequest(context.contentResolver, listOf(video.uri))
                            delete.launch(IntentSenderRequest.Builder(request.intentSender).build())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun StreamDialog(onDismiss: () -> Unit, onPlay: (String) -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    val recent = Settings.recentUrls.split('\n').filter { it.isNotBlank() }
    val valid = Regex("^(https?|rtsp)://[^\\s/]+.*", RegexOption.IGNORE_CASE).matches(url.trim())
    fun submit(value: String) {
        Settings.recentUrls = (listOf(value) + (recent - value)).take(8).joinToString("\n")
        onPlay(value)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Play from a link") },
        text = {
            Column {
                OutlinedTextField(
                    url, { url = it }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("https://…") },
                    supportingText = { Text("Video file, HLS, DASH or RTSP address") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (valid) submit(url.trim()) }),
                )
                if (recent.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                        for (item in recent) Text(
                            item, Modifier.fillMaxWidth().clickable { submit(item) }.padding(vertical = 12.dp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton({ submit(url.trim()) }, enabled = valid) { Text("Play") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
