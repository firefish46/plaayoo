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
@OptIn(UnstableApi::class)
class ExoEngine(context: Context) : PlayerEngine {
    override val kind = EngineKind.EXO
    private val _state = MutableStateFlow(EngineState())
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    private val appContext = context.applicationContext
    private var currentUri: Uri? = null
    private val externalSubs = mutableListOf<MediaItem.SubtitleConfiguration>()
    private var view: PlayerView? = null

    val player: ExoPlayer = run {
        val renderers = DefaultRenderersFactory(appContext)
            // Device decoders first, FFmpeg for anything they can't handle.
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        val extractors = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS)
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
    }

    private val listener = object : Player.Listener {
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

    init {
        player.addListener(listener)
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
                        audio += TrackInfo(id, parts.joinToString(" · ").ifBlank { "Track ${audio.size + 1}" }, group.isTrackSelected(ti))
                    }
                    C.TRACK_TYPE_TEXT -> {
                        val parts = listOfNotNull(
                            f.label,
                            f.language?.let { java.util.Locale.forLanguageTag(it).displayLanguage.ifBlank { it } },
                        ).distinct()
                        subs += TrackInfo(id, parts.joinToString(" · ").ifBlank { "Subtitle ${subs.size + 1}" }, group.isTrackSelected(ti))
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

    override fun createView(context: Context): View = PlayerView(context).apply {
        useController = false
        setShutterBackgroundColor(Color.BLACK)
        setKeepContentOnPlayerReset(true)
        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
        subtitleView?.apply {
            setStyle(
                CaptionStyleCompat(
                    Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, null,
                )
            )
            setFractionalTextSize(0.058f)
            setBottomPaddingFraction(0.06f)
        }
        player = this@ExoEngine.player
        view = this
    }

    override fun load(uri: Uri, startMs: Long, playWhenReady: Boolean) {
        currentUri = uri
        externalSubs.clear()
        _state.value = EngineState(speed = _state.value.speed)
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
        if (!player.isScrubbingModeEnabled) {
            player.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
        }
        val d = player.duration
        player.seekTo(if (d == C.TIME_UNSET) ms.coerceAtLeast(0) else ms.coerceIn(0, d))
    }

    override fun setScrubbing(enabled: Boolean) {
        player.setScrubbingModeEnabled(enabled)
        if (!enabled) player.setSeekParameters(SeekParameters.EXACT)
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
        player.removeListener(listener)
        view?.player = null
        view = null
        player.release()
    }
}
