package com.plaayoo.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.plaayoo.app.data.ResumeStore
import com.plaayoo.app.data.Video
import com.plaayoo.app.data.formatDuration
import com.plaayoo.app.ui.theme.AppSheet
import com.plaayoo.app.ui.theme.PlayfulIcon
import com.plaayoo.app.ui.theme.PlayfulIconCanvas

/** "Continue watching": up to 5 recently played videos as sliding cards. */
@Composable
fun RecentlyPlayed(videos: List<Video>, modifier: Modifier = Modifier, titleOf: (Video) -> String = { it.title.substringBeforeLast('.') }) {
    val ctx = LocalContext.current
    Column(modifier.padding(top = 10.dp, bottom = 4.dp)) {
        Text(
            "Continue watching", Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(videos, key = { it.id }) { v ->
                val progress = ResumeStore.progress(v.uri).coerceAtLeast(0f)
                Column(
                    Modifier.width(196.dp).clip(RoundedCornerShape(12.dp))
                        .clickable { ctx.openPlayer(v) }.padding(4.dp),
                ) {
                    VideoThumbnail(v, progress, isNew = false, image = resumeFrameModel(v))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        titleOf(v), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    )
                    val left = (v.durationMs * (1f - progress)).toLong()
                    Text(
                        if (progress >= 0.99f) "Watched" else "${formatDuration(left)} left",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** How to use plaayoo, in one scrollable sheet. */
@Composable
fun HelpSheet(onDismiss: () -> Unit) {
    AppSheet(onDismiss) {
        Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            PlayfulIconCanvas(PlayfulIcon.HELP, MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.primary, 1f, 28.dp)
            Spacer(Modifier.width(10.dp))
            Text("How to use plaayoo", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        HelpSection(
            "Library",
            "Tap a folder to see its videos" to "NEW marks videos added this week that you haven't opened",
            "Long-press a video" to "Play with VLC, share, rename, delete or see details",
            "Long-press a folder" to "Hide it (show it again in Settings)",
            "Pull down" to "Rescan for new videos",
        )
        HelpSection(
            "Player gestures",
            "Double-tap left / right" to "Seek back / forward — keep tapping to go further",
            "Double-tap the middle" to "Play / pause",
            "Press and hold" to "Play at 2× while you hold (speed in Settings)",
            "Swipe left or right" to "Scrub through the video",
            "Swipe up / down on the left" to "Brightness",
            "Swipe up / down on the right" to "Volume — past 100 % it boosts up to 200 %",
            "Pinch" to "Zoom in or out",
        )
        HelpSection(
            "Player buttons",
            "HW" to "Switch decoder: ExoPlayer (hardware) or VLC, if a video won't play right",
            "Subtitles" to "Pick a track, load a file, download online, change size, colour and delay",
            "⋮ More" to "Background play, volume boost, equalizer, A-B repeat, sleep timer",
            "Lock" to "Ignore touches — tap the screen, then slide the lock to unlock",
            "Rotate" to "Cycles fit video → auto-rotate → landscape → portrait",
            "Fit / crop" to "Cycles fit, crop and stretch — remembered",
        )
        HelpSection(
            "Binge",
            "Binge button" to "Shows only your movies and series, with episodes grouped into shows",
            "How it decides" to "File names (S01E02, year, 1080p WEB-DL…), length, shape and folder — camera, WhatsApp and screen recordings are left out",
            "Wrong guess?" to "Long-press a video → Add to / Remove from Binge. It learns which folders hold films",
            "History" to "Near the end of a movie or episode, plaayoo offers to save it under a name you choose. Export / import the list from the History screen",
        )
        HelpSection(
            "Good to know",
            "Resume" to "Videos continue where you stopped; recent ones are under Continue watching",
            "Background play" to "With it on, audio keeps going when you lock the screen; Back still stops",
            "Online subtitles" to "Needs a free OpenSubtitles API key (Settings → Online subtitles)",
            "Network streams" to "Experimental: Settings → Experimental",
            "Folder icons" to "Pick plaayoo, outline or classic in Settings → Appearance",
            "Share to plaayoo" to "Share a video from any app (gallery, Telegram, files) and pick plaayoo to play it",
        )
        DeveloperCredit()
    }
}

@Composable
private fun HelpSection(title: String, vararg rows: Pair<String, String>) {
    Text(
        title, Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
    )
    rows.forEach { (what, how) ->
        Column(Modifier.padding(horizontal = 24.dp, vertical = 5.dp)) {
            Text(what, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(how, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The exact frame where you stopped, if one was saved; otherwise null (normal thumbnail). */
@Composable
fun resumeFrameModel(v: Video): Any? {
    val ctx = LocalContext.current
    val version by com.plaayoo.app.data.ResumeFrames.version.collectAsStateWithLifecycle()
    return androidx.compose.runtime.remember(v.uri, version) {
        com.plaayoo.app.data.ResumeFrames.frame(v.uri)?.let { (file, pos) ->
            coil3.request.ImageRequest.Builder(ctx).data(file)
                .memoryCacheKey("resume:${v.uri}:$pos")
                .diskCachePolicy(coil3.request.CachePolicy.DISABLED)
                .build()
        }
    }
}
