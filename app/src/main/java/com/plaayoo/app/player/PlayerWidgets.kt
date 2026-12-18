package com.plaayoo.app.player

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.sp
import com.plaayoo.app.ui.theme.glassEnabled
import com.plaayoo.app.ui.theme.overlaySurface
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.CloudDownload
import com.plaayoo.app.ui.theme.AppSheet
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.ui.Alignment
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plaayoo.app.data.formatDuration
import com.plaayoo.app.ui.library.SwitchRow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.plaayoo.app.ui.library.RadioRow
import com.plaayoo.app.ui.library.SheetAction

/** Thin seek bar with a large touch area; drags report positions continuously. */
@Composable
fun SeekBar(
    position: Long,
    buffered: Long,
    duration: Long,
    markA: Long? = null,
    markB: Long? = null,
    onScrubStart: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val accent = MaterialTheme.colorScheme.primary
    val thumb by animateDpAsState(if (dragging) 9.dp else 6.dp, label = "thumb")
    val fraction = when {
        dragging -> dragFraction
        duration > 0 -> (position.toFloat() / duration).coerceIn(0f, 1f)
        else -> 0f
    }
    val bufFraction = if (duration > 0) (buffered.toFloat() / duration).coerceIn(0f, 1f) else 0f

    Canvas(
        modifier
            .height(36.dp)
            .pointerInput(duration) {
                if (duration <= 0) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    dragging = true
                    dragFraction = (down.position.x / size.width).coerceIn(0f, 1f)
                    onScrubStart()
                    onScrub((dragFraction * duration).toLong())
                    var lastScrub = System.nanoTime()
                    try {
                        drag(down.id) { change ->
                            change.consume()
                            dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                            val now = System.nanoTime()
                            if (now - lastScrub > 80_000_000L) { onScrub((dragFraction * duration).toLong()); lastScrub = now }
                        }
                    } finally {
                        // Also runs if the controls hide mid-drag, so scrubbing always ends cleanly.
                        dragging = false
                        onScrubEnd((dragFraction * duration).toLong())
                    }
                }
            },
    ) {
        val h = 3.dp.toPx()
        val y = size.height / 2
        val r = CornerRadius(h / 2)
        drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(0f, y - h / 2), Size(size.width, h), r)
        drawRoundRect(Color.White.copy(alpha = 0.45f), Offset(0f, y - h / 2), Size(size.width * bufFraction, h), r)
        if (markA != null && duration > 0) {
            val ax = size.width * (markA.toFloat() / duration).coerceIn(0f, 1f)
            val bx = markB?.let { size.width * (it.toFloat() / duration).coerceIn(0f, 1f) }
            if (bx != null) drawRect(Color(0x66DDEFA2), Offset(ax, y - h * 1.5f), Size(bx - ax, h * 3))
            drawRect(Color(0xFFDDEFA2), Offset(ax - 1.dp.toPx(), y - 7.dp.toPx()), Size(2.dp.toPx(), 14.dp.toPx()))
            if (bx != null) drawRect(Color(0xFFDDEFA2), Offset(bx - 1.dp.toPx(), y - 7.dp.toPx()), Size(2.dp.toPx(), 14.dp.toPx()))
        }
        // Gradient spans the whole bar, so the colour under the playhead shows how far in you are.
        drawRoundRect(com.plaayoo.app.ui.theme.accentGradient(size.width), Offset(0f, y - h / 2), Size(size.width * fraction, h), r)
        drawCircle(accent, thumb.toPx(), Offset(size.width * fraction, y))
    }
}

private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerSheets(
    sheet: PlayerSheet,
    state: EngineState,
    controller: PlayerController,
    activity: PlayerActivity,
    onDismiss: () -> Unit,
    onNavigate: (PlayerSheet) -> Unit,
) {
    val engine = controller.engine ?: return
    val settings by com.plaayoo.app.data.Prefs.settings.collectAsStateWithLifecycle()
    // No blur behind player sheets: the video stays visible while you adjust things.
    AppSheet(onDismiss = onDismiss, blurBehind = false, maxWidth = 560.dp) {
            when (sheet) {
                PlayerSheet.AUDIO -> {
                    Title("Audio track")
                    if (state.audioTracks.isEmpty()) Empty("No audio tracks")
                    state.audioTracks.forEach { t ->
                        RadioRow(t.label, t.selected) { controller.selectAudio(t); onDismiss() }
                    }
                }
                PlayerSheet.SUBTITLES -> {
                    Title("Subtitles")
                    RadioRow("Off", state.subtitlesOff) { controller.selectSubtitle(null); onDismiss() }
                    state.subtitleTracks.forEach { t ->
                        RadioRow(t.label, t.selected && !state.subtitlesOff) { controller.selectSubtitle(t); onDismiss() }
                    }
                    SheetAction(Icons.Rounded.FileOpen, "Load subtitle file (SRT, ASS, VTT…)") {
                        onDismiss(); activity.pickSubtitleFile()
                    }
                    SheetAction(Icons.Rounded.CloudDownload, "Download subtitles online") {
                        onNavigate(PlayerSheet.ONLINE_SUBTITLES)
                    }
                    SheetAction(Icons.Rounded.FormatSize, "Subtitle size & colour") { onNavigate(PlayerSheet.SUBTITLE_STYLE) }
                    Label("Subtitle delay")
                    // Five equal cells: fits a portrait phone without wrapping text.
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val d = controller.subtitleDelayMs
                        DelayButton("−0.5", Modifier.weight(1f)) { controller.setSubtitleDelay(d - 500) }
                        DelayButton("−0.1", Modifier.weight(1f)) { controller.setSubtitleDelay(d - 100) }
                        Text(
                            (if (d > 0) "+" else "") + String.format(java.util.Locale.US, "%.1fs", d / 1000f),
                            fontWeight = FontWeight.Bold, maxLines = 1,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.weight(1.1f).clickable { controller.setSubtitleDelay(0) }.padding(vertical = 10.dp),
                        )
                        DelayButton("+0.1", Modifier.weight(1f)) { controller.setSubtitleDelay(d + 100) }
                        DelayButton("+0.5", Modifier.weight(1f)) { controller.setSubtitleDelay(d + 500) }
                    }
                    Hint("+ shows subtitles later, − earlier. Tap the value to reset.")
                }
                PlayerSheet.SUBTITLE_STYLE -> {
                    val style = settings.subtitleStyle
                    Title("Subtitle style")
                    Label("Size")
                    ChipRow(SUB_SIZES.map { it.first }, SUB_SIZES.indexOfFirst { it.second == style.sizeScale }) { i ->
                        controller.setSubtitleStyle(style.copy(sizeScale = SUB_SIZES[i].second))
                    }
                    Label("Colour")
                    ChipRow(SUBTITLE_COLORS.map { it.first }, SUBTITLE_COLORS.indexOfFirst { it.second == style.color }) { i ->
                        controller.setSubtitleStyle(style.copy(color = SUBTITLE_COLORS[i].second))
                    }
                    SwitchRow("Dark box behind text", style.background) { on ->
                        controller.setSubtitleStyle(style.copy(background = on))
                    }
                }
                PlayerSheet.MORE -> {
                    Title("More")
                    SwitchRow(
                        "Background play", settings.backgroundPlay,
                        "Keep audio playing when you lock the screen or switch apps",
                    ) { on -> activity.setBackgroundPlay(on) }
                    Label("Volume boost  ${(controller.boost * 100).toInt()}%")
                    Slider(
                        value = controller.boost,
                        onValueChange = { controller.setVolumeBoost(it) },
                        valueRange = 1f..2f,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    Hint("Tip: swipe up on the right side past 100 % to boost.")
                    SheetAction(Icons.Rounded.GraphicEq, "Equalizer" + if (settings.equalizer.enabled) " · ${settings.equalizer.preset}" else " · off") {
                        onNavigate(PlayerSheet.EQUALIZER)
                    }
                    Label("A-B repeat")
                    Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val a = controller.abStart
                        val b = controller.abEnd
                        FilledTonalButton(onClick = { controller.setAbPoint() }) {
                            Text(when { a == null -> "Set A here"; b == null -> "Set B here"; else -> "Clear" })
                        }
                        Text(
                            when {
                                a == null -> "Loop a part of the video"
                                b == null -> "A = ${formatDuration(a)}"
                                else -> "${formatDuration(a)} – ${formatDuration(b)}"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Label(
                        "Sleep timer" + (controller.sleepAt?.let { at ->
                            val min = ((at - android.os.SystemClock.elapsedRealtime()) / 60_000).coerceAtLeast(0) + 1
                            " · $min min left"
                        } ?: if (controller.sleepAfterVideo) " · end of video" else "")
                    )
                    val sleepOptions = listOf("Off", "15 min", "30 min", "45 min", "60 min", "End of video")
                    val sleepSel = when {
                        controller.sleepAfterVideo -> 5
                        controller.sleepAt == null -> 0
                        else -> -1
                    }
                    ChipRow(sleepOptions, sleepSel) { i ->
                        when (i) {
                            0 -> controller.setSleepTimer(null)
                            5 -> controller.setSleepAfterVideo()
                            else -> controller.setSleepTimer(i * 15)
                        }
                    }
                }
                PlayerSheet.EQUALIZER -> {
                    val eq = settings.equalizer
                    Title("Equalizer")
                    SwitchRow("Enabled", eq.enabled) { on -> controller.setEqualizer(eq.copy(enabled = on)) }
                    ChipRow(EQ_PRESETS.keys.toList(), EQ_PRESETS.keys.indexOf(eq.preset)) { i ->
                        val name = EQ_PRESETS.keys.elementAt(i)
                        controller.setEqualizer(EqSettings(enabled = true, preset = name, gains = EQ_PRESETS.getValue(name)))
                    }
                    EQ_BANDS_HZ.forEachIndexed { b, hz ->
                        Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (hz >= 1000) "${(hz / 1000).let { if (it % 1f == 0f) it.toInt().toString() else it.toString() }}k" else "${hz.toInt()}",
                                Modifier.width(44.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Slider(
                                value = eq.gains[b],
                                onValueChange = { v ->
                                    val g = eq.gains.toMutableList().also { it[b] = v }
                                    controller.setEqualizer(eq.copy(enabled = true, preset = "Custom", gains = g))
                                },
                                valueRange = -12f..12f,
                                modifier = Modifier.weight(1f),
                            )
                            Text(String.format(java.util.Locale.US, "%+.0f dB", eq.gains[b]), Modifier.width(56.dp))
                        }
                    }
                }
                PlayerSheet.SPEED -> {
                    Title("Playback speed")
                    FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SPEEDS.forEach { s ->
                            FilterChip(
                                selected = state.speed == s,
                                onClick = { controller.setSpeed(s) },
                                label = { Text("${trimSpeed(s)}x") },
                            )
                        }
                    }
                }
                PlayerSheet.DECODER -> {
                    Title("Decoder")
                    RadioRow("HW — ExoPlayer", engine.kind == EngineKind.EXO, "Hardware decoding. Smoothest, best battery.") {
                        controller.switchEngine(EngineKind.EXO); onDismiss()
                    }
                    RadioRow("VLC HW", engine.kind == EngineKind.VLC_HW, "VLC engine with hardware acceleration. Plays more formats.") {
                        controller.switchEngine(EngineKind.VLC_HW); onDismiss()
                    }
                    RadioRow("VLC SW", engine.kind == EngineKind.VLC_SW, "Pure software decoding. Plays almost anything.") {
                        controller.switchEngine(EngineKind.VLC_SW); onDismiss()
                    }
                }
                PlayerSheet.ONLINE_SUBTITLES -> OnlineSubtitlesContent(controller, activity, onDismiss, onNavigate)
            }
    }
}

@Composable
private fun DelayButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, modifier = modifier,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp, vertical = 8.dp),
    ) { Text(label, maxLines = 1) }
}

private val SUB_SIZES = listOf("S" to 0.8f, "M" to 1f, "L" to 1.25f, "XL" to 1.5f, "XXL" to 1.8f)

@Composable
private fun Label(text: String) {
    Text(
        text, Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text, Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { i, label ->
            FilterChip(selected = i == selected, onClick = { onSelect(i) }, label = { Text(label) })
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(
        text, Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun Empty(text: String) {
    Box(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Locked-screen unlock: drag the lock knob to the end of the track. A slide can't happen by
 * accident the way a tap can (pocket, palm, a kid's hand).
 */
@Composable
fun SwipeToUnlock(onUnlock: () -> Unit, onInteract: () -> Unit, modifier: Modifier = Modifier) {
    val trackWidth = 232.dp
    val knob = 52.dp
    val inset = 4.dp
    val density = androidx.compose.ui.platform.LocalDensity.current
    val maxPx = with(density) { (trackWidth - knob - inset * 2).toPx() }
    val offset = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val fraction = (offset.value / maxPx).coerceIn(0f, 1f)
    Box(
        modifier.width(trackWidth).height(knob + inset * 2)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .overlaySurface(androidx.compose.foundation.shape.CircleShape, glassEnabled()),
    ) {
        Text(
            "Slide to unlock  ›››",
            Modifier.align(Alignment.Center).padding(start = knob * 0.8f).graphicsLayer { alpha = 1f - fraction },
            color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.Medium,
        )
        Box(
            Modifier.padding(inset)
                .offset { androidx.compose.ui.unit.IntOffset(offset.value.roundToInt(), 0) }
                .size(knob)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(com.plaayoo.app.ui.theme.accentGradient())
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { onInteract() },
                        onDragEnd = {
                            scope.launch {
                                if (offset.value > maxPx * 0.85f) {
                                    offset.animateTo(maxPx)
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    onUnlock()
                                } else offset.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.6f))
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } },
                    ) { change, dx ->
                        change.consume()
                        onInteract()
                        scope.launch { offset.snapTo((offset.value + dx).coerceIn(0f, maxPx)) }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (fraction > 0.85f) Icons.Rounded.LockOpen else Icons.Rounded.Lock, "Slide to unlock",
                tint = com.plaayoo.app.ui.theme.OnAccent,
            )
        }
    }
}
