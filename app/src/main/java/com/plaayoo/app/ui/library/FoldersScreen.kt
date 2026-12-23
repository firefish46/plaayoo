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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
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
import com.plaayoo.app.ui.theme.PlayfulIcon
import com.plaayoo.app.ui.theme.PlayfulToolButton
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.HorizontalDivider

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersScreen(
    onOpenFolder: (String) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onOpenShow: (String) -> Unit,
    onHistory: () -> Unit,
) {
    val ctx = LocalContext.current
    val lib by MediaRepository.library.collectAsStateWithLifecycle()
    val settings by Prefs.settings.collectAsStateWithLifecycle()
    val resumeVersion by ResumeStore.version.collectAsStateWithLifecycle()
    var showSort by rememberSaveable { mutableStateOf(false) }

    val visible = remember(lib.folders, settings.hiddenFolders) { lib.folders.filter { it.id !in settings.hiddenFolders } }
    val folders = remember(visible, settings.folderSort, settings.folderSortDesc) { sortFolders(visible, settings) }
    var folderActions by remember { mutableStateOf<com.plaayoo.app.data.Folder?>(null) }
    val newCounts = remember(lib.folders, resumeVersion) { lib.folders.associate { f -> f.id to f.videos.count { it.isNew() } } }
    // Up to 5 recently played videos that still exist and aren't in hidden folders.
    val allRecents = remember(lib, resumeVersion, settings.hiddenFolders) {
        ResumeStore.recent().mapNotNull { lib.videoByUri[it] }
            .filter { it.folderId !in settings.hiddenFolders }
    }
    val recents = remember(allRecents) { allRecents.take(5) }
    val binge by com.plaayoo.app.data.BingeStore.enabled.collectAsStateWithLifecycle()
    val shelf by com.plaayoo.app.data.BingeStore.shelf.collectAsStateWithLifecycle()
    val spread = remember { SpreadState() }
    var bingeButtonCenter by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val bingeGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    var showHelp by rememberSaveable { mutableStateOf(false) }
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        topBar = {
            Column(Modifier.background(MaterialTheme.colorScheme.surface).statusBarsPadding()) {
                // Header: just the logo.
                PlaayooLogo(30.dp, Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp))
                // Tools on their own row, evenly spaced.
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    PlayfulToolButton(PlayfulIcon.SEARCH, "Search", 0, onSearch)
                    PlayfulToolButton(
                        PlayfulIcon.BINGE, "Binge", 1,
                        { spread.play(bingeButtonCenter) { com.plaayoo.app.data.BingeStore.setEnabled(!binge) } },
                        Modifier.onGloballyPositioned { bingeButtonCenter = it.boundsInRoot().center },
                        highlighted = binge,
                    )
                    if (binge) {
                        PlayfulToolButton(PlayfulIcon.HISTORY, "History", 2, onHistory)
                    } else {
                        PlayfulToolButton(
                            if (settings.gridView) PlayfulIcon.LIST else PlayfulIcon.GRID,
                            if (settings.gridView) "List" else "Grid", 2,
                            { Prefs.update { it.copy(gridView = !it.gridView) } },
                        )
                        PlayfulToolButton(PlayfulIcon.SORT, "Sort", 3, { showSort = true })
                    }
                    PlayfulToolButton(PlayfulIcon.HELP, "Help", 3, { showHelp = true })
                    PlayfulToolButton(PlayfulIcon.SETTINGS, "Settings", 4, onSettings)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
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
                binge -> BingeContent(shelf, allRecents, bingeGridState, onOpenShow)
                else -> {
                    // One grid for both views (list = one column), so Continue watching and the
                    // summary keep their exact place, and their scroll, when switching views.
                    val grid = settings.gridView
                    val edge = if (grid) 10.dp else 0.dp
                    LazyVerticalGrid(
                        columns = if (grid) GridCells.Adaptive(168.dp) else GridCells.Fixed(1),
                        state = gridState,
                        contentPadding = PaddingValues(edge, 4.dp, edge, 96.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (recents.isNotEmpty()) {
                            item(key = "recent", span = { GridItemSpan(maxLineSpan) }) {
                                RecentlyPlayed(recents, Modifier.fullBleed(edge))
                            }
                        }
                        item(key = "summary", span = { GridItemSpan(maxLineSpan) }) {
                            Summary(folders.sumOf { it.videos.size }, folders.size, folders.sumOf { it.totalSize }, Modifier.fullBleed(edge))
                        }
                        items(folders, key = { it.id }) { f ->
                            if (grid) FolderGridItem(f, newCounts[f.id] ?: 0, settings.folderIcon, { folderActions = f }) { onOpenFolder(f.id) }
                            else FolderRow(f, newCounts[f.id] ?: 0, settings.folderIcon, { folderActions = f }) { onOpenFolder(f.id) }
                        }
                    }
                }
            }
        }
    }

    BingeSpread(spread)
    }

    folderActions?.let { f -> FolderActionsSheet(f) { folderActions = null } }
    if (showHelp) HelpSheet { showHelp = false }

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

/** Undo the grid's side padding, so full-width rows sit exactly where they do in list view. */
fun Modifier.fullBleed(edge: androidx.compose.ui.unit.Dp): Modifier = if (edge.value == 0f) this else layout { m, c ->
    val e = edge.roundToPx()
    val w = c.maxWidth + 2 * e
    val p = m.measure(c.copy(minWidth = w, maxWidth = w))
    layout(c.maxWidth, p.height) { p.place(-e, 0) }
}

@Composable
private fun Summary(videos: Int, folders: Int, size: Long, modifier: Modifier = Modifier) {
    Text(
        "$videos videos  ·  $folders folders  ·  ${formatSize(size)}",
        modifier.padding(horizontal = 16.dp, vertical = 8.dp),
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
    com.plaayoo.app.ui.theme.AppSheet(onDismiss) {
        Column {
            Text(title, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            options.forEachIndexed { i, label -> RadioRow(label, i == selected) { onSelect(i) } }
            SwitchRow("Descending", descending) { onDescending(it) }
        }
    }
}
