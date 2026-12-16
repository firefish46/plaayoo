package com.plaayoo.app.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plaayoo.app.data.FolderSort
import com.plaayoo.app.data.MediaRepository
import com.plaayoo.app.data.Prefs
import com.plaayoo.app.data.ResumeStore
import com.plaayoo.app.data.formatSize
import com.plaayoo.app.data.isNew
import com.plaayoo.app.data.sortFolders

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersScreen(onOpenFolder: (String) -> Unit, onSearch: () -> Unit, onSettings: () -> Unit, onNetwork: () -> Unit) {
    val ctx = LocalContext.current
    val lib by MediaRepository.library.collectAsStateWithLifecycle()
    val settings by Prefs.settings.collectAsStateWithLifecycle()
    val resumeVersion by ResumeStore.version.collectAsStateWithLifecycle()
    var showSort by rememberSaveable { mutableStateOf(false) }
    val scroll = TopAppBarDefaults.enterAlwaysScrollBehavior()

    val visible = remember(lib.folders, settings.hiddenFolders) { lib.folders.filter { it.id !in settings.hiddenFolders } }
    val folders = remember(visible, settings.folderSort, settings.folderSortDesc) { sortFolders(visible, settings) }
    var folderActions by remember { mutableStateOf<com.plaayoo.app.data.Folder?>(null) }
    val newCounts = remember(lib.folders, resumeVersion) { lib.folders.associate { f -> f.id to f.videos.count { it.isNew() } } }
    val lastVideo = remember(lib, resumeVersion) { ResumeStore.lastPlayed()?.let { lib.videoByUri[it] } }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        buildAnnotatedString {
                            append("pla")
                            withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append("ay") }
                            append("oo")
                        },
                        fontWeight = FontWeight.Black,
                    )
                },
                actions = {
                    IconButton(onClick = onSearch) { Icon(Icons.Rounded.Search, "Search") }
                    IconButton(onClick = onNetwork) { Icon(Icons.Rounded.Lan, "Network") }
                    IconButton(onClick = { Prefs.update { it.copy(gridView = !it.gridView) } }) {
                        Icon(if (settings.gridView) Icons.Rounded.ViewList else Icons.Rounded.GridView, "Toggle layout")
                    }
                    IconButton(onClick = { showSort = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort") }
                    IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "Settings") }
                },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = {
            if (lastVideo != null) {
                ExtendedFloatingActionButton(
                    onClick = { ctx.openPlayer(lastVideo) },
                    icon = { Icon(Icons.Rounded.PlayArrow, null) },
                    text = {
                        Text(
                            lastVideo.title.substringBeforeLast('.'),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 4.dp).widthIn(max = 220.dp),
                        )
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = lib.scanning && lib.loaded,
            onRefresh = { MediaRepository.scan(userInitiated = true) },
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            when {
                !lib.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                folders.isEmpty() -> EmptyState("No videos yet", "Videos you download or record will show up here.")
                settings.gridView -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(168.dp),
                    contentPadding = PaddingValues(10.dp, 4.dp, 10.dp, 96.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { Summary(folders.sumOf { it.videos.size }, folders.size, folders.sumOf { it.totalSize }) }
                    items(folders, key = { it.id }) { f -> FolderGridItem(f, newCounts[f.id] ?: 0, { folderActions = f }) { onOpenFolder(f.id) } }
                }
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                    item { Summary(folders.sumOf { it.videos.size }, folders.size, folders.sumOf { it.totalSize }) }
                    items(folders, key = { it.id }) { f -> FolderRow(f, newCounts[f.id] ?: 0, { folderActions = f }) { onOpenFolder(f.id) } }
                }
            }
        }
    }

    folderActions?.let { f -> FolderActionsSheet(f) { folderActions = null } }

    if (showSort) {
        SortSheet(
            title = "Sort folders",
            options = FolderSort.entries.map { it.label },
            selected = settings.folderSort.ordinal,
            descending = settings.folderSortDesc,
            onSelect = { i -> Prefs.update { it.copy(folderSort = FolderSort.entries[i]) } },
            onDescending = { d -> Prefs.update { it.copy(folderSortDesc = d) } },
            onDismiss = { showSort = false },
        )
    }
}

@Composable
private fun Summary(videos: Int, folders: Int, size: Long) {
    Text(
        "$videos videos  ·  $folders folders  ·  ${formatSize(size)}",
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortSheet(
    title: String,
    options: List<String>,
    selected: Int,
    descending: Boolean,
    onSelect: (Int) -> Unit,
    onDescending: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(title, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            options.forEachIndexed { i, label -> RadioRow(label, i == selected) { onSelect(i) } }
            SwitchRow("Descending", descending) { onDescending(it) }
        }
    }
}
