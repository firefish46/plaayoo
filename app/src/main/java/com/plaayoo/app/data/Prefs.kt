package com.plaayoo.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DecoderPref(val label: String, val description: String) {
    AUTO("Auto", "Hardware (ExoPlayer) first, VLC when a file can't be decoded"),
    HW("HW", "ExoPlayer + hardware decoders only"),
    VLC_HW("VLC HW", "VLC engine with hardware acceleration"),
    VLC_SW("VLC SW", "VLC engine, pure software decoding (plays almost anything)"),
}

enum class FolderSort(val label: String) { NAME("Name"), COUNT("Video count"), DATE("Date"), SIZE("Size") }
enum class VideoSort(val label: String) { NAME("Name"), DATE("Date"), SIZE("Size"), DURATION("Length") }

data class Settings(
    val decoder: DecoderPref = DecoderPref.AUTO,
    val seekStepSec: Int = 10,
    val holdSpeed: Float = 2f,
    val resume: Boolean = true,
    val autoPlayNext: Boolean = true,
    val gridView: Boolean = false,
    val folderSort: FolderSort = FolderSort.NAME,
    val folderSortDesc: Boolean = false,
    val videoSort: VideoSort = VideoSort.NAME,
    val videoSortDesc: Boolean = false,
)

/** Synchronous, tiny settings store: the player reads it on the startup path, so no async I/O. */
object Prefs {
    private lateinit var sp: SharedPreferences
    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()
    val current: Settings get() = _settings.value

    fun init(context: Context) {
        sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        _settings.value = read()
    }

    private inline fun <reified T : Enum<T>> enumOf(key: String, def: T): T =
        sp.getString(key, null)?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: def

    private fun read() = Settings(
        decoder = enumOf("decoder", DecoderPref.AUTO),
        seekStepSec = sp.getInt("seekStep", 10),
        holdSpeed = sp.getFloat("holdSpeed", 2f),
        resume = sp.getBoolean("resume", true),
        autoPlayNext = sp.getBoolean("autoNext", true),
        gridView = sp.getBoolean("grid", false),
        folderSort = enumOf("folderSort", FolderSort.NAME),
        folderSortDesc = sp.getBoolean("folderSortDesc", false),
        videoSort = enumOf("videoSort", VideoSort.NAME),
        videoSortDesc = sp.getBoolean("videoSortDesc", false),
    )

    fun update(block: (Settings) -> Settings) {
        val s = block(_settings.value)
        _settings.value = s
        sp.edit()
            .putString("decoder", s.decoder.name)
            .putInt("seekStep", s.seekStepSec)
            .putFloat("holdSpeed", s.holdSpeed)
            .putBoolean("resume", s.resume)
            .putBoolean("autoNext", s.autoPlayNext)
            .putBoolean("grid", s.gridView)
            .putString("folderSort", s.folderSort.name)
            .putBoolean("folderSortDesc", s.folderSortDesc)
            .putString("videoSort", s.videoSort.name)
            .putBoolean("videoSortDesc", s.videoSortDesc)
            .apply()
    }
}
