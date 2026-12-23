package com.plaayoo.app.ui.library

import androidx.compose.foundation.border

import androidx.compose.ui.draw.clip

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plaayoo.app.BuildConfig
import com.plaayoo.app.data.DecoderPref
import com.plaayoo.app.data.Prefs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onNetwork: () -> Unit, onHistory: () -> Unit = {}) {
    val s by Prefs.settings.collectAsStateWithLifecycle()
    val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) {}
    Scaffold(
        topBar = { TopAppBar(navigationIcon = { BackIcon(onBack) }, title = { Text("Settings", fontWeight = FontWeight.Bold) }) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            Header("Appearance")
            SwitchRow(
                "Glass theme", s.glassTheme,
                "Popups and player overlays become translucent frosted glass" +
                    if (android.os.Build.VERSION.SDK_INT >= 31) " with background blur" else "",
            ) { v -> Prefs.update { it.copy(glassTheme = v) } }
            FolderIconPicker(s.folderIcon) { v -> Prefs.update { it.copy(folderIcon = v) } }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Header("Decoder")
            DecoderPref.entries.forEach { d ->
                RadioRow(d.label, s.decoder == d, d.description) { Prefs.update { it.copy(decoder = d) } }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Header("Gestures")
            Text(
                "Double-tap seek step",
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            listOf(5, 10, 15, 30).forEach { sec ->
                RadioRow("$sec seconds", s.seekStepSec == sec) { Prefs.update { it.copy(seekStepSec = sec) } }
            }
            Text(
                "Press-and-hold speed",
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            listOf(1.5f, 2f, 3f).forEach { sp ->
                RadioRow("${sp}x", s.holdSpeed == sp) { Prefs.update { it.copy(holdSpeed = sp) } }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Header("Playback")
            SwitchRow(
                "Background play", s.backgroundPlay,
                "Keep audio playing when you lock the screen or switch apps. Back still stops playback.",
            ) { v ->
                if (v && android.os.Build.VERSION.SDK_INT >= 33) askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                Prefs.update { it.copy(backgroundPlay = v) }
            }
            SwitchRow("Resume where you left off", s.resume) { v -> Prefs.update { it.copy(resume = v) } }
            SwitchRow("Play next video in folder", s.autoPlayNext) { v -> Prefs.update { it.copy(autoPlayNext = v) } }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Header("Online subtitles")
            Text(
                "Uses OpenSubtitles.com. Get a free API key: create an account at opensubtitles.com, then " +
                    "Profile → API consumers → New consumer. A login is optional and raises the daily download limit.",
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SettingsField("API key", s.osApiKey) { v -> Prefs.update { it.copy(osApiKey = v.trim()) } }
            SettingsField("Username (optional)", s.osUser) { v -> Prefs.update { it.copy(osUser = v.trim()) } }
            SettingsField("Password (optional)", s.osPassword, password = true) { v -> Prefs.update { it.copy(osPassword = v) } }
            Text(
                "Languages: " + s.subLanguages.joinToString { com.plaayoo.app.data.SUBTITLE_LANGUAGES[it] ?: it } +
                    "  (change them in the player's download sheet)",
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Header("Binge")
            androidx.compose.material3.ListItem(
                modifier = Modifier.clickable(onClick = onHistory),
                colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                headlineContent = { Text("Watch history") },
                supportingContent = { Text("Movies and series you saved. Export or import as a file.") },
                trailingContent = { Text("Open", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) },
            )
            SwitchRow(
                "Ask to save finished titles", s.askHistory,
                "After a movie or episode, offer to add it to your watch history",
            ) { v -> Prefs.update { it.copy(askHistory = v) } }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Header("Experimental")
            androidx.compose.material3.ListItem(
                modifier = Modifier.clickable(onClick = onNetwork),
                colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                headlineContent = { Text("Network streams & shares") },
                supportingContent = { Text("Play stream URLs and videos on SMB shares or DLNA servers (beta)") },
                trailingContent = { Text("Open", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) },
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            val lib by com.plaayoo.app.data.MediaRepository.library.collectAsStateWithLifecycle()
            if (s.hiddenFolders.isNotEmpty()) {
                Header("Hidden folders")
                s.hiddenFolders.forEach { id ->
                    val folder = lib.folderById[id]
                    androidx.compose.material3.ListItem(
                        headlineContent = { Text(folder?.name ?: "Folder no longer exists") },
                        supportingContent = { Text(folder?.path ?: "") },
                        trailingContent = {
                            androidx.compose.material3.TextButton(onClick = {
                                Prefs.update { it.copy(hiddenFolders = it.hiddenFolders - id) }
                            }) { Text("Show") }
                        },
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
            }

            Text(
                "plaayoo ${BuildConfig.VERSION_NAME}  ·  ExoPlayer + FFmpeg + libVLC",
                Modifier.padding(16.dp),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsField(label: String, value: String, password: Boolean = false, onChange: (String) -> Unit) {
    androidx.compose.material3.OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        label = { Text(label) },
        visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation()
        else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = if (password) androidx.compose.ui.text.input.KeyboardType.Password
            else androidx.compose.ui.text.input.KeyboardType.Ascii,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Composable
private fun Header(text: String) {
    Text(
        text, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
    )
}

@androidx.compose.runtime.Composable
private fun FolderIconPicker(selected: com.plaayoo.app.data.FolderIconStyle, onSelect: (com.plaayoo.app.data.FolderIconStyle) -> Unit) {
    androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        androidx.compose.material3.Text("Folder icon", style = androidx.compose.material3.MaterialTheme.typography.bodyLarge)
        androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 8.dp))
        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            com.plaayoo.app.data.FolderIconStyle.entries.forEach { style ->
                val on = style == selected
                val cs = androidx.compose.material3.MaterialTheme.colorScheme
                androidx.compose.foundation.layout.Column(
                    Modifier.weight(1f)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                        .border(if (on) 2.dp else 1.dp, if (on) cs.primary else cs.outlineVariant, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                        .clickable { onSelect(style) }
                        .padding(vertical = 12.dp),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                ) {
                    FolderIcon(style, 44.dp)
                    androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 6.dp))
                    androidx.compose.material3.Text(
                        style.label, style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                        color = if (on) cs.primary else cs.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
