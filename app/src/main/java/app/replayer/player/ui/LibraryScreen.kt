package app.replayer.player.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.replayer.player.data.Folder
import app.replayer.player.data.History
import app.replayer.player.data.HistoryEntry
import app.replayer.player.data.Library
import app.replayer.player.data.Settings
import app.replayer.player.data.Video
import app.replayer.player.playback.PlayItem
import app.replayer.player.playback.Playback
import app.replayer.player.ui.player.PlayerActivity

private enum class Tab(val label: String, val icon: ImageVector) {
    Folders("Folders", Icons.Rounded.Folder),
    Videos("Videos", Icons.Rounded.VideoLibrary),
    Recent("Recent", Icons.Rounded.History),
}

fun Context.play(videos: List<Video>, video: Video) =
    PlayerActivity.start(this, videos.map(::PlayItem), videos.indexOf(video).coerceAtLeast(0))

private fun Context.play(entry: HistoryEntry) {
    val video = Library.find(entry.uri)
    if (video != null) {
        // Bring the rest of the folder along so next and previous work.
        play(Library.sorted(Library.visible.filter { it.folderId == video.folderId }), video)
    } else {
        PlayerActivity.start(this, listOf(PlayItem(entry.uri, entry.title)), 0)
    }
}

@Composable
fun LibraryApp(access: Access, onRequestAccess: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.Folders) }
    var folderId by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showSort by remember { mutableStateOf(false) }
    var showStream by rememberSaveable { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Video?>(null) }
    var selection by rememberSaveable(stateSaver = SelectionSaver) { mutableStateOf(emptySet()) }

    if (showSettings) {
        SettingsScreen(onBack = { showSettings = false })
        return
    }

    val folders by remember { derivedStateOf { Library.folders() } }
    val allVideos by remember { derivedStateOf { Library.sorted(Library.visible) } }
    val folder = folderId?.let { id -> folders.find { it.id == id } }
    val found = query?.trim()?.takeIf { it.isNotEmpty() }?.let { q ->
        // Inside a folder, search stays in that folder.
        (folder?.videos ?: allVideos).filter { it.name.contains(q, ignoreCase = true) }
    }

    BackHandler(folderId != null) { folderId = null }
    BackHandler(query != null) { query = null }

    val recent by remember {
        derivedStateOf { History.recent().filter { Settings.showDamaged || it.uri !in Library.damaged } }
    }
    val inRecent = found == null && folder == null && tab == Tab.Recent
    val inFolders = found == null && folder == null && tab == Tab.Folders
    val listed = when {
        inRecent -> recent.map { it.uri }
        inFolders -> folders.map { it.id }
        else -> (found ?: folder?.videos ?: allVideos).map { it.key }
    }
    // Items can leave the list while selected: deleted, or found to be damaged and hidden.
    val picked = listed.filterTo(LinkedHashSet()) { it in selection }
    val pick = Selection(picked) { selection = it }
    BackHandler(pick.active) { selection = emptySet() }

    val context = LocalContext.current
    Scaffold(
        topBar = {
            if (pick.active) {
                SelectionBar(
                    count = picked.size,
                    videos = if (inFolders) folders.filter { it.id in picked }.flatMap { it.videos } else picked.mapNotNull(Library::find),
                    onSelectAll = { selection = listed.toSet() },
                    onForget = if (inRecent) ({ picked.forEach(History::remove); selection = emptySet() }) else null,
                    onClose = { selection = emptySet() },
                )
            } else if (query != null) {
                SearchBar(query!!, hint = folder?.let { "Search in ${it.name}" } ?: "Search videos", onChange = { query = it }, onClose = { query = null })
            } else {
                TopAppBar(
                    title = { Text(folder?.name ?: "Replayer", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        if (folder != null) IconButton({ folderId = null }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                        }
                    },
                    actions = {
                        IconButton({ query = "" }) { Icon(Icons.Rounded.Search, folder?.let { "Search in ${it.name}" } ?: "Search videos") }
                        IconButton({ showSort = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort") }
                        IconButton({ Settings.grid = !Settings.grid }) {
                            if (Settings.grid) Icon(Icons.AutoMirrored.Rounded.ViewList, "Show as list")
                            else Icon(Icons.Rounded.GridView, "Show as grid")
                        }
                        IconButton({ showStream = true }) { Icon(Icons.Rounded.Link, "Play from a link") }
                        IconButton({ showSettings = true }) { Icon(Icons.Rounded.Settings, "Settings") }
                    },
                )
            }
        },
        bottomBar = {
            Column {
                NowPlayingBar(atBottom = folder != null)
                if (folder == null) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    for (t in Tab.entries) NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t; query = null; selection = emptySet() },
                        icon = { Icon(t.icon, null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
        floatingActionButton = {
            val last = remember(History.entries.toMap()) { History.recent().firstOrNull { !it.finished && it.positionMs > 0 } }
            if (last != null && Playback.current == null && query == null && tab != Tab.Recent && !pick.active) ExtendedFloatingActionButton(
                onClick = { context.play(last) },
                icon = { Icon(Icons.Rounded.PlayArrow, null) },
                text = { Text(last.title, Modifier.widthIn(max = 180.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = false,
            onRefresh = { if (access != Access.None) Library.refresh() },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                found != null ->
                    if (found.isEmpty()) Message("No matches", "No video name${folder?.let { " in ${it.name}" }.orEmpty()} contains “${query?.trim()}”.")
                    else VideoList(found, pick, showFolder = folder == null) { menuFor = it }
                folder != null -> VideoList(folder.videos, pick) { menuFor = it }
                tab == Tab.Recent -> RecentList(recent, pick) { menuFor = it }
                access == Access.None -> Message(
                    "Let Replayer find your videos",
                    "It needs access to the videos on this phone to list and play them.",
                    "Allow access", onRequestAccess,
                )
                Library.loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                Library.videos.isEmpty() && access == Access.Partial -> Message(
                    "No videos picked", "Replayer can only see the videos you pick. Pick some, or allow all of them.",
                    "Change access", onRequestAccess,
                )
                Library.videos.isEmpty() -> Message(
                    "No videos yet", "Videos you record, download or copy to this phone show up here.",
                )
                Library.visible.isEmpty() -> Message(
                    "Only damaged videos here", "They are hidden. You can show incomplete or damaged videos in Settings.",
                )
                else -> Column {
                    if (access == Access.Partial) PartialAccessBar(onRequestAccess)
                    if (tab == Tab.Folders) FolderList(folders, pick) { folderId = it.id }
                    else VideoList(allVideos, pick, showFolder = true) { menuFor = it }
                }
            }
        }
    }

    if (showSort) SortSheet { showSort = false }
    if (showStream) StreamDialog(onDismiss = { showStream = false }) { url ->
        showStream = false
        val title = url.toUri().lastPathSegment?.ifEmpty { null } ?: url.toUri().host ?: url
        PlayerActivity.start(context, listOf(PlayItem(url, title)), 0)
    }
    menuFor?.let { VideoSheet(it) { menuFor = null } }
}

@Composable
private fun SearchBar(query: String, hint: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // Not when coming back to results, where the keyboard would cover them.
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    TopAppBar(
        navigationIcon = { IconButton(onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close search") } },
        title = {
            TextField(
                query, onChange,
                Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Rounded.Close, "Clear") }
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        },
        colors = TopAppBarDefaults.topAppBarColors(),
    )
}

private val listPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 96.dp)

@Composable
private fun FolderList(folders: List<Folder>, pick: Selection, onOpen: (Folder) -> Unit) {
    SelectableGrid(GridCells.Adaptive(if (Settings.grid) 160.dp else 340.dp), folders.map { it.id }, pick, listPadding) { onHold ->
        items(folders, key = { it.id }) {
            FolderItem(
                it, Settings.grid, pick.stateOf(it.id),
                onClick = { if (pick.active) pick.toggle(it.id) else onOpen(it) }, onHold = { onHold(it.id) },
            )
        }
    }
}

@Composable
private fun VideoList(videos: List<Video>, pick: Selection, showFolder: Boolean = false, onMenu: (Video) -> Unit) {
    val context = LocalContext.current
    SelectableGrid(GridCells.Adaptive(if (Settings.grid) 160.dp else 340.dp), videos.map { it.key }, pick, listPadding) { onHold ->
        items(videos, key = { it.key }) { video ->
            VideoItem(
                video, Settings.grid, showFolder, pick.stateOf(video.key),
                onClick = { if (pick.active) pick.toggle(video.key) else context.play(videos, video) },
                onHold = { onHold(video.key) }, onMenu = { onMenu(video) },
            )
        }
    }
}

@Composable
private fun RecentList(recent: List<HistoryEntry>, pick: Selection, onMenu: (Video) -> Unit) {
    val context = LocalContext.current
    if (recent.isEmpty()) return Message("Nothing watched yet", "Videos you play are kept here so you can pick up where you left off.")
    SelectableGrid(GridCells.Adaptive(340.dp), recent.map { it.uri }, pick, listPadding) { onHold ->
        items(recent, key = { it.uri }) { entry ->
            val video = Library.find(entry.uri)
            val onClick = { if (pick.active) pick.toggle(entry.uri) else context.play(entry) }
            val hold = { onHold(entry.uri) }
            if (video != null) VideoItem(video, grid = false, showFolder = true, pick.stateOf(entry.uri), onClick, hold, onMenu = { onMenu(video) })
            else StreamItem(entry, pick.stateOf(entry.uri), onClick, hold, onRemove = { History.remove(entry.uri) })
        }
    }
}

@Composable
private fun PartialAccessBar(onRequestAccess: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Showing only the videos you picked.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton(onRequestAccess) { Text("Change") }
    }
}

@Composable
private fun Message(title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            body, Modifier.widthIn(max = 320.dp), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            Button(onAction) { Text(action) }
        }
    }
}

/** Shown in the library while something is still playing in the background. */
@Composable
private fun NowPlayingBar(atBottom: Boolean) {
    val context = LocalContext.current
    val item = Playback.current
    AnimatedVisibility(item != null, enter = expandVertically(), exit = shrinkVertically()) {
        if (item == null) return@AnimatedVisibility
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable { PlayerActivity.reopen(context) }
                .then(if (atBottom) Modifier.navigationBarsPadding() else Modifier).padding(start = 16.dp, end = 4.dp).height(60.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(item.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            IconButton(Playback::togglePlay, Modifier.size(48.dp)) {
                Icon(if (Playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (Playback.isPlaying) "Pause" else "Play")
            }
            IconButton(Playback::shutdown, Modifier.size(48.dp)) { Icon(Icons.Rounded.Close, "Stop") }
        }
    }
}
