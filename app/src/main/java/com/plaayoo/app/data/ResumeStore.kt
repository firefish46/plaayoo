package com.plaayoo.app.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Watch progress for each video, keyed by uri. Values are "position:duration". */
object ResumeStore {
    private lateinit var sp: SharedPreferences
    private val _version = MutableStateFlow(0)
    /** Bumps whenever progress changes, so lists can redraw their progress bars. */
    val version: StateFlow<Int> = _version.asStateFlow()

    fun init(context: Context) {
        sp = context.getSharedPreferences("resume", Context.MODE_PRIVATE)
    }

    private fun key(uri: Uri) = uri.toString()

    /** Saved position, or 0 if none or the video was finished. */
    fun position(uri: Uri): Long = parse(sp.getString(key(uri), null))?.first ?: 0L

    /** 0..1 watch progress; -1 if never played. */
    fun progress(uri: Uri): Float {
        val (pos, dur) = parse(sp.getString(key(uri), null)) ?: return -1f
        if (dur <= 0) return 0f
        return (pos.toFloat() / dur).coerceIn(0f, 1f)
    }

    fun hasPlayed(uri: Uri): Boolean = sp.contains(key(uri))

    fun save(uri: Uri, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0) return
        // Within the last 3% (or 5 s): treat as finished and start from the beginning next time.
        val finished = positionMs >= durationMs - maxOf(5_000L, durationMs / 33)
        val pos = if (finished) durationMs else positionMs.coerceAtLeast(0)
        val recent = (listOf(uri.toString()) + recentRaw().filter { it != uri.toString() }).take(20)
        sp.edit()
            .putString(key(uri), "$pos:$durationMs")
            .putString("__last", uri.toString())
            .putString("__recent", recent.joinToString("\n"))
            .apply()
        _version.value++
    }

    fun resumePosition(uri: Uri): Long {
        val (pos, dur) = parse(sp.getString(key(uri), null)) ?: return 0L
        return if (pos >= dur || pos < 3_000) 0L else pos
    }

    private fun recentRaw(): List<String> = sp.getString("__recent", null)?.split('\n')?.filter { it.isNotBlank() }
        ?: listOfNotNull(sp.getString("__last", null))

    /** Most recently played first. */
    fun recent(): List<Uri> = recentRaw().map(Uri::parse)

    fun forget(uri: Uri) {
        runCatching { ResumeFrames.forget(uri) }
        sp.edit().remove(key(uri)).putString("__recent", recentRaw().filter { it != uri.toString() }.joinToString("\n")).apply()
        _version.value++
    }

    fun lastPlayed(): Uri? = sp.getString("__last", null)?.let(Uri::parse)

    private fun parse(v: String?): Pair<Long, Long>? {
        if (v == null) return null
        val i = v.indexOf(':')
        if (i < 0) return null
        return (v.substring(0, i).toLongOrNull() ?: return null) to (v.substring(i + 1).toLongOrNull() ?: 0L)
    }
}
