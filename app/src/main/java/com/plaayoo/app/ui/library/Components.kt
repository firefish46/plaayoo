package com.plaayoo.app.ui.library

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.plaayoo.app.ui.theme.AppSheet
import com.plaayoo.app.data.Folder
import com.plaayoo.app.data.Video
import com.plaayoo.app.data.formatDuration
import com.plaayoo.app.data.formatSize
import com.plaayoo.app.data.thumb
import com.plaayoo.app.player.EngineKind
import com.plaayoo.app.player.PlayerActivity

fun Context.openPlayer(video: Video, engine: EngineKind? = null) {
    startActivity(PlayerActivity.intent(this, video.uri, video.title, engine))
}

@Composable
fun VideoThumbnail(video: Video, progress: Float, isNew: Boolean, modifier: Modifier = Modifier, image: Any? = null) {
    Box(
        modifier
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Icon(
            Icons.Rounded.PlayArrow, null,
            Modifier.align(Alignment.Center).size(28.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
        )
        AsyncImage(
            model = image ?: video.thumb(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (isNew) {
            Text(
                "NEW",
                Modifier.align(Alignment.TopStart).padding(4.dp)
                    .background(com.plaayoo.app.ui.theme.Accent, RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                color = com.plaayoo.app.ui.theme.OnAccent, fontSize = 9.sp, fontWeight = FontWeight.Black,
            )
        }
        if (video.durationMs > 0) {
            Text(
                formatDuration(video.durationMs),
                Modifier.align(Alignment.BottomEnd).padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
            )
        }
        if (progress > 0f) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.Black.copy(alpha = 0.4f)))
            Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(3.dp)
                    .background(com.plaayoo.app.ui.theme.accentGradient()),
            )
        }
    }
}

private fun Video.metaLine(): String = listOf(resolutionLabel, formatSize(size), extension.uppercase())
    .filter { it.isNotBlank() }.joinToString("  ·  ")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoRow(video: Video, progress: Float, isNew: Boolean, onClick: () -> Unit, onMore: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress); onMore()
            })
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VideoThumbnail(video, progress, isNew, Modifier.width(124.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                video.title.substringBeforeLast('.'),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                video.metaLine(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onMore) {
            Icon(Icons.Rounded.MoreVert, "More", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoGridItem(video: Video, progress: Float, isNew: Boolean, onClick: () -> Unit, onMore: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Column(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress); onMore()
            })
            .padding(6.dp),
    ) {
        VideoThumbnail(video, progress, isNew, Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Text(
            video.title.substringBeforeLast('.'),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text(
            video.metaLine(), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun FolderRow(folder: Folder, newCount: Int, iconStyle: com.plaayoo.app.data.FolderIconStyle, onLongClick: () -> Unit = {}, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.combinedClickableCompat(onClick, onLongClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { FolderIcon(iconStyle) },
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    folder.name, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (newCount > 0) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "$newCount NEW",
                        Modifier.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        color = MaterialTheme.colorScheme.onPrimary, fontSize = 10.sp, fontWeight = FontWeight.Black,
                    )
                }
            }
        },
        supportingContent = {
            Text(
                "${folder.videos.size} video${if (folder.videos.size == 1) "" else "s"}  ·  ${formatSize(folder.totalSize)}",
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

@Composable
fun FolderGridItem(folder: Folder, newCount: Int, iconStyle: com.plaayoo.app.data.FolderIconStyle, onLongClick: () -> Unit = {}, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).combinedClickableCompat(onClick, onLongClick).padding(6.dp)) {
        Box {
            VideoThumbnail(folder.videos.maxBy { it.dateModified }, 0f, false, Modifier.fillMaxWidth())
            Row(
                Modifier.align(Alignment.TopStart).padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FolderBadgeIcon(iconStyle)
                Spacer(Modifier.width(4.dp))
                Text("${folder.videos.size}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            if (newCount > 0) {
                Text(
                    "$newCount NEW",
                    Modifier.align(Alignment.TopEnd).padding(6.dp)
                        .background(com.plaayoo.app.ui.theme.Accent, RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    color = com.plaayoo.app.ui.theme.OnAccent, fontSize = 9.sp, fontWeight = FontWeight.Black,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(folder.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            formatSize(folder.totalSize), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit, onLongClick: (() -> Unit)? = null) =
    this.combinedClickable(onClick = onClick, onLongClick = onLongClick)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderActionsSheet(folder: Folder, onDismiss: () -> Unit) {
    AppSheet(onDismiss) {
        Column {
            Text(folder.name, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(folder.path, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            SheetAction(Icons.Rounded.VisibilityOff, "Hide folder") {
                com.plaayoo.app.data.Prefs.update { it.copy(hiddenFolders = it.hiddenFolders + folder.id) }
                onDismiss()
            }
            Text(
                "Hidden folders disappear from the library and search. Show them again in Settings.",
                Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.VideoLibrary, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoActionsSheet(video: Video, onDismiss: () -> Unit, context: Context) {
    val showInfo = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val renaming = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val confirmDelete = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val files = rememberFileActions()
    AppSheet(onDismiss) {
        Column {
            Text(
                video.title, Modifier.padding(horizontal = 24.dp),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val seen = androidx.compose.runtime.remember(video) { com.plaayoo.app.data.BingeStore.info(video) }
            if (seen.kind != com.plaayoo.app.data.MediaKind.OTHER) {
                Row(Modifier.padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    BingeBadge(seen.kind)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        seen.title + (seen.episodeLabel?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            SheetAction(Icons.Rounded.PlayArrow, "Play") { onDismiss(); context.openPlayer(video) }
            SheetAction(Icons.Rounded.Memory, "Play with VLC (software decoder)") {
                onDismiss(); context.openPlayer(video, EngineKind.VLC_SW)
            }
            SheetAction(Icons.Rounded.Share, "Share") {
                onDismiss()
                val send = Intent(Intent.ACTION_SEND).setType("video/*")
                    .putExtra(Intent.EXTRA_STREAM, video.uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, "Share video"))
            }
            val bingeInfo = androidx.compose.runtime.remember(video) { com.plaayoo.app.data.BingeStore.info(video) }
            val saving = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            if (bingeInfo.kind == com.plaayoo.app.data.MediaKind.OTHER) {
                SheetAction(Icons.Rounded.Movie, "Add to Binge (it's a movie or series)") {
                    com.plaayoo.app.data.BingeStore.teach(video, true); onDismiss()
                }
            } else {
                SheetAction(Icons.Rounded.RemoveCircleOutline, "Remove from Binge (not a movie or series)") {
                    com.plaayoo.app.data.BingeStore.teach(video, false); onDismiss()
                }
            }
            SheetAction(Icons.Rounded.Bookmark, "Save to watch history") { saving.value = true }
            if (saving.value) {
                SaveToHistorySheet(
                    SaveRequest(
                        bingeInfo.title, bingeInfo.kind, bingeInfo.key,
                        bingeInfo.episodeLabel,
                    ),
                ) { saving.value = false; onDismiss() }
            }
            SheetAction(Icons.Rounded.Edit, "Rename") { renaming.value = !renaming.value; confirmDelete.value = false }
            if (renaming.value) {
                val name = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(video.title.substringBeforeLast('.')) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedTextField(
                        value = name.value, onValueChange = { name.value = it }, singleLine = true,
                        label = { Text("New name") },
                        suffix = { Text("." + video.extension) },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    androidx.compose.material3.Button(onClick = { files.rename(video, name.value) { onDismiss() } }) { Text("Save") }
                }
            }
            SheetAction(Icons.Rounded.Delete, "Delete") {
                renaming.value = false
                // Android 11+ shows its own confirmation; older versions confirm here first.
                if (android.os.Build.VERSION.SDK_INT >= 30) files.delete(video) { onDismiss() }
                else confirmDelete.value = true
            }
            if (confirmDelete.value) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Delete this video permanently?", Modifier.weight(1f))
                    androidx.compose.material3.TextButton(onClick = { confirmDelete.value = false }) { Text("Cancel") }
                    androidx.compose.material3.Button(
                        onClick = { files.delete(video) { onDismiss() } },
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) { Text("Delete") }
                }
            }
            SheetAction(Icons.Rounded.Info, "Details") { showInfo.value = !showInfo.value }
            if (showInfo.value) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 24.dp))
                InfoLine("Location", video.folderPath)
                InfoLine("Size", formatSize(video.size))
                InfoLine("Length", formatDuration(video.durationMs))
                if (video.width > 0) InfoLine("Resolution", "${video.width} × ${video.height}")
                InfoLine("Format", video.extension.uppercase())
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp)) {
        Text(label, Modifier.width(96.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun SheetAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.combinedClickableCompat(onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { Icon(icon, null) },
        headlineContent = { Text(label) },
    )
}

@Composable
fun RadioRow(label: String, selected: Boolean, supporting: String? = null, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.combinedClickableCompat(onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        headlineContent = { Text(label) },
        supportingContent = supporting?.let { { Text(it) } },
    )
}

@Composable
fun SwitchRow(label: String, checked: Boolean, supporting: String? = null, onChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.combinedClickableCompat(onClick = { onChange(!checked) }),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(label) },
        supportingContent = supporting?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
    )
}

@Composable
fun BackIcon(onBack: () -> Unit) {
    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
}
