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

/** Player rotation, cycled by the rotate button. */
enum class RotationMode(val label: String) {
    VIDEO("Rotation: fit video"), AUTO("Auto-rotate"), LANDSCAPE("Landscape"), PORTRAIT("Portrait"),
}

enum class FolderIconStyle(val label: String) { PLAAYOO("plaayoo"), OUTLINE("Outline"), CLASSIC("Classic") }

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
    val backgroundPlay: Boolean = false,
    val equalizer: com.plaayoo.app.player.EqSettings = com.plaayoo.app.player.EqSettings(),
    val subtitleStyle: com.plaayoo.app.player.SubtitleStyle = com.plaayoo.app.player.SubtitleStyle(),
    val hiddenFolders: Set<String> = emptySet(),
    val glassTheme: Boolean = false,
    val rotation: RotationMode = RotationMode.VIDEO,
    /** OpenSubtitles.com API key (free, from the user's own account). */
    val osApiKey: String = "",
    val osUser: String = "",
    val osPassword: String = "",
    /** OpenSubtitles language codes to search, e.g. "en", "bn". */
    val subLanguages: Set<String> = defaultSubLanguages(),
    /** Last fit/crop/stretch choice (name of player.ScaleMode). */
    val scaleMode: String = "FIT",
    val folderIcon: FolderIconStyle = FolderIconStyle.PLAAYOO,
    val askHistory: Boolean = true,
)

fun defaultSubLanguages(): Set<String> =
    linkedSetOf(java.util.Locale.getDefault().language.ifBlank { "en" }, "en")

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
        backgroundPlay = sp.getBoolean("bgPlay", false),
        equalizer = com.plaayoo.app.player.EqSettings(
            enabled = sp.getBoolean("eqOn", false),
            preset = sp.getString("eqPreset", "Flat") ?: "Flat",
            gains = sp.getString("eqGains", null)?.split(',')?.mapNotNull { it.toFloatOrNull() }
                ?.takeIf { it.size == com.plaayoo.app.player.EQ_BANDS_HZ.size }
                ?: List(com.plaayoo.app.player.EQ_BANDS_HZ.size) { 0f },
        ),
        subtitleStyle = com.plaayoo.app.player.SubtitleStyle(
            sizeScale = sp.getFloat("subSize", 1f),
            color = sp.getInt("subColor", 0xFFFFFFFF.toInt()),
            background = sp.getBoolean("subBg", false),
        ),
        hiddenFolders = sp.getStringSet("hidden", emptySet())?.toSet() ?: emptySet(),
        glassTheme = sp.getBoolean("glass", false),
        rotation = enumOf("rotation", RotationMode.VIDEO),
        osApiKey = sp.getString("osKey", "") ?: "",
        osUser = sp.getString("osUser", "") ?: "",
        osPassword = sp.getString("osPass", "") ?: "",
        scaleMode = sp.getString("scale", "FIT") ?: "FIT",
        folderIcon = enumOf("folderIcon", FolderIconStyle.PLAAYOO),
        askHistory = sp.getBoolean("askHistory", true),
        subLanguages = sp.getStringSet("subLangs", null)?.toSet()?.takeIf { it.isNotEmpty() } ?: defaultSubLanguages(),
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
            .putBoolean("bgPlay", s.backgroundPlay)
            .putBoolean("eqOn", s.equalizer.enabled)
            .putString("eqPreset", s.equalizer.preset)
            .putString("eqGains", s.equalizer.gains.joinToString(","))
            .putFloat("subSize", s.subtitleStyle.sizeScale)
            .putInt("subColor", s.subtitleStyle.color)
            .putBoolean("subBg", s.subtitleStyle.background)
            .putStringSet("hidden", s.hiddenFolders)
            .putBoolean("glass", s.glassTheme)
            .putString("rotation", s.rotation.name)
            .putString("osKey", s.osApiKey.trim())
            .putString("osUser", s.osUser.trim())
            .putString("osPass", s.osPassword)
            .putStringSet("subLangs", s.subLanguages)
            .putString("scale", s.scaleMode)
            .putString("folderIcon", s.folderIcon.name)
            .putBoolean("askHistory", s.askHistory)
            .apply()
    }
}
