package com.plaayoo.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** One title the user has watched and chose to keep. */
data class WatchEntry(
    val id: String,
    val name: String,
    val kind: MediaKind,
    /** Normalised name, used to match new episodes and to merge imports. */
    val key: String,
    val firstWatched: Long,
    val lastWatched: Long,
    /** Episodes seen, as "S01E04". */
    val episodes: List<String> = emptyList(),
    val timesWatched: Int = 1,
) {
    val lastEpisode: String? get() = episodes.maxOrNull()
}

/**
 * The watch history: titles the user saved, with episodes logged as they're watched.
 * Stored as JSON; the same format is used for export and import.
 */
object WatchHistory {
    private const val FORMAT = "plaayoo-watch-history"
    private lateinit var file: File
    private lateinit var askedFile: File
    private val _entries = MutableStateFlow<List<WatchEntry>>(emptyList())
    val entries: StateFlow<List<WatchEntry>> = _entries.asStateFlow()
    /** Keys the user said "not now" to: don't ask about them again. */
    private val declined = HashSet<String>()

    fun init(context: Context) = initIn(context.filesDir)

    internal fun initIn(dir: File) {
        file = File(dir, "watch_history.json")
        askedFile = File(dir, "watch_history_declined.txt")
        declined.clear()
        _entries.value = runCatching { parse(file.readText()) }.getOrDefault(emptyList())
        runCatching { declined += askedFile.readLines().filter { it.isNotBlank() } }
    }

    fun find(key: String): WatchEntry? = _entries.value.firstOrNull { it.key == key }

    fun shouldAsk(key: String): Boolean = key.isNotBlank() && find(key) == null && key !in declined

    fun decline(key: String) {
        declined += key
        runCatching { askedFile.appendText(key + "\n") }
    }

    /** Save a new title, or log another watch / episode of one already saved. */
    fun record(name: String, kind: MediaKind, key: String, episode: String?) {
        val now = System.currentTimeMillis()
        val list = _entries.value.toMutableList()
        val i = list.indexOfFirst { it.key == key }
        if (i >= 0) {
            val e = list[i]
            list[i] = e.copy(
                name = name.ifBlank { e.name },
                lastWatched = now,
                episodes = if (episode != null) (e.episodes + episode).distinct().sorted() else e.episodes,
                timesWatched = if (episode == null) e.timesWatched + 1 else e.timesWatched,
            )
        } else {
            list += WatchEntry(UUID.randomUUID().toString(), name.trim(), kind, key, now, now, listOfNotNull(episode))
        }
        save(list)
    }

    fun rename(id: String, name: String) = save(_entries.value.map { if (it.id == id) it.copy(name = name.trim()) else it })
    fun remove(id: String) = save(_entries.value.filter { it.id != id })

    private fun save(list: List<WatchEntry>) {
        val sorted = list.sortedByDescending { it.lastWatched }
        _entries.value = sorted
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(toJson(sorted))
            tmp.renameTo(file)
        }
    }

    fun exportJson(): String = toJson(_entries.value)

    /** Merges an exported file into the history. Returns how many titles were added or updated. */
    fun importJson(text: String): Int {
        val incoming = parse(text)
        if (incoming.isEmpty()) return 0
        val byKey = _entries.value.associateBy { it.key }.toMutableMap()
        for (e in incoming) {
            val old = byKey[e.key]
            byKey[e.key] = if (old == null) e else old.copy(
                firstWatched = minOf(old.firstWatched, e.firstWatched),
                lastWatched = maxOf(old.lastWatched, e.lastWatched),
                episodes = (old.episodes + e.episodes).distinct().sorted(),
                timesWatched = maxOf(old.timesWatched, e.timesWatched),
            )
        }
        save(byKey.values.toList())
        return incoming.size
    }

    fun toJson(list: List<WatchEntry>): String = JSONObject()
        .put("format", FORMAT)
        .put("version", 1)
        .put("exported", System.currentTimeMillis())
        .put("entries", JSONArray(list.map { e ->
            JSONObject()
                .put("id", e.id).put("name", e.name).put("kind", e.kind.name.lowercase())
                .put("key", e.key).put("first", e.firstWatched).put("last", e.lastWatched)
                .put("episodes", JSONArray(e.episodes)).put("times", e.timesWatched)
        }))
        .toString(2)

    /** Throws [IllegalArgumentException] if the text isn't a plaayoo watch history. */
    fun parse(text: String): List<WatchEntry> {
        val root = runCatching { JSONObject(text) }.getOrNull()
            ?: throw IllegalArgumentException("Not a plaayoo watch history file")
        require(root.optString("format") == FORMAT) { "Not a plaayoo watch history file" }
        val arr = root.optJSONArray("entries") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").trim().ifBlank { return@mapNotNull null }
            val kind = if (o.optString("kind") == "series" || o.optString("kind") == "episode") MediaKind.EPISODE else MediaKind.MOVIE
            val eps = o.optJSONArray("episodes")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            WatchEntry(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = name, kind = kind,
                key = o.optString("key").ifBlank { MediaClassifier.normalizeKey(name) },
                firstWatched = o.optLong("first", System.currentTimeMillis()),
                lastWatched = o.optLong("last", System.currentTimeMillis()),
                episodes = eps, timesWatched = o.optInt("times", 1),
            )
        }
    }
}
