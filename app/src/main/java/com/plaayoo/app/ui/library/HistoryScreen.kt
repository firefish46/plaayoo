package com.plaayoo.app.ui.library

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plaayoo.app.data.MediaClassifier
import com.plaayoo.app.data.MediaKind
import com.plaayoo.app.data.WatchEntry
import com.plaayoo.app.data.WatchHistory
import com.plaayoo.app.ui.theme.AppSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What to save: a suggested name the user can edit. */
data class SaveRequest(val name: String, val kind: MediaKind, val key: String, val episode: String?)

/** Asks for the name to save a movie or series under in the watch history. */
@Composable
fun SaveToHistorySheet(req: SaveRequest, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(req.name) }
    var kind by remember { mutableStateOf(if (req.kind == MediaKind.EPISODE) MediaKind.EPISODE else MediaKind.MOVIE) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun save() {
        if (name.isBlank()) return
        // A renamed entry keeps the key of what was watched, so later episodes still find it.
        WatchHistory.record(name, kind, req.key.ifBlank { MediaClassifier.normalizeKey(name) }, req.episode)
        Toast.makeText(ctx, "Saved “${name.trim()}” to watch history", Toast.LENGTH_SHORT).show()
        onDismiss()
    }
    AppSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            Text("Save to watch history", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Give it the name you want to see in your list.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Name") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(kind == MediaKind.MOVIE, { kind = MediaKind.MOVIE }, { Text("Movie") }, leadingIcon = { Icon(Icons.Rounded.Movie, null, Modifier.size(18.dp)) })
                FilterChip(kind == MediaKind.EPISODE, { kind = MediaKind.EPISODE }, { Text("Series") }, leadingIcon = { Icon(Icons.Rounded.Tv, null, Modifier.size(18.dp)) })
            }
            req.episode?.let {
                Text("Logs $it as watched.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { save() }, enabled = name.isNotBlank()) { Text("Save") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val entries by WatchHistory.entries.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf<MediaKind?>(null) }
    var editing by remember { mutableStateOf<WatchEntry?>(null) }
    var adding by remember { mutableStateOf(false) }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(WatchHistory.exportJson().toByteArray()) } }.isSuccess
            }
            Toast.makeText(ctx, if (ok) "Exported ${entries.size} titles" else "Couldn't write the file", Toast.LENGTH_SHORT).show()
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
                    val n = WatchHistory.importJson(text)
                    "Imported $n title${if (n == 1) "" else "s"}"
                }.getOrElse { it.message ?: "Couldn't read that file" }
            }
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Watch history", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                        Icon(Icons.Rounded.FileDownload, "Import")
                    }
                    IconButton(onClick = {
                        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        export.launch("plaayoo-watch-history-$day.json")
                    }, enabled = entries.isNotEmpty()) { Icon(Icons.Rounded.FileUpload, "Export") }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Rounded.Add, "Add a title") }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            val movies = entries.count { it.kind == MediaKind.MOVIE }
            val series = entries.size - movies
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(filter == null, { filter = null }, { Text("All ${entries.size}") })
                FilterChip(filter == MediaKind.MOVIE, { filter = MediaKind.MOVIE }, { Text("Movies $movies") })
                FilterChip(filter == MediaKind.EPISODE, { filter = MediaKind.EPISODE }, { Text("Series $series") })
            }
            val shown = entries.filter { filter == null || it.kind == filter }
            if (shown.isEmpty()) {
                EmptyState(
                    "Nothing saved yet",
                    "When you finish a movie or an episode, plaayoo asks if you want to save it here. You can also tap + or import a file exported from plaayoo.",
                )
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(shown, key = { it.id }) { e ->
                        HistoryRow(e, Modifier.combinedClickable(onClick = { editing = e }, onLongClick = { editing = e }))
                    }
                }
            }
        }
    }

    editing?.let { e -> EditEntrySheet(e) { editing = null } }
    if (adding) SaveToHistorySheet(SaveRequest("", MediaKind.MOVIE, "", null)) { adding = false }
}

@Composable
private fun HistoryRow(e: WatchEntry, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (e.kind == MediaKind.MOVIE) Icons.Rounded.Movie else Icons.Rounded.Tv, null, tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(e.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = if (e.kind == MediaKind.MOVIE) {
                "Movie" + if (e.timesWatched > 1) " · watched ${e.timesWatched}×" else ""
            } else {
                "Series" + (if (e.episodes.isNotEmpty()) " · ${e.episodes.size} ep" else "") + (e.lastEpisode?.let { " · last $it" } ?: "")
            }
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(e.lastWatched)),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EditEntrySheet(e: WatchEntry, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(e.name) }
    var confirmDelete by remember { mutableStateOf(false) }
    AppSheet(onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            Text(e.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (e.episodes.isNotEmpty()) {
                Text(e.episodes.joinToString("  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                name, { name = it }, singleLine = true, label = { Text("Name") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { WatchHistory.rename(e.id, name); onDismiss() }),
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = { Icon(Icons.Rounded.Edit, null) },
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { if (confirmDelete) { WatchHistory.remove(e.id); onDismiss() } else confirmDelete = true }) {
                    Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(6.dp))
                    Text(if (confirmDelete) "Tap again to delete" else "Delete", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { WatchHistory.rename(e.id, name); onDismiss() }, enabled = name.isNotBlank()) { Text("Save") }
            }
        }
    }
}
