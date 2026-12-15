package com.plaayoo.app.data

import android.net.Uri
import androidx.compose.runtime.Immutable

@Immutable
data class Video(
    val id: Long,
    val uri: Uri,
    val title: String,
    val path: String,
    val folderId: String,
    val folderName: String,
    val folderPath: String,
    val durationMs: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    val dateAdded: Long,      // seconds
    val dateModified: Long,   // seconds
) {
    val resolutionLabel: String get() = resolutionLabel(width, height)
    val extension: String get() = extensionOf(title)
}

fun resolutionLabel(width: Int, height: Int): String {
    val h = minOf(width, height)
    return when {
        h <= 0 -> ""
        h >= 2100 -> "4K"
        h >= 1400 -> "1440p"
        h >= 1000 -> "1080p"
        h >= 700 -> "720p"
        h >= 470 -> "480p"
        else -> "${h}p"
    }
}

fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase()

@Immutable
data class Folder(
    val id: String,
    val name: String,
    val path: String,
    val videos: List<Video>,
    val totalSize: Long,
    val lastModified: Long,
)

/** Thumbnail request model handled by [VideoThumbFetcher]. */
@Immutable
data class VideoThumb(val id: Long, val uri: Uri, val dateModified: Long)

fun Video.thumb() = VideoThumb(id, uri, dateModified)
