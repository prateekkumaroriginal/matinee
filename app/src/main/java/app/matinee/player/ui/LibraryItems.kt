package app.matinee.player.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.matinee.player.data.Folder
import app.matinee.player.data.History
import app.matinee.player.data.HistoryEntry
import app.matinee.player.data.Video
import app.matinee.player.data.formatSize
import app.matinee.player.data.formatTime
import app.matinee.player.data.rememberThumbnail

fun plural(n: Int, one: String) = if (n == 1) "1 $one" else "$n ${one}s"

@Composable
fun FolderItem(folder: Folder, grid: Boolean, onClick: () -> Unit) {
    val detail = "${plural(folder.videos.size, "video")} · ${formatSize(folder.sizeBytes)}"
    ItemLayout(
        grid, folder.name, detail, onClick,
        artwork = {
            Artwork((folder.videos.find { it.durationMs > 0 } ?: folder.videos.first()).uri)
            if (folder.newCount > 0) Badge("${folder.newCount} new", Modifier.align(Alignment.TopStart), accent = true)
            Badge(folder.videos.size.toString(), Modifier.align(Alignment.BottomEnd))
        },
        stacked = true,
    )
}

@Composable
fun VideoItem(video: Video, grid: Boolean, showFolder: Boolean, onClick: () -> Unit, onMenu: () -> Unit) {
    val history = History[video.key]
    val quality = when (minOf(video.width, video.height)) {
        in 2160..Int.MAX_VALUE -> "4K"
        in 1440..2159 -> "1440p"
        in 1080..1439 -> "1080p"
        in 720..1079 -> "720p"
        in 1..719 -> "${minOf(video.width, video.height)}p"
        else -> null
    }
    val state = when {
        history == null || history.playedAt == 0L -> null
        history.finished -> "Watched"
        history.positionMs > 0 -> "${formatTime(history.durationMs - history.positionMs)} left"
        else -> null
    }
    ItemLayout(
        grid, video.title,
        listOfNotNull(state, if (showFolder) video.folderName else null, quality, formatSize(video.sizeBytes)).joinToString(" · "),
        onClick, onLongClick = onMenu,
        artwork = {
            Artwork(video.uri, dim = history?.finished == true)
            if (video.isNew) Badge("New", Modifier.align(Alignment.TopStart), accent = true)
            // Android can't read the length of every format; after one viewing the player knows it.
            val length = if (video.durationMs > 0) video.durationMs else history?.durationMs ?: 0
            if (length > 0) Badge(formatTime(length), Modifier.align(Alignment.BottomEnd))
            ProgressLine(history)
        },
        trailing = { IconButton(onMenu) { Icon(Icons.Rounded.MoreVert, "Options for ${video.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) } },
    )
}

@Composable
fun StreamItem(entry: HistoryEntry, onClick: () -> Unit, onRemove: () -> Unit) {
    ItemLayout(
        grid = false, title = entry.title, detail = entry.uri, onClick = onClick,
        artwork = {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
                Icon(Icons.Rounded.Link, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ProgressLine(entry)
        },
        trailing = { IconButton(onRemove) { Icon(Icons.Rounded.Close, "Remove from recent", tint = MaterialTheme.colorScheme.onSurfaceVariant) } },
    )
}

@Composable
private fun ItemLayout(
    grid: Boolean,
    title: String,
    detail: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    stacked: Boolean = false,
    artwork: @Composable BoxScope.() -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    val clickable = Modifier.clip(RoundedCornerShape(12.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick)
    val cover: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            if (stacked) Box(
                Modifier.fillMaxWidth(0.86f).height(4.dp)
                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            Box(Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(RoundedCornerShape(8.dp)), content = artwork)
        }
    }
    val text: @Composable (Modifier, Int) -> Unit = { modifier, lines ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, maxLines = lines, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(
                detail, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (grid) Column(clickable.padding(8.dp)) {
        cover(Modifier.fillMaxWidth())
        text(Modifier.padding(top = 8.dp), 1)
    } else Row(clickable.fillMaxWidth().padding(start = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        cover(Modifier.width(136.dp))
        text(Modifier.weight(1f).padding(start = 14.dp), 2)
        trailing()
    }
}

@Composable
private fun Artwork(uri: Uri, dim: Boolean = false) {
    val image = rememberThumbnail(uri)
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = if (dim) 0.5f else 1f)
        else Icon(Icons.Rounded.Movie, null, tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier, accent: Boolean = false) {
    Text(
        text,
        modifier.padding(6.dp).clip(RoundedCornerShape(4.dp))
            .background(if (accent) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.72f))
            .padding(horizontal = 5.dp, vertical = 1.dp),
        color = if (accent) MaterialTheme.colorScheme.onPrimary else Color.White,
        fontSize = 11.sp, lineHeight = 15.sp,
    )
}

@Composable
private fun BoxScope.ProgressLine(history: HistoryEntry?) {
    val progress = history?.progress ?: 0f
    if (progress <= 0f) return
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.Black.copy(alpha = 0.5f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(MaterialTheme.colorScheme.primary))
    }
}
