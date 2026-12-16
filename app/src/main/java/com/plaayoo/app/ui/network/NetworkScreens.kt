package com.plaayoo.app.ui.network

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.clickable
import com.plaayoo.app.data.NetEntry
import com.plaayoo.app.data.NetworkBrowser
import com.plaayoo.app.data.NetworkStore
import com.plaayoo.app.data.titleForUrl
import com.plaayoo.app.player.PlayerActivity
import com.plaayoo.app.ui.library.BackIcon

private val STREAM_SCHEMES = setOf("http", "https", "rtsp", "rtmp", "rtmps", "mms", "mmsh", "udp", "rtp", "smb", "ftp", "sftp")

/** Accepts "example.com/x.m3u8" as https and "\\host\share" as smb. */
fun normalizeUrl(input: String): Uri? {
    var s = input.trim()
    if (s.isEmpty()) return null
    if (s.startsWith("\\\\")) s = "smb://" + s.removePrefix("\\\\").replace('\\', '/')
    if (!s.contains("://")) s = "https://$s"
    val uri = Uri.parse(s)
    if (uri.scheme?.lowercase() !in STREAM_SCHEMES || uri.host.isNullOrBlank()) return null
    return uri
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkScreen(onBack: () -> Unit, onBrowse: (Uri, String) -> Unit) {
    val ctx = LocalContext.current
    val history by NetworkStore.history.collectAsStateWithLifecycle()
    var url by rememberSaveable { mutableStateOf("") }
    var urlError by remember { mutableStateOf(false) }
    var smbHost by rememberSaveable { mutableStateOf("") }
    val browser = remember { NetworkBrowser(ctx) }
    DisposableEffect(Unit) { browser.discover(); onDispose { browser.release() } }
    val servers by browser.state.collectAsStateWithLifecycle()

    fun play(raw: String) {
        val uri = normalizeUrl(raw) ?: run { urlError = true; return }
        urlError = false
        NetworkStore.addToHistory(uri.toString())
        ctx.startActivity(PlayerActivity.intent(ctx, uri, titleForUrl(uri), null))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { BackIcon(onBack) },
                title = { Text("Network", fontWeight = FontWeight.Bold) },
                actions = { IconButton(onClick = { browser.discover() }) { Icon(Icons.Rounded.Refresh, "Search again") } },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { SectionTitle("Open a stream") }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = url, onValueChange = { url = it; urlError = false },
                        placeholder = { Text("https://…/video.m3u8, rtsp://…, smb://…") },
                        singleLine = true, isError = urlError,
                        supportingText = if (urlError) ({ Text("That doesn't look like a stream address") }) else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { play(url) }),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { play(url) }) { Icon(Icons.Rounded.PlayArrow, "Play") }
                }
            }
            if (history.isNotEmpty()) {
                item { SectionTitle("Recent") }
                items(history, key = { "h:$it" }) { h ->
                    ListItem(
                        modifier = Modifier.clickable { play(h) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = { Icon(Icons.Rounded.History, null) },
                        headlineContent = { Text(titleForUrl(Uri.parse(h)), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(h, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingContent = {
                            IconButton(onClick = { NetworkStore.removeFromHistory(h) }) { Icon(Icons.Rounded.Close, "Remove") }
                        },
                    )
                }
            }
            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item {
                Row(Modifier.padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("On your network", Modifier.weight(1f))
                    if (servers.loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            }
            if (!servers.loading && servers.entries.isEmpty()) {
                item {
                    Text(
                        "No shared folders or media servers found. Make sure you're on the same Wi-Fi, or add an SMB server below.",
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(servers.entries, key = { "s:${it.uri}" }) { s ->
                ListItem(
                    modifier = Modifier.clickable { onBrowse(s.uri, s.title) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = { Icon(Icons.Rounded.Dns, null, tint = MaterialTheme.colorScheme.primary) },
                    headlineContent = { Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(serverKind(s.uri), maxLines = 1) },
                )
            }
            item { SectionTitle("Add an SMB server") }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = smbHost, onValueChange = { smbHost = it },
                        placeholder = { Text("192.168.1.10 or nas.local") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            normalizeUrl("smb://" + smbHost.removePrefix("smb://"))?.let { onBrowse(it, smbHost) }
                        }),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        normalizeUrl("smb://" + smbHost.trim().removePrefix("smb://"))?.let { onBrowse(it, smbHost.trim()) }
                    }) { Text("Open") }
                }
            }
        }
    }
}

private fun serverKind(uri: Uri) = when (uri.scheme?.lowercase()) {
    "smb" -> "Shared folders (SMB)"
    "upnp" -> "Media server (DLNA / UPnP)"
    "nfs" -> "NFS share"
    "ftp", "sftp" -> "FTP server"
    else -> uri.scheme ?: ""
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(uri: Uri, title: String, onBack: () -> Unit, onOpenFolder: (Uri, String) -> Unit) {
    val ctx = LocalContext.current
    val browser = remember(uri) { NetworkBrowser(ctx) }
    DisposableEffect(uri) { browser.browse(uri); onDispose { browser.release() } }
    val state by browser.state.collectAsStateWithLifecycle()
    val login by browser.login.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { BackIcon(onBack) },
                title = { Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = { IconButton(onClick = { browser.browse(uri) }) { Icon(Icons.Rounded.Refresh, "Reload") } },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                state.loading && state.entries.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.entries.isEmpty() -> Column(
                    Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(state.error ?: "No videos here", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { browser.browse(uri) }) { Text("Try again") }
                }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(state.entries, key = { it.uri.toString() }) { e -> EntryRow(e) {
                        if (e.isDirectory) onOpenFolder(e.uri, e.title)
                        else ctx.startActivity(PlayerActivity.intent(ctx, e.uri, e.title, null))
                    } }
                }
            }
        }
    }

    login?.let { req ->
        var user by remember(req) { mutableStateOf(req.defaultUser) }
        var pass by remember(req) { mutableStateOf("") }
        var remember by remember(req) { mutableStateOf(true) }
        val passwordFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        val userFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        // Open with the keyboard ready: user name if empty, otherwise straight to the password.
        LaunchedEffect(req) { if (req.defaultUser.isEmpty()) userFocus.requestFocus() else passwordFocus.requestFocus() }
        ModalBottomSheet(
            onDismissRequest = { browser.cancelLogin() },
            sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 24.dp).padding(bottom = 16.dp)) {
                Text(req.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (req.text.isNotBlank()) Text(req.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    user, { user = it }, label = { Text("User name") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { passwordFocus.requestFocus() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(userFocus),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    pass, { pass = it }, label = { Text("Password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { browser.login(user, pass, remember) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(passwordFocus),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(remember, { remember = it })
                    Text("Remember on this device")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { browser.cancelLogin() }) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { browser.login(user, pass, remember) }) { Text("Sign in") }
                }
            }
        }
    }
}

@Composable
private fun EntryRow(e: NetEntry, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            Icon(
                if (e.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Movie, null,
                tint = if (e.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        headlineContent = { Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
    )
}
