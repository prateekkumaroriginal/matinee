package app.replayer.player.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.replayer.player.data.Folder
import app.replayer.player.data.History
import app.replayer.player.data.HistoryEntry
import app.replayer.player.data.Library
import app.replayer.player.data.Video
import app.replayer.player.data.formatSize
import app.replayer.player.data.formatTime
import app.replayer.player.playback.PlayItem
import app.replayer.player.playback.Playback
import app.replayer.player.data.rememberThumbnail
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.drawBehind

fun plural(n: Int, one: String) = if (n == 1) "1 $one" else "$n ${one}s"

@Composable
fun FolderItem(folder: Folder, grid: Boolean, selected: Boolean?, onClick: () -> Unit, onHold: () -> Unit) {
    val detail = "${plural(folder.videos.size, "video")} · ${formatSize(folder.sizeBytes)}"
    ItemLayout(
        grid, folder.name, detail, selected, onClick, onHold,
        artwork = {
            Artwork((folder.videos.find { it.durationMs > 0 } ?: folder.videos.first()).uri)
            if (folder.newCount > 0) Badge("${folder.newCount} new", Modifier.align(Alignment.TopStart), accent = true)
            Badge(folder.videos.size.toString(), Modifier.align(Alignment.BottomEnd))
        },
        stacked = true,
    )
}

/** Starts loading the video as soon as a finger lands on it, and gives up if that was to scroll. */
private fun Modifier.loadOnTouch(video: Video) = pointerInput(video) {
    awaitEachGesture {
        // Watches before the click and the scrolling do, without taking anything from them.
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        Playback.prime(PlayItem(video))
        while (true) {
            val finger = awaitPointerEvent(PointerEventPass.Initial).changes.find { it.id == down.id } ?: break
            if (!finger.pressed) break
            if ((finger.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                Playback.unprime()
                break
            }
        }
    }
}

@Composable
fun VideoItem(
    video: Video, grid: Boolean, showFolder: Boolean, selected: Boolean?,
    onClick: () -> Unit, onHold: () -> Unit, onMenu: () -> Unit,
) {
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
        selected, onClick, onHold,
        modifier = if (selected == null) Modifier.loadOnTouch(video) else Modifier,
        artwork = {
            Artwork(video.uri, dim = history?.finished == true)
            if (video.key in Library.damaged) Badge("Damaged", Modifier.align(Alignment.TopStart))
            else if (video.isNew) Badge("New", Modifier.align(Alignment.TopStart), accent = true)
            // Android can't read the length of every format; after one viewing the player knows it.
            val length = if (video.durationMs > 0) video.durationMs else history?.durationMs ?: 0
            if (length > 0) Badge(formatTime(length), Modifier.align(Alignment.BottomEnd))
            ProgressLine(history)
        },
        trailing = { IconButton(onMenu) { Icon(Icons.Rounded.MoreVert, "Options for ${video.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) } },
    )
}

@Composable
fun StreamItem(entry: HistoryEntry, selected: Boolean?, onClick: () -> Unit, onHold: () -> Unit, onRemove: () -> Unit) {
    ItemLayout(
        grid = false, title = entry.title, detail = entry.uri, selected = selected, onClick = onClick, onHold = onHold,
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
    selected: Boolean?,
    onClick: () -> Unit,
    onHold: () -> Unit,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
    artwork: @Composable BoxScope.() -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    // Not the usual ripple: it would still be animating while the video opens, and holds that up.
    val touches = remember { MutableInteractionSource() }
    val pressed = touches.collectIsPressedAsState()
    val highlight = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
    val clickable = modifier.clip(RoundedCornerShape(12.dp))
        .background(if (selected == true) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
        .drawBehind { if (pressed.value) drawRect(highlight) }
        .combinedClickable(touches, indication = null, onLongClickLabel = "Select", onLongClick = onHold, onClick = onClick)
        .semantics { if (selected != null) this.selected = selected }
    // The options button would open by accident while selecting, but its space stays so nothing moves.
    val end: @Composable () -> Unit = { if (trailing != null) if (selected == null) trailing() else Spacer(Modifier.size(48.dp)) }
    val cover: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            if (stacked) Box(
                Modifier.fillMaxWidth(0.86f).height(4.dp)
                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            Box(Modifier.fillMaxWidth().aspectRatio(16 / 9f).clip(RoundedCornerShape(8.dp))) {
                artwork()
                if (selected != null) SelectionMark(selected, Modifier.align(Alignment.TopEnd))
            }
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
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            text(Modifier.weight(1f), 1)
            end()
        }
    } else Row(clickable.fillMaxWidth().padding(start = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        cover(Modifier.width(136.dp))
        text(Modifier.weight(1f).padding(start = 14.dp), 2)
        end()
    }
}

@Composable
private fun SelectionMark(selected: Boolean, modifier: Modifier) {
    val base = modifier.padding(6.dp).size(24.dp).clip(CircleShape)
    if (selected) Box(base.background(MaterialTheme.colorScheme.primary), Alignment.Center) {
        Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
    } else Box(base.background(Color.Black.copy(alpha = 0.45f)).border(2.dp, Color.White, CircleShape))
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
