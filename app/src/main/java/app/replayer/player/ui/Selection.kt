package app.replayer.player.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.replayer.player.data.History
import app.replayer.player.data.Library
import app.replayer.player.data.Video

/** The items picked in the list on screen. Holding one starts selecting; unpicking the last one ends it. */
class Selection(val keys: Set<String>, private val onChange: (Set<String>) -> Unit) {
    val active get() = keys.isNotEmpty()

    /** Null while nothing is being selected. */
    fun stateOf(key: String): Boolean? = if (active) key in keys else null

    fun replace(keys: Set<String>) = onChange(keys)

    fun toggle(key: String) = onChange(if (key in keys) keys - key else keys + key)
}

/** Survives rotation, except for selections too large for Android to keep. */
val SelectionSaver = listSaver<Set<String>, String>(
    save = { if (it.size <= 500) it.toList() else emptyList() },
    restore = { it.toSet() },
)

/** Android refuses to delete more files than this in one request. */
private const val MAX_DELETE = 2000

/** [onForget] is given in Recent, where items leave the list and the files stay. */
@Composable
fun SelectionBar(count: Int, videos: List<Video>, onSelectAll: () -> Unit, onForget: (() -> Unit)?, onClose: () -> Unit) {
    val context = LocalContext.current
    var deleting by remember { mutableStateOf(emptyList<Video>()) }
    val delete = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            deleting.forEach { video -> History.remove(video.key) }
            Library.refresh()
            if (deleting.size == videos.size) onClose()
        }
    }
    TopAppBar(
        title = { Text("$count selected", maxLines = 1) },
        navigationIcon = { IconButton(onClose) { Icon(Icons.Rounded.Close, "Cancel selection") } },
        actions = {
            IconButton(onSelectAll) { Icon(Icons.Rounded.SelectAll, "Select all") }
            if (videos.isNotEmpty()) IconButton({ if (context.share(videos)) onClose() }) { Icon(Icons.Rounded.Share, "Share") }
            if (onForget != null) IconButton(onForget) { Icon(Icons.Rounded.PlaylistRemove, "Remove from recent") }
            else if (Library.canModify) IconButton({
                if (Build.VERSION.SDK_INT >= 30) {
                    deleting = videos.take(MAX_DELETE)
                    // Android shows its own confirmation before anything is removed.
                    val request = MediaStore.createDeleteRequest(context.contentResolver, deleting.map { it.uri })
                    delete.launch(IntentSenderRequest.Builder(request.intentSender).build())
                }
            }) { Icon(Icons.Rounded.Delete, "Delete") }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    )
}

/** Opens the share sheet. Returns false if Android can't pass on that many videos at once. */
fun Context.share(videos: List<Video>): Boolean {
    val send = if (videos.size == 1) {
        Intent(Intent.ACTION_SEND).setType(videos[0].mimeType).putExtra(Intent.EXTRA_STREAM, videos[0].uri)
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).setType("video/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, videos.mapTo(ArrayList<Uri>()) { it.uri })
    }
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return runCatching { startActivity(Intent.createChooser(send, null)) }
        .onFailure { Toast.makeText(this, "Too many videos to share at once.", Toast.LENGTH_LONG).show() }
        .isSuccess
}
