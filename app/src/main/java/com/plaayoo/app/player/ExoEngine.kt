package com.plaayoo.app.player

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Primary engine: Media3 ExoPlayer on hardware MediaCodec decoders, drawing to a SurfaceView.
 * The Jellyfin FFmpeg extension adds the audio codecs phones lack (AC3, E-AC3, DTS, TrueHD, …).
 */
private const val LATE_DROP_THRESHOLD_US = 200_000L
private const val STALL_NANOS = 2_000_000_000L
private const val RESYNC_GAP_NANOS = 6_000_000_000L

@OptIn(UnstableApi::class)
class ExoEngine(context: Context) : PlayerEngine {
    override val kind = EngineKind.EXO
    private val _state = MutableStateFlow(EngineState())
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    private val appContext = context.applicationContext
    private var currentUri: Uri? = null
    private val externalSubs = mutableListOf<MediaItem.SubtitleConfiguration>()
    private var view: PlayerView? = null

    private val subtitleDelay = SubtitleDelay()
    private val audioSessionId: Int =
        (appContext.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager).generateAudioSessionId()
    private val effects = ExoAudioEffects(audioSessionId)
    private var subtitleStyle = SubtitleStyle()

    val player: ExoPlayer = run {
        val renderers = object : DefaultRenderersFactory(appContext) {
            override fun buildTextRenderers(
                context: Context,
                output: androidx.media3.exoplayer.text.TextOutput,
                outputLooper: android.os.Looper,
                extensionRendererMode: Int,
                out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>,
            ) {
                val built = java.util.ArrayList<androidx.media3.exoplayer.Renderer>()
                super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, built)
                built.forEach { out += SubtitleOffsetRenderer(it, subtitleDelay) }
            }
        }
            // Device decoders first, FFmpeg for anything they can't handle.
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
            // At 2x a heavy HEVC/H.264 file can outrun the hardware decoder. Let it skip
            // late non-reference frames so video keeps up with audio instead of freezing.
            .experimentalSetLateThresholdToDropDecoderInputUs(LATE_DROP_THRESHOLD_US)
        val extractors = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS)
            .experimentalSetCodecsToParseWithinGopSampleDependencies(C.VIDEO_CODEC_FLAG_H264 or C.VIDEO_CODEC_FLAG_H265)
        // Local files: start almost instantly, keep a modest buffer.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 40_000, 400, 1_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        ExoPlayer.Builder(appContext, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(appContext, extractors))
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
            .also { it.setAudioSessionId(audioSessionId) }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) lastFrameNanos = System.nanoTime()
        }

        override fun onEvents(player: Player, events: Player.Events) {
            _state.update {
                it.copy(
                    isPlaying = player.isPlaying,
                    playWhenReady = player.playWhenReady,
                    buffering = player.playbackState == Player.STATE_BUFFERING,
                    ended = player.playbackState == Player.STATE_ENDED,
                    durationMs = player.duration.takeIf { d -> d != C.TIME_UNSET } ?: it.durationMs,
                    speed = player.playbackParameters.speed,
                )
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                val w = (videoSize.width * videoSize.pixelWidthHeightRatio).toInt()
                _state.update { it.copy(videoWidth = w, videoHeight = videoSize.height) }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            publishTracks(tracks)
            // ExoPlayer silently skips tracks it can't decode (black screen or no sound).
            // Report that as a failure so the host can reopen the file in VLC.
            val unsupported = listOf(C.TRACK_TYPE_VIDEO to "video", C.TRACK_TYPE_AUDIO to "audio")
                .firstOrNull { (type, _) ->
                    val groups = tracks.groups.filter { g -> g.type == type }
                    groups.isNotEmpty() && groups.none { g -> g.isSupported }
                }
            if (unsupported != null) {
                _state.update { it.copy(failure = "Unsupported ${unsupported.second} codec") }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update { it.copy(failure = error.errorCodeName) }
        }
    }

    // ---- video stall watchdog -----------------------------------------------------------
    // If audio keeps playing but no video frame has been shown for a while (decoder fell
    // behind after a seek or at high speed), re-sync with a seek to the current position.
    @Volatile private var lastFrameNanos = System.nanoTime()
    private var lastResyncNanos = 0L
    private var scrubbing = false
    private var videoOutputEnabled = true
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val watchdog = object : Runnable {
        override fun run() {
            checkVideoStall()
            mainHandler.postDelayed(this, 1_000)
        }
    }

    private fun hasVideo(): Boolean =
        player.currentTracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }

    private fun checkVideoStall() {
        val now = System.nanoTime()
        if (!player.isPlaying || scrubbing || !videoOutputEnabled || view == null) return
        if (player.playbackState != Player.STATE_READY || !hasVideo()) return
        if (now - lastFrameNanos < STALL_NANOS || now - lastResyncNanos < RESYNC_GAP_NANOS) return
        lastResyncNanos = now
        lastFrameNanos = now
        player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        player.seekTo(player.currentPosition)
        player.setSeekParameters(SeekParameters.EXACT)
    }

    init {
        player.addListener(listener)
        player.setVideoFrameMetadataListener { _, _, _, _ -> lastFrameNanos = System.nanoTime() }
        mainHandler.postDelayed(watchdog, 1_000)
    }

    private fun publishTracks(tracks: Tracks) {
        val audio = mutableListOf<TrackInfo>()
        val subs = mutableListOf<TrackInfo>()
        tracks.groups.forEachIndexed { gi, group ->
            for (ti in 0 until group.length) {
                if (!group.isTrackSupported(ti)) continue
                val f = group.getTrackFormat(ti)
                val id = "$gi:$ti"
                when (group.type) {
                    C.TRACK_TYPE_AUDIO -> {
                        val parts = listOfNotNull(
                            f.label,
                            f.language?.let { java.util.Locale.forLanguageTag(it).displayLanguage.ifBlank { it } },
                            codecName(f.sampleMimeType),
                            f.channelCount.takeIf { it > 0 }?.let { ch -> if (ch == 6) "5.1" else if (ch == 8) "7.1" else "${ch}ch" },
                        ).distinct()
                        audio += TrackInfo(id, parts.joinToString(" · ").ifBlank { "Track ${audio.size + 1}" }, group.isTrackSelected(ti), f.language)
                    }
                    C.TRACK_TYPE_TEXT -> {
                        val parts = listOfNotNull(
                            f.label,
                            f.language?.let { java.util.Locale.forLanguageTag(it).displayLanguage.ifBlank { it } },
                        ).distinct()
                        subs += TrackInfo(id, parts.joinToString(" · ").ifBlank { "Subtitle ${subs.size + 1}" }, group.isTrackSelected(ti), f.language)
                    }
                }
            }
        }
        val textDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
        _state.update { it.copy(audioTracks = audio, subtitleTracks = subs, subtitlesOff = textDisabled || subs.none { s -> s.selected }) }
    }

    private fun codecName(mime: String?): String? = when (mime) {
        MimeTypes.AUDIO_AC3 -> "AC3"
        MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "E-AC3"
        MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS -> "DTS"
        MimeTypes.AUDIO_TRUEHD -> "TrueHD"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_OPUS -> "Opus"
        MimeTypes.AUDIO_FLAC -> "FLAC"
        MimeTypes.AUDIO_MPEG -> "MP3"
        MimeTypes.AUDIO_VORBIS -> "Vorbis"
        else -> null
    }

    override fun setVideoEnabled(enabled: Boolean) {
        if (videoOutputEnabled == enabled) return
        videoOutputEnabled = enabled
        lastFrameNanos = System.nanoTime()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !enabled)
            .build()
    }

    override fun createView(context: Context): View = PlayerView(context).apply {
        // A new screen (e.g. reopened from the notification) takes over from the old view.
        this@ExoEngine.view?.player = null
        useController = false
        setShutterBackgroundColor(Color.BLACK)
        setKeepContentOnPlayerReset(true)
        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
        player = this@ExoEngine.player
        view = this
        applySubtitleStyle()
    }

    private fun applySubtitleStyle() {
        val s = subtitleStyle
        view?.subtitleView?.apply {
            setStyle(
                CaptionStyleCompat(
                    s.color,
                    if (s.background) 0xB3000000.toInt() else Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    if (s.background) CaptionStyleCompat.EDGE_TYPE_NONE else CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    Color.BLACK, null,
                )
            )
            setApplyEmbeddedFontSizes(false)
            setFractionalTextSize(0.058f * s.sizeScale)
            setBottomPaddingFraction(0.06f)
        }
    }

    override fun setSubtitleStyle(style: SubtitleStyle): Boolean {
        subtitleStyle = style
        applySubtitleStyle()
        return true
    }

    override fun setSubtitleDelay(ms: Long) {
        subtitleDelay.delayUs = ms * 1000
    }

    override fun setVolumeBoost(gain: Float) = effects.setBoost(gain)
    override fun setEqualizer(eq: EqSettings) = effects.setEqualizer(eq)

    override fun load(uri: Uri, startMs: Long, playWhenReady: Boolean) {
        currentUri = uri
        externalSubs.clear()
        _state.value = EngineState(speed = _state.value.speed)
        // Track choices are per video: drop the previous video's overrides, and start from
        // the user's preferred audio language (the controller then restores this video's
        // own saved choice, if any).
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverrides()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setPreferredAudioLanguage(com.plaayoo.app.data.TrackMemory.preferredAudioLanguage)
            .build()
        player.setMediaItem(MediaItem.Builder().setUri(uri).build(), startMs.coerceAtLeast(0))
        player.playWhenReady = playWhenReady
        player.prepare()
    }

    override fun play() {
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        player.play()
    }

    override fun pause() = player.pause()
    override fun currentPosition() = player.currentPosition
    override fun bufferedPosition() = player.bufferedPosition

    override fun seekTo(ms: Long, exact: Boolean) {
        player.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
        val d = player.duration
        player.seekTo(if (d == C.TIME_UNSET) ms.coerceAtLeast(0) else ms.coerceIn(0, d))
        lastFrameNanos = System.nanoTime()
    }

    /**
     * Dragging the seek bar uses fast keyframe seeks; the final position is an exact seek.
     * (ExoPlayer's experimental scrubbing mode is deliberately not used: it turns audio off
     * while scrubbing and skips decoder flushes, which could leave the picture frozen behind
     * the audio after the drag ended.)
     */
    override fun setScrubbing(enabled: Boolean) {
        scrubbing = enabled
        player.setSeekParameters(if (enabled) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
        lastFrameNanos = System.nanoTime()
    }

    override fun setSpeed(speed: Float) {
        player.playbackParameters = PlaybackParameters(speed)
        _state.update { it.copy(speed = speed) }
    }

    override fun setScaleMode(mode: ScaleMode) {
        view?.resizeMode = when (mode) {
            ScaleMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            ScaleMode.CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            ScaleMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        }
    }

    private fun parseId(id: String): Pair<Int, Int>? {
        val (g, t) = id.split(':').map { it.toIntOrNull() ?: return null }
        return g to t
    }

    override fun selectAudio(id: String) {
        val (g, t) = parseId(id) ?: return
        val group = player.currentTracks.groups.getOrNull(g) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, t))
            .build()
    }

    override fun selectSubtitle(id: String?) {
        val builder = player.trackSelectionParameters.buildUpon()
        if (id == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val (g, t) = parseId(id) ?: return
            val group = player.currentTracks.groups.getOrNull(g) ?: return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, t))
        }
        player.trackSelectionParameters = builder.build()
    }

    override fun addExternalSubtitle(uri: Uri) {
        val media = currentUri ?: return
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "external"
        val mime = when (name.substringAfterLast('.', "").lowercase()) {
            "srt" -> MimeTypes.APPLICATION_SUBRIP
            "ass", "ssa" -> MimeTypes.TEXT_SSA
            "vtt" -> MimeTypes.TEXT_VTT
            "ttml", "xml", "dfxp" -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        externalSubs += MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(mime)
            .setLabel(name.substringBeforeLast('.'))
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        val pos = player.currentPosition
        val wasPlaying = player.playWhenReady
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build()
        player.setMediaItem(
            MediaItem.Builder().setUri(media).setSubtitleConfigurations(externalSubs.toList()).build(), pos
        )
        player.playWhenReady = wasPlaying
        player.prepare()
    }

    override fun release() {
        mainHandler.removeCallbacks(watchdog)
        player.removeListener(listener)
        view?.player = null
        view = null
        player.release()
        effects.release()
    }
}
