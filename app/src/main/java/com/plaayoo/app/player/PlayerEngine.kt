package com.plaayoo.app.player

import android.content.Context
import android.net.Uri
import android.view.View
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.StateFlow

enum class EngineKind(val label: String) { EXO("HW"), VLC_HW("VLC HW"), VLC_SW("VLC SW") }

enum class ScaleMode(val label: String) { FIT("Fit to screen"), CROP("Crop / fill"), STRETCH("Stretch") }

@Immutable
data class TrackInfo(val id: String, val label: String, val selected: Boolean, val language: String? = null)

@Immutable
data class EngineState(
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = true,
    val buffering: Boolean = true,
    val ended: Boolean = false,
    val durationMs: Long = 0,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val audioTracks: List<TrackInfo> = emptyList(),
    val subtitleTracks: List<TrackInfo> = emptyList(),
    val subtitlesOff: Boolean = false,
    val speed: Float = 1f,
    /** Set when this engine cannot play the file; the host decides whether to fall back. */
    val failure: String? = null,
)

/**
 * One playback backend. The UI only talks to this interface, so ExoPlayer and libVLC are
 * interchangeable at runtime (automatic fallback, or the user's HW/SW switch).
 */
interface PlayerEngine {
    val kind: EngineKind
    val state: StateFlow<EngineState>

    /** The view that shows video (and subtitles). Created once per engine. */
    fun createView(context: Context): View

    fun load(uri: Uri, startMs: Long, playWhenReady: Boolean)
    fun play()
    fun pause()
    fun currentPosition(): Long
    fun bufferedPosition(): Long

    /** [exact] = false is a fast keyframe seek, used while scrubbing. */
    fun seekTo(ms: Long, exact: Boolean = true)
    /** Optimise for many seeks in a row (dragging the seek bar or swiping). */
    fun setScrubbing(enabled: Boolean)
    fun setSpeed(speed: Float)
    fun setScaleMode(mode: ScaleMode)

    fun selectAudio(id: String)
    fun selectSubtitle(id: String?)
    fun addExternalSubtitle(uri: Uri)

    /** Off while playing in the background: audio continues, nothing is decoded for the screen. */
    fun setVideoEnabled(enabled: Boolean)

    /** 1.0 = normal volume, up to 2.0 = 200 %. */
    fun setVolumeBoost(gain: Float)
    fun setEqualizer(eq: EqSettings)
    /** Returns false when the engine must be restarted to apply it (VLC). */
    fun setSubtitleStyle(style: SubtitleStyle): Boolean
    /** Positive = subtitles later. */
    fun setSubtitleDelay(ms: Long)

    fun release()
}

/** Containers ExoPlayer does not parse: go straight to VLC in Auto mode. */
val VLC_ONLY_EXTENSIONS = setOf(
    "rm", "rmvb", "wmv", "asf", "wma", "vob", "divx", "xvid", "ogm", "m2v", "mpg", "mpeg",
    "dat", "f4v", "3g2", "dv", "nut", "ivf", "mxf", "vro", "evo",
)
