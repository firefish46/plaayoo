package com.plaayoo.app.ui.library

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plaayoo.app.data.BingeShelf
import com.plaayoo.app.data.BingeStore
import com.plaayoo.app.data.MediaInfo
import com.plaayoo.app.data.MediaKind
import com.plaayoo.app.data.ResumeStore
import com.plaayoo.app.data.Show
import com.plaayoo.app.data.Video
import com.plaayoo.app.data.formatDuration
import com.plaayoo.app.ui.theme.AppSheet
import kotlin.math.hypot
import kotlin.math.max

// ---------------------------------------------------------------------------------------------
// The spread: a soft, colourful ring that bursts out of the Binge button and washes over the
// screen like a drop hitting water, then fades. The content switches while it covers the screen.
// ---------------------------------------------------------------------------------------------

class SpreadState {
    var origin by mutableStateOf(Offset.Zero)
    var runId by mutableStateOf(0)
        private set
    internal var onCovered: () -> Unit = {}
    fun play(from: Offset, whenCovered: () -> Unit) {
        origin = from; onCovered = whenCovered; runId++
    }
}

private val SpreadColors = listOf(
    Color(0xFFB6F23A), // plaayoo lime
    Color(0xFF2EE6D6), // aqua
    Color(0xFF4C7DFF), // blue
    Color(0xFFB45CFF), // violet
    Color(0xFFFF5CA8), // pink
)

@Composable
fun BingeSpread(state: SpreadState, modifier: Modifier = Modifier) {
    val progress = remember { Animatable(0f) }
    val alpha = remember { Animatable(0f) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(state.runId) {
        if (state.runId == 0) return@LaunchedEffect
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        progress.snapTo(0f); alpha.snapTo(1f)
        // Fast start, gentle finish: a drop hitting water.
        val ease = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1f)
        progress.animateTo(0.45f, tween(230, easing = ease))
        state.onCovered()
        progress.animateTo(1f, tween(300, easing = LinearEasing))
        alpha.animateTo(0f, tween(320))
    }
    if (alpha.value <= 0f) return
    Canvas(
        modifier.fillMaxSize().then(
            if (Build.VERSION.SDK_INT >= 31) Modifier.blur(26.dp, BlurredEdgeTreatment.Unbounded) else Modifier
        )
    ) {
        val o = state.origin
        val far = max(max(hypot(o.x, o.y), hypot(size.width - o.x, o.y)), max(hypot(o.x, size.height - o.y), hypot(size.width - o.x, size.height - o.y)))
        val p = progress.value
        val r = (far * 1.25f * p).coerceAtLeast(1f)
        val a = alpha.value
        // A wash that is brightest at the moving edge and thin inside, like a ripple.
        fun ring(radius: Float, strength: Float) {
            if (radius <= 1f) return
            drawCircle(
                Brush.radialGradient(
                    0f to SpreadColors[0].copy(alpha = 0.10f * a * strength),
                    0.45f to SpreadColors[1].copy(alpha = 0.20f * a * strength),
                    0.7f to SpreadColors[2].copy(alpha = 0.38f * a * strength),
                    0.84f to SpreadColors[3].copy(alpha = 0.55f * a * strength),
                    0.93f to SpreadColors[4].copy(alpha = 0.55f * a * strength),
                    0.985f to SpreadColors[0].copy(alpha = 0.6f * a * strength),
                    1f to Color.Transparent,
                    center = o, radius = radius,
                ),
                radius, o,
            )
        }
        ring(r, 1f)
        ring(r * 0.62f, 0.55f) // a second, trailing ripple
    }
}

// ---------------------------------------------------------------------------------------------
// Binge content
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BingeContent(
    shelf: BingeShelf,
    recents: List<Video>,
    gridState: LazyGridState,
    onOpenShow: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var actions by remember { mutableStateOf<Pair<Video, MediaInfo>?>(null) }
    var showActions by remember { mutableStateOf<Show?>(null) }
    var saveRequest by remember { mutableStateOf<SaveRequest?>(null) }
    val inBinge = remember(recents, shelf) { recents.filter { (shelf.info[it.uri]?.kind ?: MediaKind.OTHER) != MediaKind.OTHER } }
    val edge = 10.dp

    if (shelf.movies.isEmpty() && shelf.shows.isEmpty()) {
        EmptyState(
            if (shelf.analysed == 0) "Looking for movies and series…" else "No movies or series found",
            "Binge looks at names, length and folders. Long-press any video in the normal view → Add to Binge.",
        )
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        state = gridState,
        contentPadding = PaddingValues(edge, 4.dp, edge, 96.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "binge-summary", span = { GridItemSpan(maxLineSpan) }) {
            Text(
                buildString {
                    append("${shelf.movies.size} movie${if (shelf.movies.size == 1) "" else "s"}")
                    append("  ·  ${shelf.shows.size} series  ·  long-press to fix a mistake")
                },
                Modifier.fullBleed(edge).padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (inBinge.isNotEmpty()) {
            item(key = "binge-recent", span = { GridItemSpan(maxLineSpan) }) { RecentlyPlayed(inBinge.take(5), Modifier.fullBleed(edge)) { v ->
                shelf.info[v.uri]?.let { i -> i.title + (i.episodeLabel?.let { " · $it" } ?: "") } ?: v.title.substringBeforeLast('.')
            } }
        }
        if (shelf.shows.isNotEmpty()) {
            item(key = "binge-series", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fullBleed(edge).padding(top = 10.dp)) {
                    SectionTitle("Series")
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(shelf.shows, key = { it.key }) { show -> ShowCard(show, { onOpenShow(show.key) }, { showActions = show }) }
                    }
                }
            }
        }
        if (shelf.movies.isNotEmpty()) {
            item(key = "binge-movies", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fullBleed(edge).padding(top = 14.dp)) { SectionTitle("Movies") }
            }
            items(shelf.movies, key = { "m:" + it.first.uri }) { (v, info) ->
                Column(
                    Modifier.clip(RoundedCornerShape(12.dp))
                        .combinedClickable(onClick = { ctx.openPlayer(v) }, onLongClick = { actions = v to info })
                        .padding(6.dp),
                ) {
                    VideoThumbnail(v, ResumeStore.progress(v.uri).coerceAtLeast(0f), isNew = false)
                    Spacer(Modifier.height(6.dp))
                    Text(info.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(formatDuration(v.durationMs), v.resolutionLabel).filter { it.isNotBlank() }.joinToString("  ·  "),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    actions?.let { (v, info) ->
        BingeItemSheet(v, info) { actions = null }
    }
    showActions?.let { show ->
        AppSheet({ showActions = null }) {
            Column {
                Text(show.title, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                SheetAction(Icons.Rounded.PlayArrow, "Open") { showActions = null; onOpenShow(show.key) }
                SheetAction(Icons.Rounded.Bookmark, "Save to watch history") {
                    saveRequest = SaveRequest(show.title, MediaKind.EPISODE, show.key, null)
                    showActions = null
                }
                SheetAction(Icons.Rounded.RemoveCircleOutline, "Not a series — remove from Binge") {
                    show.episodes.forEach { BingeStore.teach(it.first, false) }
                    showActions = null
                }
            }
        }
    }
    saveRequest?.let { req -> SaveToHistorySheet(req) { saveRequest = null } }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

/** Next episode to watch: the first one not finished. */
fun Show.nextUp(): Pair<Video, MediaInfo> =
    episodes.firstOrNull { ResumeStore.progress(it.first.uri) < 0.97f } ?: episodes.first()

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShowCard(show: Show, onClick: () -> Unit, onLongClick: () -> Unit) {
    val (next, info) = remember(show, ResumeStore.version.collectAsStateWithLifecycle().value) { show.nextUp() }
    val watched = show.episodes.count { ResumeStore.progress(it.first.uri) >= 0.97f }
    Column(
        Modifier.width(220.dp).clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(4.dp),
    ) {
        VideoThumbnail(next, ResumeStore.progress(next.uri).coerceAtLeast(0f), isNew = false, image = resumeFrameModel(next))
        Spacer(Modifier.height(6.dp))
        Text(show.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            buildString {
                if (show.seasons > 1) append("${show.seasons} seasons · ")
                append("${show.episodes.size} ep")
                if (watched > 0) append(" · $watched watched")
            },
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        info.episodeLabel?.let {
            Text(
                "Next: $it", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Long-press on a Binge item. */
@Composable
fun BingeItemSheet(video: Video, info: MediaInfo, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var save by remember { mutableStateOf(false) }
    if (save) {
        SaveToHistorySheet(SaveRequest(info.title, info.kind, info.key, info.episodeLabel), onDismiss)
        return
    }
    AppSheet(onDismiss) {
        Column {
            Text(info.title, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(video.title, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            SheetAction(Icons.Rounded.PlayArrow, "Play") { onDismiss(); ctx.openPlayer(video) }
            SheetAction(Icons.Rounded.Bookmark, "Save to watch history") { save = true }
            SheetAction(Icons.Rounded.RemoveCircleOutline, "Not a movie or series — remove from Binge") {
                BingeStore.teach(video, false); onDismiss()
            }
            Text(
                "Binge learns from this: other borderline videos in the same folder are judged more strictly.",
                Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Little pill showing what Binge thinks a video is, for the normal video sheet. */
@Composable
fun BingeBadge(kind: MediaKind, modifier: Modifier = Modifier) {
    val label = when (kind) { MediaKind.MOVIE -> "Movie"; MediaKind.EPISODE -> "Episode"; MediaKind.OTHER -> return }
    Row(
        modifier.background(Brush.horizontalGradient(com.plaayoo.app.ui.theme.AccentGradientColors), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { Text(label, color = com.plaayoo.app.ui.theme.OnAccent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }
}

/** All episodes of one show, by season. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ShowScreen(key: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val shelf by BingeStore.shelf.collectAsStateWithLifecycle()
    val resumeVersion by ResumeStore.version.collectAsStateWithLifecycle()
    val show = shelf.shows.firstOrNull { it.key == key }
    var actions by remember { mutableStateOf<Pair<Video, MediaInfo>?>(null) }
    androidx.compose.material3.Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = {
                    Column {
                        Text(show?.title ?: "Series", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (show != null) Text("${show.episodes.size} episodes", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                    androidx.compose.material3.IconButton(onClick = onBack) {
                        androidx.compose.material3.Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
            )
        },
    ) { padding ->
        if (show == null) { EmptyState("Series not found", "It may have been moved or removed.", Modifier.padding(padding)); return@Scaffold }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
            val next = show.nextUp()
            item(key = "next") {
                Column(
                    Modifier.padding(16.dp).clip(RoundedCornerShape(16.dp))
                        .combinedClickable(onClick = { ctx.openPlayer(next.first) }, onLongClick = { actions = next }),
                ) {
                    VideoThumbnail(next.first, ResumeStore.progress(next.first.uri).coerceAtLeast(0f), isNew = false, image = resumeFrameModel(next.first))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        (if (ResumeStore.hasPlayed(next.first.uri)) "Continue " else "Play ") + (next.second.episodeLabel ?: ""),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            show.episodes.groupBy { it.second.season ?: 1 }.toSortedMap().forEach { (season, eps) ->
                item(key = "s$season") {
                    Text("Season $season", Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                items(eps, key = { it.first.uri.toString() }) { (v, info) ->
                    val progress = remember(resumeVersion) { ResumeStore.progress(v.uri) }
                    Row(
                        Modifier.fillMaxWidth().combinedClickable(onClick = { ctx.openPlayer(v) }, onLongClick = { actions = v to info })
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VideoThumbnail(v, progress.coerceAtLeast(0f), isNew = false, modifier = Modifier.width(132.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(info.episodeLabel ?: "Episode", fontWeight = FontWeight.SemiBold)
                            Text(v.title.substringBeforeLast('.'), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (progress >= 0.97f) "Watched" else formatDuration(v.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (progress >= 0.97f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
    actions?.let { (v, info) -> BingeItemSheet(v, info) { actions = null } }
}
