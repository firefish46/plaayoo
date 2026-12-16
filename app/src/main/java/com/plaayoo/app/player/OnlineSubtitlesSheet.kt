package com.plaayoo.app.player

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plaayoo.app.data.OpenSubtitles
import com.plaayoo.app.data.Prefs
import com.plaayoo.app.data.SUBTITLE_LANGUAGES
import com.plaayoo.app.data.SubtitleApiException
import com.plaayoo.app.data.SubtitleResult
import com.plaayoo.app.data.cleanTitleForSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnlineSubtitlesContent(
    controller: PlayerController,
    activity: PlayerActivity,
    onDismiss: () -> Unit,
    onNavigate: (PlayerSheet) -> Unit,
) {
    val ctx = LocalContext.current
    val settings by Prefs.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val item = controller.item ?: return
    var query by remember(item) { mutableStateOf(cleanTitleForSearch(item.title)) }
    var results by remember(item) { mutableStateOf<List<SubtitleResult>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.padding(horizontal = 20.dp)) {
        Text("Download subtitles", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("from OpenSubtitles.com", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))

        if (settings.osApiKey.isBlank()) {
            ApiKeySetup()
            return@Column
        }

        fun search() {
            loading = true; error = null
            scope.launch {
                try {
                    val hash = withContext(Dispatchers.IO) { OpenSubtitles.movieHash(ctx, item.uri) }
                    results = OpenSubtitles.search(settings.osApiKey, query, settings.subLanguages, hash)
                } catch (e: SubtitleApiException) {
                    error = e.message
                } finally {
                    loading = false
                }
            }
        }
        LaunchedEffect(item) { if (results == null) search() }

        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            label = { Text("Movie or episode") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            trailingIcon = { IconButton(onClick = { search() }) { Icon(Icons.Rounded.Search, "Search") } },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        var allLanguages by remember { mutableStateOf(false) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Only the chosen languages, unless the user expands the full list.
            SUBTITLE_LANGUAGES.filter { allLanguages || it.key in settings.subLanguages }.forEach { (code, name) ->
                val on = code in settings.subLanguages
                FilterChip(
                    selected = on,
                    onClick = {
                        Prefs.update { s ->
                            val langs = if (on) s.subLanguages - code else s.subLanguages + code
                            s.copy(subLanguages = langs.ifEmpty { setOf("en") })
                        }
                    },
                    label = { Text(name) },
                )
            }
            FilterChip(
                selected = false,
                onClick = { allLanguages = !allLanguages },
                label = { Text(if (allLanguages) "Done" else "+ Languages") },
            )
        }
        Spacer(Modifier.height(8.dp))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        when {
            loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            results?.isEmpty() == true -> Text(
                "No subtitles found. Try a shorter name, or add more languages.",
                Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> results.orEmpty().take(40).forEach { r ->
                ResultRow(r, downloading == r.fileId) {
                    if (downloading != null) return@ResultRow
                    downloading = r.fileId; error = null
                    scope.launch {
                        try {
                            val file = OpenSubtitles.download(ctx, settings.osApiKey, settings.osUser, settings.osPassword, r)
                            controller.addExternalSubtitle(Uri.fromFile(file))
                            controller.show("Subtitle loaded: ${SUBTITLE_LANGUAGES[r.language] ?: r.language}")
                            onDismiss()
                        } catch (e: SubtitleApiException) {
                            error = e.message
                        } catch (e: Exception) {
                            error = "Couldn't save the subtitle"
                        } finally {
                            downloading = null
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultRow(r: SubtitleResult, busy: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(r.release, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            val meta = buildList {
                add(SUBTITLE_LANGUAGES[r.language] ?: r.language.uppercase())
                add(NumberFormat.getIntegerInstance().format(r.downloads) + " downloads")
                if (r.hearingImpaired) add("SDH")
            }.joinToString("  ·  ")
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (r.exactMatch) {
            Icon(Icons.Rounded.Verified, "Exact match for this file", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp))
        }
        if (busy) {
            Spacer(Modifier.width(8.dp))
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
    }
}

/** One-time setup: OpenSubtitles requires each app user's own free API key. */
@Composable
fun ApiKeySetup() {
    var key by remember { mutableStateOf("") }
    Text(
        "Online subtitles need a free OpenSubtitles API key:\n" +
            "1. Create a free account at opensubtitles.com\n" +
            "2. Open your profile → API consumers → New consumer\n" +
            "3. Copy the API key and paste it here",
        style = MaterialTheme.typography.bodyMedium,
    )
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(key, { key = it.trim() }, singleLine = true, label = { Text("API key") }, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Button(onClick = { Prefs.update { it.copy(osApiKey = key) } }, enabled = key.length >= 16) { Text("Save") }
    }
    Text(
        "Optional: add your OpenSubtitles login in Settings for a higher daily download limit.",
        Modifier.padding(top = 8.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
