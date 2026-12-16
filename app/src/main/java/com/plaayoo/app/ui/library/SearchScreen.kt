package com.plaayoo.app.ui.library

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plaayoo.app.data.MediaRepository
import com.plaayoo.app.data.ResumeStore
import com.plaayoo.app.data.Video
import com.plaayoo.app.data.isNew

@Composable
fun SearchScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val lib by MediaRepository.library.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var actionsFor by remember { mutableStateOf<Video?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val hidden = com.plaayoo.app.data.Prefs.settings.collectAsStateWithLifecycle().value.hiddenFolders
    val results = remember(lib.videos, query, hidden) {
        val q = query.trim()
        if (q.isEmpty()) emptyList()
        else lib.videos.filter {
            it.folderId !in hidden && (it.title.contains(q, ignoreCase = true) || it.folderName.contains(q, ignoreCase = true))
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            item {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    BackIcon(onBack)
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search videos and folders") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.weight(1f).padding(end = 12.dp).focusRequester(focus),
                    )
                }
            }
            if (query.isNotBlank() && results.isEmpty()) {
                item {
                    Text(
                        "Nothing matches “$query”",
                        Modifier.padding(24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(results, key = { it.id }) { v ->
                VideoRow(v, ResumeStore.progress(v.uri), v.isNew(), { ctx.openPlayer(v) }, { actionsFor = v })
            }
        }
    }
    actionsFor?.let { v -> VideoActionsSheet(v, onDismiss = { actionsFor = null }, context = ctx) }
}
