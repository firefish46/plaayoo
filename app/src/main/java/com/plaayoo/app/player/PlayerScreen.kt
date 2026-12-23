package com.plaayoo.app.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plaayoo.app.data.Prefs
import com.plaayoo.app.data.formatDuration
import com.plaayoo.app.ui.theme.glassEnabled
import com.plaayoo.app.ui.theme.overlaySurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class Side { LEFT, CENTER, RIGHT }
private enum class DragMode { NONE, SEEK, BRIGHTNESS, VOLUME, PINCH }

private sealed interface Hud {
    data class Seek(val target: Long, val delta: Long) : Hud
    data class Brightness(val value: Float) : Hud
    data class Volume(val value: Float) : Hud
    data class Zoom(val value: Float) : Hud
}

private data class TapSeek(val side: Side, val totalSec: Int, val stamp: Long = System.nanoTime())

enum class PlayerSheet { AUDIO, SUBTITLES, SUBTITLE_STYLE, ONLINE_SUBTITLES, SPEED, DECODER, MORE, EQUALIZER }

@Composable
fun PlayerScreen(activity: PlayerActivity, controller: PlayerController) {
    val engine = controller.engine
    if (engine == null) {
        Box(Modifier.fillMaxSize().background(Color.Black)); return
    }
    val st by engine.state.collectAsStateWithLifecycle()
    val settings by Prefs.settings.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var lockHint by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var buffered by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var hud by remember { mutableStateOf<Hud?>(null) }
    var holding by remember { mutableStateOf(false) }
    var speedBeforeHold by remember { mutableFloatStateOf(1f) }
    var tapSeek by remember { mutableStateOf<TapSeek?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var sheet by remember { mutableStateOf<PlayerSheet?>(null) }
    var interaction by remember { mutableLongStateOf(0L) }
    var showRemaining by remember { mutableStateOf(false) }
    var showSpinner by remember { mutableStateOf(false) }

    fun poke() { interaction = System.nanoTime() }

    LaunchedEffect(st.isPlaying) { activity.setKeepScreenOn(st.isPlaying) }
    LaunchedEffect(st.videoWidth, st.videoHeight) { activity.autoOrientation(st.videoWidth, st.videoHeight) }
    LaunchedEffect(engine) {
        while (isActive) {
            if (!scrubbing) {
                position = engine.currentPosition()
                buffered = engine.bufferedPosition()
            }
            delay(if (controlsVisible) 100 else 500)
        }
    }
    // Keyed on playWhenReady (not isPlaying), so brief rebuffers don't keep restarting the timer.
    LaunchedEffect(controlsVisible, interaction, st.playWhenReady, st.ended, sheet, scrubbing) {
        if (controlsVisible && st.playWhenReady && !st.ended && sheet == null && !scrubbing) {
            delay(3_500); controlsVisible = false
        }
    }
    LaunchedEffect(tapSeek) { if (tapSeek != null) { delay(800); tapSeek = null } }
    var lockTouch by remember { mutableIntStateOf(0) }
    // Hide the unlock slider after a few quiet seconds (not while it's being dragged).
    LaunchedEffect(lockHint, lockTouch) { if (lockHint) { delay(3_000); lockHint = false } }
    LaunchedEffect(controller.resumedAt) { if (controller.resumedAt != null) { delay(6_000); controller.resumedAt = null } }
    LaunchedEffect(st.buffering, st.playWhenReady) {
        showSpinner = false
        if (st.buffering && st.playWhenReady) { delay(400); showSpinner = true }
    }
    // A new video starts with a clean view.
    LaunchedEffect(controller.item) { zoom = 1f; pan = Offset.Zero }

    BackHandler(enabled = locked) { lockHint = true }

    fun togglePlay() {
        if (st.isPlaying || (st.playWhenReady && !st.ended)) engine.pause() else engine.play()
        poke()
    }

    fun seekStep(side: Side) {
        val dir = if (side == Side.RIGHT) 1 else -1
        val step = settings.seekStepSec
        val prev = tapSeek
        val total = if (prev != null && prev.side == side) prev.totalSec + step else step
        tapSeek = TapSeek(side, total)
        val dur = st.durationMs
        val target = (engine.currentPosition() + dir * step * 1000L).coerceIn(0L, if (dur > 0) dur else Long.MAX_VALUE)
        engine.seekTo(target, exact = true)
        position = target
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // ---------- Video (pinch zoom resizes the view itself, so SurfaceView stays fast) ----------
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
            val w = maxWidth
            val h = maxHeight
            key(engine) {
                AndroidView(
                    factory = { ctx -> engine.createView(ctx).also { engine.setScaleMode(controller.scaleMode) } },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .requiredSize(w * zoom, h * zoom)
                        .offset { IntOffset(pan.x.roundToInt(), pan.y.roundToInt()) },
                )
            }
        }

        if (activity.inPip) return@Box

        // ---------- Gesture layer ----------
        val accumulateHandled = remember { booleanArrayOf(false) }
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(locked, engine) {
                    fun sideOf(x: Float) = when {
                        x < size.width * 0.38f -> Side.LEFT
                        x > size.width * 0.62f -> Side.RIGHT
                        else -> Side.CENTER
                    }
                    detectTapGestures(
                        onPress = { pos ->
                            accumulateHandled[0] = false
                            if (!locked) {
                                val side = sideOf(pos.x)
                                val ts = tapSeek
                                // Keep tapping the same side to keep seeking (YouTube/MovieBox style).
                                if (ts != null && side != Side.CENTER && side == ts.side) {
                                    seekStep(side); accumulateHandled[0] = true
                                }
                            }
                            tryAwaitRelease()
                            if (holding) {
                                holding = false
                                controller.setSpeed(speedBeforeHold)
                            }
                        },
                        onTap = {
                            if (accumulateHandled[0]) return@detectTapGestures
                            if (locked) lockHint = !lockHint
                            else { controlsVisible = !controlsVisible; poke() }
                        },
                        onDoubleTap = { pos ->
                            if (locked || accumulateHandled[0]) return@detectTapGestures
                            when (val side = sideOf(pos.x)) {
                                Side.CENTER -> togglePlay()
                                else -> seekStep(side)
                            }
                        },
                        onLongPress = {
                            if (locked) return@detectTapGestures
                            val s = engine.state.value
                            if (s.isPlaying || s.playWhenReady) {
                                speedBeforeHold = controller.currentSpeed
                                controller.setSpeed(settings.holdSpeed)
                                if (!s.isPlaying) engine.play()
                                holding = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        },
                    )
                }
                .pointerInput(locked, engine) {
                    if (locked) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var mode = DragMode.NONE
                        var acc = Offset.Zero
                        val startPos = engine.currentPosition()
                        val dur = engine.state.value.durationMs
                        var start = 0f
                        var target = startPos
                        var lastSeek = 0L
                        // Top/bottom strips belong to the system (notification shade, home gesture).
                        val edge = 40.dp.toPx()
                        val inSystemZone = down.position.y < edge || down.position.y > size.height - edge
                        try { while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                if (mode == DragMode.SEEK) {
                                    engine.setScrubbing(false); engine.seekTo(target, exact = true); scrubbing = false
                                }
                                mode = DragMode.PINCH
                                zoom = (zoom * event.calculateZoom()).coerceIn(0.5f, 4f)
                                val maxX = ((zoom - 1f) * size.width / 2f).coerceAtLeast(0f)
                                val maxY = ((zoom - 1f) * size.height / 2f).coerceAtLeast(0f)
                                val p = pan + event.calculatePan()
                                pan = Offset(p.x.coerceIn(-maxX, maxX), p.y.coerceIn(-maxY, maxY))
                                hud = Hud.Zoom(zoom)
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            if (mode == DragMode.PINCH || holding || inSystemZone) continue
                            val ch = pressed.first()
                            acc += ch.positionChange()
                            if (mode == DragMode.NONE) {
                                if (acc.getDistance() < viewConfiguration.touchSlop * 1.5f) continue
                                mode = when {
                                    abs(acc.x) > abs(acc.y) -> if (dur > 0) DragMode.SEEK else DragMode.NONE
                                    down.position.x < size.width / 2 -> DragMode.BRIGHTNESS
                                    else -> DragMode.VOLUME
                                }
                                when (mode) {
                                    DragMode.SEEK -> { engine.setScrubbing(true); scrubbing = true }
                                    DragMode.BRIGHTNESS -> start = activity.brightness()
                                    DragMode.VOLUME -> start = if (controller.boost > 1f) controller.boost else activity.volumeFraction()
                                    else -> {}
                                }
                                if (mode == DragMode.NONE) continue
                            }
                            ch.consume()
                            when (mode) {
                                DragMode.SEEK -> {
                                    // One screen width ≈ 2 minutes (less for short clips).
                                    val range = (dur / 2).coerceIn(20_000L, 120_000L)
                                    target = (startPos + acc.x / size.width * range).toLong().coerceIn(0L, dur)
                                    position = target
                                    hud = Hud.Seek(target, target - startPos)
                                    val now = System.nanoTime()
                                    if (now - lastSeek > 80_000_000L) { engine.seekTo(target, exact = false); lastSeek = now }
                                }
                                DragMode.BRIGHTNESS -> {
                                    val v = (start - acc.y / (size.height * 0.7f)).coerceIn(0f, 1f)
                                    activity.setBrightness(v); hud = Hud.Brightness(v)
                                }
                                DragMode.VOLUME -> {
                                    // Past 100 % the swipe keeps going into volume boost (up to 200 %).
                                    val v = (start - acc.y / (size.height * 0.7f)).coerceIn(0f, 2f)
                                    activity.setVolumeFraction(v.coerceAtMost(1f))
                                    controller.setVolumeBoost(v.coerceAtLeast(1f))
                                    hud = Hud.Volume(v)
                                }
                                else -> {}
                            }
                        } } finally {
                            // Runs even if the gesture is cancelled, so a seek is never left half-done.
                            if (mode == DragMode.SEEK) {
                                engine.setScrubbing(false)
                                engine.seekTo(target, exact = true)
                                scrubbing = false
                            }
                            if (mode != DragMode.NONE) hud = null
                        }
                    }
                },
        )

        // ---------- Gesture feedback ----------
        TapSeekRipple(tapSeek)
        HudView(hud, Modifier.align(Alignment.Center))
        AnimatedVisibility(holding, Modifier.align(Alignment.TopCenter).padding(top = 28.dp), enter = fadeIn() + scaleIn(), exit = fadeOut()) {
            Pill {
                Text("${trimSpeed(settings.holdSpeed)}x", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        if (showSpinner && hud == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(44.dp), color = Color.White, strokeWidth = 3.dp)
        }

        // ---------- Controls ----------
        // Hidden while a sheet is open: nothing shows through translucent (glass) sheets.
        AnimatedVisibility(controlsVisible && !locked && controller.fatalError == null && sheet == null, enter = fadeIn(), exit = fadeOut()) {
            Controls(
                activity = activity,
                controller = controller,
                state = st,
                position = position,
                buffered = buffered,
                showRemaining = showRemaining,
                onToggleRemaining = { showRemaining = !showRemaining; poke() },
                onTogglePlay = { togglePlay() },
                onScrubStart = { scrubbing = true; engine.setScrubbing(true); poke() },
                onScrub = { ms -> position = ms; engine.seekTo(ms, exact = false) },
                onScrubEnd = { ms -> position = ms; engine.setScrubbing(false); engine.seekTo(ms, exact = true); scrubbing = false; poke() },
                onLock = { locked = true; controlsVisible = false; lockHint = true },
                onSheet = { sheet = it; poke() },
                onScale = { zoom = 1f; pan = Offset.Zero; controller.cycleScale(); poke() },
            )
        }

        // ---------- Lock ----------
        AnimatedVisibility(
            locked && lockHint,
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(controlInsets()).padding(bottom = 40.dp),
            enter = fadeIn(), exit = fadeOut(),
        ) {
            SwipeToUnlock(
                onUnlock = { locked = false; lockHint = false; controlsVisible = true; poke() },
                onInteract = { lockTouch++ },
            )
        }

        // ---------- Notices ----------
        val notice = controller.notice
        AnimatedVisibility(notice != null, Modifier.align(Alignment.TopCenter).padding(top = 72.dp), enter = fadeIn(), exit = fadeOut()) {
            Pill { Text(notice?.text.orEmpty(), color = Color.White, fontSize = 14.sp) }
        }
        // ---------- Watch history ----------
        // Near the end of a movie/episode: log it if the title is already saved, otherwise
        // offer to save it under a name the user picks.
        val library by com.plaayoo.app.data.MediaRepository.library.collectAsStateWithLifecycle()
        // Opened straight from another app: the library may not have been scanned in this process yet.
        LaunchedEffect(Unit) { if (!library.loaded) com.plaayoo.app.data.MediaRepository.scan() }
        val playingVideo = remember(controller.item, library) { controller.item?.uri?.let { library.videoByUri[it] } }
        val knownDuration = st.durationMs > 0
        val mediaInfo = remember(playingVideo, controller.item, knownDuration) {
            when {
                playingVideo != null -> com.plaayoo.app.data.BingeStore.info(playingVideo)
                // Not in the library (e.g. shared from a chat app's cache): judge by name and length.
                controller.item != null && knownDuration -> runCatching {
                    com.plaayoo.app.data.MediaClassifier.classify(
                        com.plaayoo.app.data.MediaFacts(controller.item!!.title, "", "", st.durationMs),
                    )
                }.getOrNull()
                else -> null
            }
        }
        // Not tied to the video: if the next episode starts, the question stays until answered.
        var historyPrompt by remember { mutableStateOf<com.plaayoo.app.ui.library.SaveRequest?>(null) }
        LaunchedEffect(historyPrompt != null) { controller.holdAtEnd = historyPrompt != null }
        var historyHandled by remember(controller.item) { mutableStateOf(false) }
        val nearEnd = st.durationMs > 60_000 && (position >= st.durationMs * 0.9 || st.ended)
        LaunchedEffect(nearEnd, mediaInfo) {
            val info = mediaInfo ?: return@LaunchedEffect
            if (!nearEnd || historyHandled || info.kind == com.plaayoo.app.data.MediaKind.OTHER) return@LaunchedEffect
            historyHandled = true
            val saved = com.plaayoo.app.data.WatchHistory.find(info.key)
            if (saved != null) {
                com.plaayoo.app.data.WatchHistory.record(saved.name, saved.kind, info.key, info.episodeLabel)
                controller.show(info.episodeLabel?.let { "Logged $it of ${saved.name}" } ?: "Logged in watch history")
            } else if (settings.askHistory && com.plaayoo.app.data.WatchHistory.shouldAsk(info.key)) {
                historyPrompt = com.plaayoo.app.ui.library.SaveRequest(info.title, info.kind, info.key, info.episodeLabel)
            }
        }
        AnimatedVisibility(
            historyPrompt != null && !locked && sheet == null,
            Modifier.align(Alignment.TopEnd).windowInsetsPadding(controlInsets()).padding(top = 64.dp, end = 16.dp),
            enter = fadeIn(), exit = fadeOut(),
        ) {
            historyPrompt?.let { req ->
                HistoryPrompt(
                    req,
                    onSave = { name ->
                        com.plaayoo.app.data.WatchHistory.record(name, req.kind, req.key, req.episode)
                        historyPrompt = null
                        controller.show("Saved to watch history")
                    },
                    onDismiss = { com.plaayoo.app.data.WatchHistory.decline(req.key); historyPrompt = null },
                )
            }
        }

        val resumeLabel = controller.resumeLabel()
        AnimatedVisibility(
            resumeLabel != null && !locked,
            Modifier.align(Alignment.BottomStart).windowInsetsPadding(controlInsets()).padding(start = 16.dp, bottom = 112.dp),
            enter = fadeIn(), exit = fadeOut(),
        ) {
            Pill {
                Text(resumeLabel.orEmpty(), color = Color.White, fontSize = 13.sp)
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = { controller.startOver() }) {
                    Text("Start over", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
        }

        controller.fatalError?.let { err ->
            Column(
                Modifier.align(Alignment.Center).padding(32.dp)
                    .then(
                        if (settings.glassTheme) Modifier.overlaySurface(RoundedCornerShape(20.dp), true)
                        else Modifier.background(Color(0xE6202226), RoundedCornerShape(20.dp))
                    ).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Can't play this video", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Spacer(Modifier.height(6.dp))
                Text(err, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Row {
                    TextButton(onClick = { controller.switchEngine(EngineKind.VLC_SW) }) { Text("Try software decoder") }
                    TextButton(onClick = { activity.onBackPressedDispatcher.onBackPressed() }) { Text("Close") }
                }
            }
        }
    }

    sheet?.let { s ->
        PlayerSheets(
            sheet = s, state = st, controller = controller, activity = activity,
            onDismiss = { sheet = null; poke() },
            onNavigate = { sheet = it },
        )
    }
}

@Composable
private fun Controls(
    activity: PlayerActivity,
    controller: PlayerController,
    state: EngineState,
    position: Long,
    buffered: Long,
    showRemaining: Boolean,
    onToggleRemaining: () -> Unit,
    onTogglePlay: () -> Unit,
    onScrubStart: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    onLock: () -> Unit,
    onSheet: (PlayerSheet) -> Unit,
    onScale: () -> Unit,
) {
    val engine = controller.engine ?: return
    Box(Modifier.fillMaxSize()) {
        // Top bar
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
                .windowInsetsPadding(controlInsets())
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { activity.onBackPressedDispatcher.onBackPressed() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White) }
            Text(
                controller.item?.title?.substringBeforeLast('.').orEmpty(),
                Modifier.weight(1f),
                color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = { onSheet(PlayerSheet.DECODER) }) {
                Text(engine.kind.label, color = Color.White, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = { onSheet(PlayerSheet.AUDIO) }) { Icon(Icons.Rounded.Audiotrack, "Audio track", tint = Color.White) }
            IconButton(onClick = { onSheet(PlayerSheet.SUBTITLES) }) { Icon(Icons.Rounded.Subtitles, "Subtitles", tint = Color.White) }
            TextButton(onClick = { onSheet(PlayerSheet.SPEED) }) {
                Text("${trimSpeed(state.speed)}x", color = Color.White, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = { onSheet(PlayerSheet.MORE) }) { Icon(Icons.Rounded.MoreVert, "More", tint = Color.White) }
        }

        // Centre transport
        Row(
            Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            RoundButton(Icons.Rounded.SkipPrevious, "Previous", 48.dp, enabled = true) { controller.prev() }
            val playing = state.isPlaying || (state.playWhenReady && !state.ended)
            RoundButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/pause", 72.dp, emphasized = true) { onTogglePlay() }
            RoundButton(Icons.Rounded.SkipNext, "Next", 48.dp, enabled = controller.hasNext()) { controller.next() }
        }

        // Bottom bar
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                .windowInsetsPadding(controlInsets())
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatDuration(position), color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
                SeekBar(
                    position = position, buffered = buffered, duration = state.durationMs,
                    markA = controller.abStart, markB = controller.abEnd,
                    onScrubStart = onScrubStart, onScrub = onScrub, onScrubEnd = onScrubEnd,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (showRemaining) "-" + formatDuration((state.durationMs - position).coerceAtLeast(0)) else formatDuration(state.durationMs),
                    color = Color.White, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { onToggleRemaining() }.padding(horizontal = 6.dp),
                )
            }
            // Every button sits on the right, under the thumb when holding the phone one-handed.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                if (controller.abStart != null) {
                    TextButton(onClick = { controller.clearAb() }) {
                        Text(if (controller.abEnd != null) "A-B ✕" else "A… ✕", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                }
                if (controller.sleepAt != null || controller.sleepAfterVideo) {
                    IconButton(onClick = { onSheet(PlayerSheet.MORE) }) {
                        Icon(Icons.Rounded.Bedtime, "Sleep timer", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (activity.canPip()) {
                    IconButton(onClick = { activity.enterPip() }) { Icon(Icons.Rounded.PictureInPictureAlt, "Picture in picture", tint = Color.White) }
                }
                IconButton(onClick = onLock) { Icon(Icons.Rounded.LockOpen, "Lock", tint = Color.White) }
                IconButton(onClick = onScale) { Icon(Icons.Rounded.AspectRatio, "Scale", tint = Color.White) }
                val rotation = com.plaayoo.app.data.Prefs.settings.collectAsStateWithLifecycle().value.rotation
                IconButton(onClick = { activity.cycleRotation() }) {
                    Icon(
                        when (rotation) {
                            com.plaayoo.app.data.RotationMode.VIDEO -> Icons.Rounded.SmartDisplay
                            com.plaayoo.app.data.RotationMode.AUTO -> Icons.Rounded.ScreenRotation
                            com.plaayoo.app.data.RotationMode.LANDSCAPE -> Icons.Rounded.StayCurrentLandscape
                            com.plaayoo.app.data.RotationMode.PORTRAIT -> Icons.Rounded.StayCurrentPortrait
                        },
                        rotation.label, tint = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun RoundButton(
    icon: ImageVector, label: String, size: androidx.compose.ui.unit.Dp,
    enabled: Boolean = true, emphasized: Boolean = false, onClick: () -> Unit,
) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(if (emphasized) Color.White.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f), modifier = Modifier.size(size * 0.6f))
    }
}

@Composable
private fun Pill(content: @Composable () -> Unit) {
    Row(
        Modifier.overlaySurface(RoundedCornerShape(50), glassEnabled())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun TapSeekRipple(tapSeek: TapSeek?) {
    val alpha by animateFloatAsState(if (tapSeek != null) 1f else 0f, label = "ripple")
    if (alpha == 0f && tapSeek == null) return
    val side = tapSeek?.side ?: return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val left = side == Side.LEFT
        Box(
            Modifier
                .align(if (left) Alignment.CenterStart else Alignment.CenterEnd)
                .fillMaxHeight()
                .width(maxWidth * 0.36f)
                .clip(
                    if (left) RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)
                    else RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50)
                )
                .background(Color.White.copy(alpha = 0.10f * alpha)),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(if (left) Icons.Rounded.FastRewind else Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.size(36.dp))
                Text("${tapSeek.totalSec} seconds", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun HudView(hud: Hud?, modifier: Modifier) {
    when (hud) {
        null -> {}
        is Hud.Seek -> Column(
            modifier.overlaySurface(RoundedCornerShape(16.dp), glassEnabled()).padding(horizontal = 22.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(formatDuration(hud.target), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            val sign = if (hud.delta >= 0) "+" else "-"
            Text("[$sign${formatDuration(abs(hud.delta))}]", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
        }
        is Hud.Brightness -> LevelHud(Icons.Rounded.BrightnessMedium, hud.value, modifier)
        is Hud.Volume -> LevelHud(if (hud.value == 0f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, hud.value, modifier, max = 2f)
        is Hud.Zoom -> Box(modifier.overlaySurface(RoundedCornerShape(16.dp), glassEnabled()).padding(horizontal = 18.dp, vertical = 10.dp)) {
            Text("${(hud.value * 100).roundToInt()}%", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun LevelHud(icon: ImageVector, value: Float, modifier: Modifier, max: Float = 1f) {
    Row(
        modifier.overlaySurface(RoundedCornerShape(16.dp), glassEnabled()).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        val boosting = value > 1f
        Box(Modifier.width(140.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.25f))) {
            Box(
                Modifier.fillMaxWidth((value / max).coerceIn(0f, 1f)).fillMaxHeight()
                    .then(
                        if (boosting) Modifier.background(Color(0xFFFFB547))
                        else Modifier.background(com.plaayoo.app.ui.theme.accentGradient())
                    )
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            if (boosting) "Boost ${(value * 100).roundToInt()}%" else "${(value * 100).roundToInt()}",
            color = if (boosting) Color(0xFFFFB547) else Color.White, fontWeight = FontWeight.Bold,
            modifier = Modifier.width(if (boosting) 96.dp else 32.dp),
        )
    }
}

/**
 * Keep controls clear of the camera cutout and of where the navigation bar sits — even while
 * it's hidden: with 3-button navigation in landscape, that strip may not pass touches to the app.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun controlInsets(): WindowInsets =
    WindowInsets.displayCutout.union(WindowInsets.systemBarsIgnoringVisibility.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))

fun trimSpeed(s: Float): String = if (s % 1f == 0f) s.toInt().toString() else s.toString().trimEnd('0')

@Composable
private fun HistoryPrompt(req: com.plaayoo.app.ui.library.SaveRequest, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember(req) { mutableStateOf(req.name) }
    Column(
        Modifier.width(300.dp).overlaySurface(RoundedCornerShape(18.dp), glassEnabled()).padding(16.dp),
    ) {
        Text(
            if (req.kind == com.plaayoo.app.data.MediaKind.EPISODE) "Keep track of this series?" else "Finished? Save it to your history",
            color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp,
        )
        Spacer(Modifier.height(8.dp))
        androidx.compose.material3.OutlinedTextField(
            value = name, onValueChange = { name = it }, singleLine = true,
            label = { Text("Name") },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words,
                imeAction = androidx.compose.ui.text.input.ImeAction.Done,
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { if (name.isNotBlank()) onSave(name) }),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text("Not now", color = Color.White.copy(alpha = 0.8f)) }
            TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) {
                Text("Save", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
    }
}
