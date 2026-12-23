package com.plaayoo.app.player

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.plaayoo.app.data.DecoderPref
import com.plaayoo.app.data.MediaRepository
import com.plaayoo.app.data.Prefs
import com.plaayoo.app.data.ResumeStore
import com.plaayoo.app.data.TrackMemory
import com.plaayoo.app.data.NetworkStore
import com.plaayoo.app.data.VLC_ONLY_SCHEMES
import com.plaayoo.app.data.titleForUrl
import com.plaayoo.app.data.matchTrack
import com.plaayoo.app.data.extensionOf
import com.plaayoo.app.data.formatDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class PlayItem(val uri: Uri, val title: String)

/**
 * Owns the active [PlayerEngine] and everything around it: the folder playlist, resume
 * positions, and the automatic ExoPlayer → VLC fallback.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerController(private val context: Context) {
    /** Lives as long as playback does (not tied to the player screen). */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var engine by mutableStateOf<PlayerEngine?>(null)
        private set
    var item by mutableStateOf<PlayItem?>(null)
        private set
    var playlist by mutableStateOf<List<PlayItem>>(emptyList())
        private set
    var index by mutableIntStateOf(0)
        private set
    var scaleMode by mutableStateOf(
        runCatching { ScaleMode.valueOf(Prefs.current.scaleMode) }.getOrDefault(ScaleMode.FIT)
    )
        private set
    /** Short message shown at the top of the player ("Switched to VLC", "Crop"…). */
    var notice by mutableStateOf<Notice?>(null)
        private set
    /** Set after resuming so the UI can offer "Start over". */
    var resumedAt by mutableStateOf<Long?>(null)
    var fatalError by mutableStateOf<String?>(null)
        private set

    private val triedEngines = mutableSetOf<EngineKind>()
    private var speed = 1f
    val currentSpeed: Float get() = speed
    private var noticeJob: Job? = null
    var onFinished: () -> Unit = {}
    /** Set while the UI is asking something (e.g. save to watch history): don't close at the end. */
    var holdAtEnd = false
        set(v) {
            field = v
            if (!v && finishWhenReleased) { finishWhenReleased = false; onFinished() }
        }
    private var finishWhenReleased = false

    data class Notice(val text: String, val id: Long = System.nanoTime())

    init {
        // Watch the active engine for failures and for the end of a video.
        scope.launch {
            snapshotFlow { engine }.filterNotNull().flatMapLatest { it.state }.collectLatest { st ->
                val e = engine ?: return@collectLatest
                if (st.failure != null) handleFailure(e, st.failure)
                else if (st.ended) onEnded()
                else {
                    restoreExternalSubtitles(e, st)
                    restoreTracks(e, st)
                }
            }
        }
        // Save progress every few seconds so a crash or a kill never loses your place.
        scope.launch {
            while (true) {
                delay(5_000)
                if (engine?.state?.value?.isPlaying == true) saveProgress()
            }
        }
    }

    fun open(uri: Uri, title: String?, forced: EngineKind?) {
        val siblings = MediaRepository.siblings(uri)
        if (siblings.isNotEmpty()) {
            playlist = siblings.map { PlayItem(it.uri, it.title) }
            index = siblings.indexOfFirst { it.uri == uri }.coerceAtLeast(0)
        } else {
            playlist = listOf(PlayItem(uri, title ?: displayName(uri)))
            index = 0
        }
        play(playlist[index], forced)
    }

    /** Several videos shared at once: play them in order. */
    fun openList(uris: List<Uri>) {
        playlist = uris.map { PlayItem(it, MediaRepository.library.value.videoByUri[it]?.title ?: displayName(it)) }
        index = 0
        play(playlist[0])
    }

    private fun play(next: PlayItem, forced: EngineKind? = null, startOverride: Long? = null) {
        saveProgress(grabFrame = true)
        item = next
        fatalError = null
        triedEngines.clear()
        subtitleDelayMs = TrackMemory.subtitleDelay(next.uri)
        abJob?.cancel(); abStart = null; abEnd = null
        val start = startOverride ?: if (Prefs.current.resume) ResumeStore.resumePosition(next.uri) else 0L
        resumedAt = start.takeIf { it > 0 }
        val kind = forced ?: initialEngine(next)
        startEngine(kind, next, start)
    }

    private fun initialEngine(item: PlayItem): EngineKind {
        if (item.uri.scheme?.lowercase() in VLC_ONLY_SCHEMES) {
            return if (Prefs.current.decoder == DecoderPref.VLC_HW) EngineKind.VLC_HW else EngineKind.VLC_SW
        }
        return initialEngineForFile(item)
    }

    private fun initialEngineForFile(item: PlayItem): EngineKind = when (Prefs.current.decoder) {
        // Formats ExoPlayer can't open are old codecs phones don't decode in hardware anyway:
        // VLC's software decoder is the reliable choice (VLC HW hangs on some devices).
        DecoderPref.AUTO -> if (extensionOf(item.title) in VLC_ONLY_EXTENSIONS) EngineKind.VLC_SW else EngineKind.EXO
        DecoderPref.HW -> EngineKind.EXO
        DecoderPref.VLC_HW -> EngineKind.VLC_HW
        DecoderPref.VLC_SW -> EngineKind.VLC_SW
    }

    private fun startEngine(kind: EngineKind, item: PlayItem, startMs: Long, playWhenReady: Boolean = true) {
        triedEngines += kind
        externalSubsRestored = false
        audioRestored = false
        subtitlesRestored = false
        val current = engine
        val reuse = current != null && current.kind == kind
        val e = if (reuse) current!! else {
            current?.release()
            createEngine(kind).also { engine = it }
        }
        e.setScaleMode(scaleMode)
        e.setVideoEnabled(videoEnabled)
        e.setVolumeBoost(boost)
        e.setEqualizer(Prefs.current.equalizer)
        e.setSubtitleStyle(Prefs.current.subtitleStyle)
        e.setSubtitleDelay(subtitleDelayMs)
        // Saved SMB/FTP logins are added only here, so they never end up in history or resume data.
        e.load(NetworkStore.withCredentials(item.uri), startMs, playWhenReady)
        if (speed != 1f) e.setSpeed(speed)
    }

    private fun createEngine(kind: EngineKind): PlayerEngine = when (kind) {
        EngineKind.EXO -> ExoEngine(context)
        EngineKind.VLC_HW -> VlcEngine(context, hardware = true, Prefs.current.subtitleStyle)
        EngineKind.VLC_SW -> VlcEngine(context, hardware = false, Prefs.current.subtitleStyle)
    }

    /** Recreates the current engine at the same position (VLC needs this for new subtitle styles). */
    private fun restartEngine() {
        val e = engine ?: return
        val it = item ?: return
        val pos = e.currentPosition()
        val playing = e.state.value.playWhenReady
        e.release()
        engine = createEngine(e.kind)
        startEngine(e.kind, it, pos, playing)
    }

    // ---- volume boost, equalizer, subtitles ---------------------------------------------

    /** 1.0..2.0; reset for every new session. */
    var boost by mutableStateOf(1f)
        private set

    fun setVolumeBoost(gain: Float) {
        boost = gain.coerceIn(1f, 2f)
        engine?.setVolumeBoost(boost)
    }

    fun setEqualizer(eq: EqSettings) {
        Prefs.update { it.copy(equalizer = eq) }
        engine?.setEqualizer(eq)
    }

    fun setSubtitleStyle(style: SubtitleStyle) {
        Prefs.update { it.copy(subtitleStyle = style) }
        val e = engine ?: return
        if (!e.setSubtitleStyle(style)) restartEngine()
    }

    /** Per video; resets when the next video starts. */
    var subtitleDelayMs by mutableStateOf(0L)
        private set

    fun setSubtitleDelay(ms: Long) {
        subtitleDelayMs = ms.coerceIn(-60_000, 60_000)
        engine?.setSubtitleDelay(subtitleDelayMs)
        item?.let { TrackMemory.saveSubtitleDelay(it.uri, subtitleDelayMs) }
    }

    // ---- A-B repeat -----------------------------------------------------------------------

    var abStart by mutableStateOf<Long?>(null)
        private set
    var abEnd by mutableStateOf<Long?>(null)
        private set
    private var abJob: Job? = null

    fun setAbPoint() {
        val e = engine ?: return
        val pos = e.currentPosition()
        when {
            abStart == null -> { abStart = pos; show("A set at ${formatDuration(pos)} — set B to start repeating") }
            abEnd == null -> {
                val a = abStart!!
                if (pos <= a + 500) { show("B must be after A"); return }
                abEnd = pos
                show("Repeating ${formatDuration(a)} – ${formatDuration(pos)}")
                startAbLoop()
            }
            else -> clearAb()
        }
    }

    fun clearAb() {
        abJob?.cancel()
        abStart = null
        abEnd = null
        show("A-B repeat off")
    }

    private fun startAbLoop() {
        abJob?.cancel()
        abJob = scope.launch {
            while (true) {
                val e = engine
                val a = abStart
                val b = abEnd
                if (e == null || a == null || b == null) break
                if (e.currentPosition() >= b) e.seekTo(a, exact = true)
                delay(80)
            }
        }
    }

    // ---- sleep timer -----------------------------------------------------------------------

    /** Wall-clock time (elapsedRealtime) when playback pauses; null = off. */
    var sleepAt by mutableStateOf<Long?>(null)
        private set
    var sleepAfterVideo by mutableStateOf(false)
        private set
    private var sleepJob: Job? = null

    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        sleepAfterVideo = false
        if (minutes == null) { sleepAt = null; show("Sleep timer off"); return }
        val at = android.os.SystemClock.elapsedRealtime() + minutes * 60_000L
        sleepAt = at
        show("Pausing in $minutes min")
        sleepJob = scope.launch {
            while (android.os.SystemClock.elapsedRealtime() < at) delay(1_000)
            sleepAt = null
            engine?.pause()
            saveProgress()
            show("Sleep timer: paused")
        }
    }

    fun setSleepAfterVideo() {
        sleepJob?.cancel()
        sleepAt = null
        sleepAfterVideo = true
        show("Pausing when this video ends")
    }

    /** User picked a decoder (like MX's HW / SW switch). Keeps position and play state. */
    fun switchEngine(kind: EngineKind) {
        val e = engine ?: return
        val it = item ?: return
        if (e.kind == kind) return
        val pos = e.currentPosition()
        val playing = e.state.value.playWhenReady
        triedEngines.clear()
        fatalError = null
        startEngine(kind, it, pos, playing)
        show("Decoder: ${kind.label}")
    }

    private fun handleFailure(e: PlayerEngine, reason: String) {
        val it = item ?: return
        val pos = e.currentPosition()
        val next = listOf(EngineKind.VLC_SW, EngineKind.VLC_HW, EngineKind.EXO).firstOrNull { k -> k !in triedEngines }
        if (next != null) {
            show(if (next == EngineKind.EXO) "Retrying with ExoPlayer" else "Switched to ${next.label} decoder")
            startEngine(next, it, pos)
        } else {
            fatalError = "Can't play this file ($reason)"
        }
    }

    private fun onEnded() {
        val e = engine ?: return
        item?.let { ResumeStore.save(it.uri, e.state.value.durationMs, e.state.value.durationMs) }
        if (sleepAfterVideo) {
            sleepAfterVideo = false
            show("Sleep timer: stopped after this video")
            return
        }
        if (Prefs.current.autoPlayNext && index < playlist.lastIndex) next()
        else if (holdAtEnd) finishWhenReleased = true // a question is on screen: wait for the answer
        else onFinished()
    }

    // ---- remembered audio / subtitle tracks ------------------------------------------

    private var audioRestored = false
    private var subtitlesRestored = false

    /** Re-applies this video's saved track choices once its tracks are known. */
    private fun restoreTracks(e: PlayerEngine, st: EngineState) {
        val uri = item?.uri ?: return
        if (audioRestored && subtitlesRestored) return
        val saved = TrackMemory.get(uri)
        if (saved == null) { audioRestored = true; subtitlesRestored = true; return }
        if (!audioRestored && st.audioTracks.isNotEmpty()) {
            audioRestored = true
            saved.audio?.let { choice ->
                matchTrack(st.audioTracks, choice, { it.label }, { it.language })
                    ?.takeIf { !it.selected }?.let { e.selectAudio(it.id) }
            }
        }
        if (!subtitlesRestored) {
            when {
                saved.subtitlesOff -> if (st.audioTracks.isNotEmpty() || st.subtitleTracks.isNotEmpty()) {
                    subtitlesRestored = true
                    if (!st.subtitlesOff) e.selectSubtitle(null)
                }
                saved.subtitle == null -> subtitlesRestored = true
                // An external subtitle appears only after it's re-attached: wait for it by name
                // instead of falling back to some other (embedded) track.
                saved.subtitle.external -> st.subtitleTracks.firstOrNull { it.label == saved.subtitle.label }?.let { t ->
                    subtitlesRestored = true
                    if (!t.selected || st.subtitlesOff) e.selectSubtitle(t.id)
                }
                st.subtitleTracks.isNotEmpty() -> {
                    subtitlesRestored = true
                    matchTrack(st.subtitleTracks, saved.subtitle, { it.label }, { it.language })
                        ?.takeIf { !it.selected || st.subtitlesOff }?.let { e.selectSubtitle(it.id) }
                }
            }
        }
    }

    private var externalSubsRestored = false

    /** Re-attaches subtitle files added to this video earlier, once the media is loaded. */
    private fun restoreExternalSubtitles(e: PlayerEngine, st: EngineState) {
        if (externalSubsRestored || st.durationMs <= 0) return
        externalSubsRestored = true
        val uri = item?.uri ?: return
        TrackMemory.externalSubtitles(uri)
            .filter { sub -> sub.scheme != "file" || java.io.File(sub.path ?: "").exists() }
            .forEach { e.addExternalSubtitle(it) }
    }

    /** Adds a picked or downloaded subtitle file, selects it, and remembers it for this video. */
    fun addExternalSubtitle(subtitle: android.net.Uri) {
        val e = engine ?: return
        val uri = item?.uri ?: return
        e.addExternalSubtitle(subtitle)
        TrackMemory.addExternalSubtitle(uri, subtitle)
        // Remember it as the chosen subtitle, by the name the engine shows for it.
        val label = subtitleLabel(subtitle)
        TrackMemory.saveSubtitle(uri, TrackMemory.Choice(-1, null, label, external = true))
        subtitlesRestored = true
    }

    /** The label ExoPlayer gives an external subtitle: its file name without extension. */
    private fun subtitleLabel(sub: android.net.Uri): String =
        (sub.lastPathSegment?.substringAfterLast('/') ?: "").substringBeforeLast('.')

    fun selectAudio(track: TrackInfo) {
        val e = engine ?: return
        val uri = item?.uri ?: return
        e.selectAudio(track.id)
        val ordinal = e.state.value.audioTracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        TrackMemory.saveAudio(uri, TrackMemory.Choice(ordinal, track.language, track.label))
        // Language codes ("hi", "eng") become the default for other videos too.
        track.language?.takeIf { it.length in 2..3 && it != "und" }?.let { TrackMemory.preferredAudioLanguage = it }
    }

    fun selectSubtitle(track: TrackInfo?) {
        val e = engine ?: return
        val uri = item?.uri ?: return
        e.selectSubtitle(track?.id)
        val externalLabels = TrackMemory.externalSubtitles(uri).map(::subtitleLabel).toSet()
        TrackMemory.saveSubtitle(uri, track?.let { t ->
            val ordinal = e.state.value.subtitleTracks.indexOfFirst { it.id == t.id }.coerceAtLeast(0)
            TrackMemory.Choice(ordinal, t.language, t.label, external = t.label in externalLabels)
        })
    }

    fun hasNext() = index < playlist.lastIndex
    fun hasPrev() = index > 0

    fun next() {
        if (!hasNext()) return
        index++
        play(playlist[index])
    }

    fun playIndex(i: Int) {
        if (i !in playlist.indices) return
        index = i
        play(playlist[index])
    }

    /** True when the current item is a network stream (not a file on the device). */
    val isNetwork: Boolean get() = item?.uri?.scheme?.lowercase() !in setOf(null, "content", "file")

    fun setVideoEnabled(enabled: Boolean) {
        videoEnabled = enabled
        engine?.setVideoEnabled(enabled)
    }
    private var videoEnabled = true

    fun prev() {
        val e = engine
        // Like most players: "previous" first restarts the current video.
        if (e != null && e.currentPosition() > 5_000 || !hasPrev()) {
            e?.seekTo(0); return
        }
        index--
        play(playlist[index])
    }

    fun startOver() {
        resumedAt = null
        engine?.seekTo(0)
    }

    fun setSpeed(s: Float) {
        speed = s
        engine?.setSpeed(s)
    }

    fun cycleScale() {
        scaleMode = ScaleMode.entries[(scaleMode.ordinal + 1) % ScaleMode.entries.size]
        Prefs.update { it.copy(scaleMode = scaleMode.name) }
        engine?.setScaleMode(scaleMode)
        show(scaleMode.label)
    }

    fun show(text: String) {
        notice = Notice(text)
        noticeJob?.cancel()
        noticeJob = scope.launch { delay(1_600); notice = null }
    }

    /** [grabFrame]: also save a picture of the current frame for Continue watching (on stop/exit, not the periodic save). */
    fun saveProgress(grabFrame: Boolean = false) {
        val e = engine ?: return
        val it = item ?: return
        val st = e.state.value
        if (st.durationMs > 0 && st.failure == null) {
            val pos = e.currentPosition()
            ResumeStore.save(it.uri, pos, st.durationMs)
            if (grabFrame) com.plaayoo.app.data.ResumeFrames.capture(it.uri, pos, st.durationMs)
        }
    }

    fun resumeLabel(): String? = resumedAt?.let { "Resumed at ${formatDuration(it)}" }

    fun release() {
        saveProgress(grabFrame = true)
        engine?.release()
        engine = null
        runCatching { context.unregisterReceiver(noisyReceiver) }
        focus.abandon()
        scope.cancel()
    }

    // ---- headphones unplugged / audio focus ----------------------------------------------

    private val noisyReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context?, i: android.content.Intent?) {
            if (i?.action == android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY) engine?.pause()
        }
    }

    /** ExoPlayer manages audio focus itself; VLC doesn't, so do it here for VLC. */
    private val focus = VlcAudioFocus(context) { engine }

    init {
        androidx.core.content.ContextCompat.registerReceiver(
            context, noisyReceiver,
            android.content.IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scope.launch {
            snapshotFlow { engine }.filterNotNull().flatMapLatest { e -> e.state.map { e to it.isPlaying } }
                .collectLatest { (e, playing) -> if (e.kind != EngineKind.EXO && playing) focus.request() }
        }
    }

    private fun displayName(uri: Uri): String {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) return c.getString(0)
                }
            }
        }
        if (uri.scheme != "file") return titleForUrl(uri)
        return uri.lastPathSegment?.substringAfterLast('/') ?: "Video"
    }
}
