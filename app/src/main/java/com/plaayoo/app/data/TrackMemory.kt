package com.plaayoo.app.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONObject

/**
 * Remembers which audio and subtitle track the user picked for each video, so reopening a
 * video (or switching between ExoPlayer and VLC) keeps the same track. Choices are stored
 * engine-independently: label, language and position in the list.
 */
object TrackMemory {
    data class Choice(val ordinal: Int, val language: String?, val label: String, val external: Boolean = false)
    data class Saved(val audio: Choice?, val subtitle: Choice?, val subtitlesOff: Boolean)

    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        sp = context.getSharedPreferences("tracks", Context.MODE_PRIVATE)
    }

    /** Language of the last audio track the user picked; new videos prefer it. */
    var preferredAudioLanguage: String?
        get() = sp.getString("__audioLang", null)
        set(v) { sp.edit().putString("__audioLang", v).apply() }

    fun get(uri: Uri): Saved? {
        val raw = sp.getString(uri.toString(), null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            Saved(
                audio = o.optJSONObject("a")?.toChoice(),
                subtitle = o.optJSONObject("s")?.toChoice(),
                subtitlesOff = o.optBoolean("off", false),
            )
        }.getOrNull()
    }

    fun saveAudio(uri: Uri, choice: Choice) = update(uri) { it.put("a", choice.toJson()) }

    fun saveSubtitle(uri: Uri, choice: Choice?) = update(uri) {
        if (choice == null) { it.remove("s"); it.put("off", true) }
        else { it.put("s", choice.toJson()); it.put("off", false) }
    }

    fun forget(uri: Uri) = sp.edit().remove(uri.toString()).remove("ext:$uri").remove("delay:$uri").apply()

    /** Subtitle files the user added to a video (picked or downloaded), re-attached on reopen. */
    fun externalSubtitles(uri: Uri): List<Uri> =
        sp.getStringSet("ext:$uri", emptySet()).orEmpty().map(Uri::parse)

    fun addExternalSubtitle(uri: Uri, subtitle: Uri) {
        val set = sp.getStringSet("ext:$uri", emptySet()).orEmpty() + subtitle.toString()
        sp.edit().putStringSet("ext:$uri", set).apply()
    }

    private fun update(uri: Uri, block: (JSONObject) -> Unit) {
        val o = sp.getString(uri.toString(), null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
        block(o)
        sp.edit().putString(uri.toString(), o.toString()).apply()
    }

    private fun Choice.toJson() = JSONObject().put("i", ordinal).put("l", language ?: "").put("n", label).put("x", external)
    private fun JSONObject.toChoice() = Choice(optInt("i", 0), optString("l").ifEmpty { null }, optString("n"), optBoolean("x", false))

    /** Subtitle delay chosen for this video, in ms. */
    fun subtitleDelay(uri: Uri): Long = sp.getLong("delay:$uri", 0L)

    fun saveSubtitleDelay(uri: Uri, ms: Long) {
        if (ms == 0L) sp.edit().remove("delay:$uri").apply() else sp.edit().putLong("delay:$uri", ms).apply()
    }
}

/**
 * Finds the track that best matches a saved choice: same label, then same language
 * (when only one track has it), then the same position in the list.
 */
fun <T> matchTrack(tracks: List<T>, saved: TrackMemory.Choice, label: (T) -> String, language: (T) -> String?): T? {
    tracks.firstOrNull { label(it) == saved.label }?.let { return it }
    saved.language?.let { lang ->
        val sameLang = tracks.filter { language(it).equals(lang, ignoreCase = true) }
        if (sameLang.size == 1) return sameLang.first()
    }
    return tracks.getOrNull(saved.ordinal)
}
