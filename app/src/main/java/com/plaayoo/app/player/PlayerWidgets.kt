package com.plaayoo.app.player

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
        drawRoundRect(accent, Offset(0f, y - h / 2), Size(size.width * fraction, h), r)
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
) {
    val engine = controller.engine ?: return
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = 560.dp,
    ) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp).verticalScroll(rememberScrollState())) {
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
            }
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
