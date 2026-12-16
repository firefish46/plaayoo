package com.plaayoo.app.player

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.View
import com.plaayoo.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout

/**
 * Fallback engine: libVLC (libavcodec inside) for everything ExoPlayer can't play —
 * RealMedia, WMV/VC-1, XviD/DivX AVI, MPEG-2/VOB, odd audio and subtitle formats.
 */
class VlcEngine(context: Context, private val hardware: Boolean, subtitleStyle: SubtitleStyle = SubtitleStyle()) : PlayerEngine {
    override val kind = if (hardware) EngineKind.VLC_HW else EngineKind.VLC_SW
    private val _state = MutableStateFlow(EngineState())
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    private val appContext = context.applicationContext
    private val libVlc = LibVLC(
        appContext,
        arrayListOf(
            "--audio-time-stretch",          // keep pitch when playing at 2x
            "--avcodec-skiploopfilter=1",    // cheaper software decoding of H.264 on phones
            "--avcodec-skip-frame=0",
            "--avcodec-skip-idct=0",
            "--avcodec-threads=0",
            "--subsdec-encoding=",
            "--no-stats",
        ).apply {
            // Subtitle look (libVLC reads these once, at creation). Smaller rel-fontsize = bigger text.
            add("--freetype-rel-fontsize=${(16f / subtitleStyle.sizeScale).toInt().coerceIn(6, 24)}")
            add("--freetype-color=${subtitleStyle.color and 0xFFFFFF}")
            if (subtitleStyle.background) {
                add("--freetype-background-opacity=180"); add("--freetype-background-color=0")
                add("--freetype-outline-thickness=0")
            } else add("--freetype-outline-thickness=4")
            if (BuildConfig.DEBUG) add("-vv")
        },
    )
    private val mp = MediaPlayer(libVlc)
    private var layout: VLCVideoLayout? = null
    private var attached = false
    private var pendingLoad: (() -> Unit)? = null
    private var pfd: ParcelFileDescriptor? = null
    private var lastTime = 0L
    private var released = false

    init {
        mp.setEventListener { e ->
            if (released) return@setEventListener
            when (e.type) {
                MediaPlayer.Event.Playing, MediaPlayer.Event.Paused, MediaPlayer.Event.TimeChanged,
                MediaPlayer.Event.LengthChanged, MediaPlayer.Event.Vout, MediaPlayer.Event.ESAdded -> markStarted()
            }
            when (e.type) {
                MediaPlayer.Event.Playing -> _state.update { it.copy(isPlaying = true, playWhenReady = true, buffering = false, ended = false) }
                MediaPlayer.Event.Paused -> _state.update { it.copy(isPlaying = false, playWhenReady = false) }
                MediaPlayer.Event.Stopped -> _state.update { it.copy(isPlaying = false) }
                MediaPlayer.Event.EndReached -> _state.update { it.copy(isPlaying = false, ended = true) }
                MediaPlayer.Event.Buffering -> _state.update { it.copy(buffering = e.buffering < 100f) }
                MediaPlayer.Event.TimeChanged -> {
                    lastTime = e.timeChanged
                    if (_state.value.buffering) _state.update { it.copy(buffering = false) }
                }
                MediaPlayer.Event.LengthChanged -> _state.update { it.copy(durationMs = e.lengthChanged) }
                MediaPlayer.Event.Vout -> updateVideoSize()
                MediaPlayer.Event.ESAdded, MediaPlayer.Event.ESDeleted, MediaPlayer.Event.ESSelected -> {
                    publishTracks(); updateVideoSize()
                }
                MediaPlayer.Event.EncounteredError -> _state.update { it.copy(failure = "VLC could not play this file") }
            }
        }
    }

    private fun updateVideoSize() {
        val t: IMedia.VideoTrack = mp.currentVideoTrack ?: return
        if (t.width <= 0 || t.height <= 0) return
        val sar = if (t.sarNum > 0 && t.sarDen > 0) t.sarNum.toFloat() / t.sarDen else 1f
        _state.update { it.copy(videoWidth = (t.width * sar).toInt(), videoHeight = t.height) }
    }

    /** VLC names tracks like "Track 2 - [Hindi]". */
    private fun bracketLanguage(name: String?): String? =
        name?.substringAfterLast('[', "")?.substringBefore(']')?.trim()?.ifEmpty { null }

    private fun publishTracks() {
        val audioSel = mp.audioTrack
        val audio = mp.audioTracks.orEmpty().filter { it.id >= 0 }
            .map { TrackInfo(it.id.toString(), it.name ?: "Track ${it.id}", it.id == audioSel, bracketLanguage(it.name)) }
        val spuSel = mp.spuTrack
        val subs = mp.spuTracks.orEmpty().filter { it.id >= 0 }
            .map { TrackInfo(it.id.toString(), it.name ?: "Subtitle ${it.id}", it.id == spuSel, bracketLanguage(it.name)) }
        _state.update {
            it.copy(
                audioTracks = audio, subtitleTracks = subs, subtitlesOff = spuSel < 0,
                durationMs = mp.length.takeIf { l -> l > 0 } ?: it.durationMs,
            )
        }
    }

    private var videoWanted = true
    private var hasMedia = false

    override fun setVideoEnabled(enabled: Boolean) {
        videoWanted = enabled
        // VLC needs a surface before video is turned back on; otherwise wait for the view.
        if (hasMedia && (!enabled || attached)) mp.setVideoTrackEnabled(enabled)
    }

    override fun createView(context: Context): View = VLCVideoLayout(context).also { l ->
        layout = l
        l.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (released || attached) return
                if (layout !== l) return
                mp.attachViews(l, null, /* subtitles = */ true, /* textureView = */ false)
                attached = true
                if (pendingLoad != null) {
                    pendingLoad?.invoke()
                    pendingLoad = null
                } else if (hasMedia && videoWanted) {
                    mp.setVideoTrackEnabled(true)
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                if (attached && !released && layout === l) {
                    // Screen closed while audio keeps playing: drop video before the surface goes.
                    if (hasMedia) mp.setVideoTrackEnabled(false)
                    mp.detachViews()
                    attached = false
                }
            }
        })
    }

    override fun load(uri: Uri, startMs: Long, playWhenReady: Boolean) {
        val action = {
            _state.value = EngineState(speed = _state.value.speed)
            pfd?.close(); pfd = null
            val media = when (uri.scheme) {
                "content" -> {
                    val fd = appContext.contentResolver.openFileDescriptor(uri, "r")
                    pfd = fd
                    if (fd != null) Media(libVlc, fd.fileDescriptor) else Media(libVlc, uri)
                }
                "file" -> Media(libVlc, uri.path ?: uri.toString())
                else -> Media(libVlc, uri).also { it.addOption(":network-caching=1500") }
            }
            media.setHWDecoderEnabled(hardware, false)
            com.plaayoo.app.data.TrackMemory.preferredAudioLanguage
                ?.takeIf { it.length in 2..3 }
                ?.let { media.addOption(":audio-language=$it") }
            if (startMs > 0) media.addOption(":start-time=${startMs / 1000.0}")
            if (!playWhenReady) media.addOption(":start-paused")
            // Next/previous from the notification while in the background: audio only.
            if (!attached && !videoWanted) media.addOption(":no-video")
            mp.media = media
            media.release()
            hasMedia = true
            started = false
            handler.removeCallbacks(startWatchdog)
            handler.postDelayed(startWatchdog, 10_000)
            lastTime = startMs
            mp.play()
            if (_state.value.speed != 1f) mp.rate = _state.value.speed
        }
        if (attached || !videoWanted) action() else pendingLoad = action
    }

    override fun play() {
        if (_state.value.ended) {
            mp.stop(); mp.play(); mp.setTime(0, false)
            _state.update { it.copy(ended = false) }
        } else mp.play()
        _state.update { it.copy(playWhenReady = true) }
    }

    override fun pause() {
        mp.pause()
        _state.update { it.copy(playWhenReady = false) }
    }

    override fun currentPosition(): Long = mp.time.takeIf { it >= 0 } ?: lastTime
    override fun bufferedPosition(): Long = _state.value.durationMs

    override fun seekTo(ms: Long, exact: Boolean) {
        val d = _state.value.durationMs
        val target = if (d > 0) ms.coerceIn(0, d) else ms.coerceAtLeast(0)
        lastTime = target
        if (_state.value.ended) {
            mp.stop(); mp.play()
            _state.update { it.copy(ended = false) }
        }
        mp.setTime(target, !exact)
    }

    override fun setScrubbing(enabled: Boolean) {}

    private var vlcEqualizer: MediaPlayer.Equalizer? = null

    override fun setVolumeBoost(gain: Float) {
        mp.volume = (100 * gain).toInt().coerceIn(0, 200)
    }

    override fun setEqualizer(eq: EqSettings) {
        if (!eq.enabled) { mp.setEqualizer(null); return }
        val e = vlcEqualizer ?: MediaPlayer.Equalizer.create().also { vlcEqualizer = it }
        for (i in 0 until MediaPlayer.Equalizer.getBandCount()) {
            e.setAmp(i, eqGainAt(eq.gains, MediaPlayer.Equalizer.getBandFrequency(i)).coerceIn(-20f, 20f))
        }
        // Leave headroom when boosting so loud passages don't clip.
        e.setPreAmp(-(eq.gains.maxOrNull() ?: 0f).coerceAtLeast(0f) * 0.6f)
        mp.setEqualizer(e)
    }

    override fun setSubtitleStyle(style: SubtitleStyle): Boolean = false

    override fun setSubtitleDelay(ms: Long) {
        mp.setSpuDelay(ms * 1000)
    }

    override fun setSpeed(speed: Float) {
        mp.rate = speed
        _state.update { it.copy(speed = speed) }
    }

    override fun setScaleMode(mode: ScaleMode) {
        mp.videoScale = when (mode) {
            ScaleMode.FIT -> MediaPlayer.ScaleType.SURFACE_BEST_FIT
            ScaleMode.CROP -> MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
            ScaleMode.STRETCH -> MediaPlayer.ScaleType.SURFACE_FILL
        }
    }

    override fun selectAudio(id: String) {
        id.toIntOrNull()?.let { mp.setAudioTrack(it) }
        publishTracks()
    }

    override fun selectSubtitle(id: String?) {
        mp.setSpuTrack(id?.toIntOrNull() ?: -1)
        publishTracks()
    }

    override fun addExternalSubtitle(uri: Uri) {
        mp.addSlave(IMedia.Slave.Type.Subtitle, uri, true)
    }

    override fun release() {
        if (released) return
        released = true
        handler.removeCallbacks(startWatchdog)
        mp.setEventListener(null)
        if (attached) mp.detachViews()
        val fd = pfd
        pfd = null
        // stop()/release() wait for VLC's decoder threads. On some phones a hung hardware
        // decoder never returns, so this must not run on the main thread (it froze the app).
        RELEASER.execute {
            runCatching { mp.stop() }
            runCatching { mp.release() }
            runCatching { libVlc.release() }
            runCatching { fd?.close() }
        }
    }

    // ---- start-up watchdog ------------------------------------------------------------
    // Some devices' hardware decoders hang VLC before it ever starts. If nothing happens
    // within a few seconds, report a failure so the controller moves to the next decoder.
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile private var started = false
    private val startWatchdog = Runnable {
        if (!started && !released) _state.update { it.copy(failure = "VLC didn't respond") }
    }

    private fun markStarted() {
        if (!started) { started = true; handler.removeCallbacks(startWatchdog) }
    }

    companion object {
        private val RELEASER = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "vlc-release").apply { isDaemon = true }
        }
    }
}
