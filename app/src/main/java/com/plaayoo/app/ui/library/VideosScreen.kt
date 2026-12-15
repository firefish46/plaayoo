package com.plaayoo.app.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plaayoo.app.data.MediaRepository
import com.plaayoo.app.data.Prefs
import com.plaayoo.app.data.ResumeStore
import com.plaayoo.app.data.Video
import com.plaayoo.app.data.VideoSort
import com.plaayoo.app.data.isNew
import com.plaayoo.app.data.sortVideos

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideosScreen(folderId: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val lib by MediaRepository.library.collectAsStateWithLifecycle()
    val settings by Prefs.settings.collectAsStateWithLifecycle()
    val resumeVersion by ResumeStore.version.collectAsStateWithLifecycle()
    var showSort by rememberSaveable { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<Video?>(null) }
    val folder = lib.folderById[folderId]
    val videos = remember(folder, settings.videoSort, settings.videoSortDesc) {
        folder?.let { sortVideos(it.videos, settings) }.orEmpty()
    }
    // Progress and NEW flags change after watching; recompute them when ResumeStore changes.
    val progress = remember(videos, resumeVersion) { videos.associate { it.id to ResumeStore.progress(it.uri) } }
    val newFlags = remember(videos, resumeVersion) { videos.associate { it.id to it.isNew() } }
    val scroll = TopAppBarDefaults.enterAlwaysScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                navigationIcon = { BackIcon(onBack) },
                title = {
                    Text(folder?.name ?: "", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    IconButton(onClick = { Prefs.update { it.copy(gridView = !it.gridView) } }) {
                        Icon(if (settings.gridView) Icons.Rounded.ViewList else Icons.Rounded.GridView, "Toggle layout")
                    }
                    IconButton(onClick = { showSort = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort") }
                },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                !lib.loaded -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                videos.isEmpty() -> EmptyState("Folder is empty", "Its videos may have been moved or deleted.")
                settings.gridView -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(168.dp),
                    contentPadding = PaddingValues(10.dp, 4.dp, 10.dp, 24.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(videos, key = { it.id }, contentType = { "v" }) { v ->
                        VideoGridItem(v, progress[v.id] ?: 0f, newFlags[v.id] == true, { ctx.openPlayer(v) }, { actionsFor = v })
                    }
                }
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        Text(
                            folder?.path.orEmpty(),
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    items(videos, key = { it.id }, contentType = { "v" }) { v ->
                        VideoRow(v, progress[v.id] ?: 0f, newFlags[v.id] == true, { ctx.openPlayer(v) }, { actionsFor = v })
                    }
                }
            }
        }
    }

    if (showSort) {
        SortSheet(
            title = "Sort videos",
            options = VideoSort.entries.map { it.label },
            selected = settings.videoSort.ordinal,
            descending = settings.videoSortDesc,
            onSelect = { i -> Prefs.update { it.copy(videoSort = VideoSort.entries[i]) } },
            onDescending = { d -> Prefs.update { it.copy(videoSortDesc = d) } },
            onDismiss = { showSort = false },
        )
    }
    actionsFor?.let { v -> VideoActionsSheet(v, onDismiss = { actionsFor = null }, context = ctx) }
}
