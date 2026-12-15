package com.plaayoo.app.data

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class Library(
    val loaded: Boolean = false,
    val scanning: Boolean = false,
    val videos: List<Video> = emptyList(),
    val folders: List<Folder> = emptyList(),
) {
    val folderById: Map<String, Folder> by lazy { folders.associateBy { it.id } }
    val videoByUri: Map<Uri, Video> by lazy { videos.associateBy { it.uri } }
}

/**
 * Indexes every video on the device with a single MediaStore query (no file walking) and
 * groups them by folder. Re-scans automatically when MediaStore changes.
 */
object MediaRepository {
    private lateinit var appContext: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _library = MutableStateFlow(Library())
    val library: StateFlow<Library> = _library.asStateFlow()
    private var scanJob: Job? = null
    private var observing = false

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            // Debounced: copying a folder of videos fires many change events.
            scan(debounceMs = 800)
        }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun startObserving() {
        if (observing) return
        observing = true
        appContext.contentResolver.registerContentObserver(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer
        )
    }

    /** [userInitiated] shows the pull-to-refresh spinner; background rescans stay silent. */
    fun scan(debounceMs: Long = 0, userInitiated: Boolean = false) {
        scanJob?.cancel()
        scanJob = scope.launch {
            if (debounceMs > 0) delay(debounceMs)
            if (userInitiated) _library.value = _library.value.copy(scanning = true)
            val videos = runCatching { query() }.getOrDefault(emptyList())
            val folders = group(videos)
            _library.value = Library(loaded = true, scanning = false, videos = videos, folders = folders)
        }
    }

    private suspend fun query(): List<Video> = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= 29)
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI

        @Suppress("DEPRECATION")
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.BUCKET_ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DATE_MODIFIED,
        )
        val out = ArrayList<Video>(512)
        appContext.contentResolver.query(collection, projection, null, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            @Suppress("DEPRECATION")
            val iData = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
            val iBucket = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_ID)
            val iBucketName = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val iSize = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val iW = c.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val iH = c.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val iMod = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val path = c.getString(iData) ?: ""
                val name = c.getString(iName) ?: File(path).name
                val parent = File(path).parent ?: ""
                out += Video(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    title = name,
                    path = path,
                    folderId = c.getString(iBucket) ?: parent,
                    folderName = c.getString(iBucketName) ?: File(parent).name.ifEmpty { "Internal storage" },
                    folderPath = parent,
                    durationMs = c.getLong(iDur),
                    size = c.getLong(iSize),
                    width = c.getInt(iW),
                    height = c.getInt(iH),
                    dateAdded = c.getLong(iAdded),
                    dateModified = c.getLong(iMod),
                )
            }
        }
        out
    }

    private fun group(videos: List<Video>): List<Folder> =
        videos.groupBy { it.folderId }.map { (id, list) ->
            val first = list.first()
            Folder(
                id = id,
                name = first.folderName,
                path = first.folderPath,
                videos = list,
                totalSize = list.sumOf { it.size },
                lastModified = list.maxOf { it.dateModified },
            )
        }

    /** Videos in the same folder as [uri], in the user's chosen order. Empty when not indexed. */
    fun siblings(uri: Uri): List<Video> {
        val lib = _library.value
        val v = lib.videoByUri[uri] ?: return emptyList()
        val folder = lib.folderById[v.folderId] ?: return listOf(v)
        return sortVideos(folder.videos, Prefs.current)
    }
}

/** "New" = added in the last 7 days and never opened. */
fun Video.isNew(nowSec: Long = System.currentTimeMillis() / 1000): Boolean =
    nowSec - dateAdded < 7 * 24 * 3600 && !ResumeStore.hasPlayed(uri)

private val naturalOrder = Comparator<String> { a, b -> compareNatural(a, b) }

/** "Episode 2" sorts before "Episode 10". */
fun compareNatural(a: String, b: String): Int {
    var i = 0; var j = 0
    while (i < a.length && j < b.length) {
        val ca = a[i]; val cb = b[j]
        if (ca.isDigit() && cb.isDigit()) {
            var ei = i; while (ei < a.length && a[ei].isDigit()) ei++
            var ej = j; while (ej < b.length && b[ej].isDigit()) ej++
            val na = a.substring(i, ei).trimStart('0'); val nb = b.substring(j, ej).trimStart('0')
            if (na.length != nb.length) return na.length - nb.length
            val cmp = na.compareTo(nb)
            if (cmp != 0) return cmp
            i = ei; j = ej
        } else {
            val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
            if (cmp != 0) return cmp
            i++; j++
        }
    }
    return (a.length - i) - (b.length - j)
}

fun sortVideos(list: List<Video>, s: Settings): List<Video> {
    val sorted = when (s.videoSort) {
        VideoSort.NAME -> list.sortedWith(compareBy(naturalOrder) { it.title })
        VideoSort.DATE -> list.sortedBy { it.dateModified }
        VideoSort.SIZE -> list.sortedBy { it.size }
        VideoSort.DURATION -> list.sortedBy { it.durationMs }
    }
    return if (s.videoSortDesc) sorted.asReversed() else sorted
}

fun sortFolders(list: List<Folder>, s: Settings): List<Folder> {
    val sorted = when (s.folderSort) {
        FolderSort.NAME -> list.sortedWith(compareBy(naturalOrder) { it.name })
        FolderSort.COUNT -> list.sortedBy { it.videos.size }
        FolderSort.DATE -> list.sortedBy { it.lastModified }
        FolderSort.SIZE -> list.sortedBy { it.totalSize }
    }
    return if (s.folderSortDesc) sorted.asReversed() else sorted
}
