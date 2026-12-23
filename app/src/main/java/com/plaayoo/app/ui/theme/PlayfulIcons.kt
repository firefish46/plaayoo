package com.plaayoo.app.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class PlayfulIcon { SEARCH, GRID, LIST, SORT, HELP, SETTINGS, PLAY, FOLDER, BINGE, HISTORY }

/**
 * Hand-drawn stroke icons (outline by default) that react with a small animation when
 * tapped, and pop in one after another when the screen opens.
 */
@Composable
fun PlayfulToolButton(
    icon: PlayfulIcon,
    label: String,
    index: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Drawn on a glowing gradient chip (used for Binge while it's on). */
    highlighted: Boolean = false,
) {
    val tap = remember { Animatable(1f) }
    val entrance = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        delay(60L * index)
        entrance.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow))
    }
    val color = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = ripple()) {
                scope.launch { tap.snapTo(0f); tap.animateTo(1f, tween(520)) }
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val t = tap.value
        val bounce = sin(PI * t).toFloat() * (1f - t) // 0 at rest
        PlayfulIconCanvas(
            icon, if (highlighted) OnAccent else color, if (highlighted) Color(0xFF0E5A00) else accent, t, 26.dp,
            Modifier
                .then(
                    if (highlighted) Modifier.drawBehind {
                        drawRoundRect(
                            androidx.compose.ui.graphics.Brush.linearGradient(AccentGradientColors),
                            topLeft = Offset(-size.width * 0.28f, -size.height * 0.16f),
                            size = Size(size.width * 1.56f, size.height * 1.32f),
                            cornerRadius = CornerRadius(size.height * 0.66f),
                        )
                    } else Modifier
                )
                .graphicsLayer {
                val e = entrance.value
                scaleX = e * (1f + 0.22f * bounce); scaleY = e * (1f + 0.22f * bounce)
                alpha = e.coerceIn(0f, 1f)
            },
        )
        Spacer(Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** [t] is the tap animation: 1 at rest, runs 0 → 1 after a tap. */
@Composable
fun PlayfulIconCanvas(icon: PlayfulIcon, color: Color, accent: Color, t: Float, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val wave = sin(2 * PI * t).toFloat() * (1f - t)
        when (icon) {
            PlayfulIcon.SEARCH -> rotate(-22f * wave, Offset(s * 0.42f, s * 0.42f)) {
                drawCircle(color, s * 0.27f, Offset(s * 0.42f, s * 0.42f), style = stroke)
                drawLine(color, Offset(s * 0.62f, s * 0.62f), Offset(s * 0.86f, s * 0.86f), stroke.width, StrokeCap.Round)
                // A little sparkle in the lens.
                drawArc(accent, 200f, 70f, false, Offset(s * 0.25f, s * 0.25f), Size(s * 0.34f, s * 0.34f), style = Stroke(s * 0.06f, cap = StrokeCap.Round))
            }
            PlayfulIcon.GRID -> {
                val g = s * 0.1f + s * 0.04f * wave
                val c = (s - 3 * g) / 2
                for (i in 0..1) for (j in 0..1) {
                    drawRoundRect(
                        if (i == 0 && j == 0) accent else color,
                        Offset(g + i * (c + g), g + j * (c + g)), Size(c, c), CornerRadius(c * 0.3f), style = stroke,
                    )
                }
            }
            PlayfulIcon.LIST -> for (r in 0..2) {
                val y = s * (0.25f + r * 0.25f)
                val shift = s * 0.06f * sin(2 * PI * (t + r * 0.15f)).toFloat() * (1f - t)
                drawCircle(if (r == 0) accent else color, s * 0.045f, Offset(s * 0.16f + shift, y))
                drawLine(color, Offset(s * 0.32f + shift, y), Offset(s * 0.88f, y), stroke.width, StrokeCap.Round)
            }
            PlayfulIcon.SORT -> {
                // Bars swap lengths while animating, settling back into order.
                val lens = floatArrayOf(0.7f, 0.5f, 0.3f)
                for (r in 0..2) {
                    val target = lens[2 - r]
                    val len = lens[r] + (target - lens[r]) * sin(PI * t).toFloat()
                    val y = s * (0.26f + r * 0.24f)
                    drawLine(if (r == 0) accent else color, Offset(s * 0.14f, y), Offset(s * (0.14f + len), y), stroke.width, StrokeCap.Round)
                }
            }
            PlayfulIcon.HELP -> translate(top = -s * 0.12f * sin(PI * t).toFloat() * (1f - t * 0.5f)) {
                drawCircle(color, s * 0.4f, center, style = stroke)
                val p = Path().apply {
                    moveTo(s * 0.38f, s * 0.38f)
                    cubicTo(s * 0.38f, s * 0.24f, s * 0.62f, s * 0.24f, s * 0.62f, s * 0.38f)
                    cubicTo(s * 0.62f, s * 0.48f, s * 0.5f, s * 0.48f, s * 0.5f, s * 0.58f)
                }
                drawPath(p, accent, style = stroke)
                drawCircle(accent, s * 0.045f, Offset(s * 0.5f, s * 0.71f))
            }
            PlayfulIcon.SETTINGS -> rotate(90f * t) { // 8 spokes: identical every 45°, so it ends where it started
                gear(color, accent, s, stroke)
            }
            PlayfulIcon.FOLDER -> {
                // Outline version of the plaayoo folder: two stacked "files" above a card with a play mark.
                val lift = s * 0.05f * sin(PI * t).toFloat()
                drawLine(color, Offset(s * 0.3f, s * 0.08f - lift), Offset(s * 0.7f, s * 0.08f - lift), stroke.width, StrokeCap.Round)
                drawLine(color, Offset(s * 0.2f, s * 0.21f - lift * 0.5f), Offset(s * 0.8f, s * 0.21f - lift * 0.5f), stroke.width, StrokeCap.Round)
                drawRoundRect(color, Offset(s * 0.06f, s * 0.33f), Size(s * 0.88f, s * 0.6f), CornerRadius(s * 0.1f), style = stroke)
                rotate(-10f * wave, Offset(s * 0.52f, s * 0.63f)) {
                    val p = Path().apply {
                        moveTo(s * 0.42f, s * 0.5f); lineTo(s * 0.64f, s * 0.63f); lineTo(s * 0.42f, s * 0.76f); close()
                    }
                    drawPath(p, accent, style = Stroke(stroke.width * 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            PlayfulIcon.BINGE -> {
                // Popcorn bucket: kernels hop when tapped.
                val hop = s * 0.09f * sin(PI * t).toFloat()
                val bucket = Path().apply {
                    moveTo(s * 0.2f, s * 0.44f); lineTo(s * 0.8f, s * 0.44f)
                    lineTo(s * 0.7f, s * 0.92f); lineTo(s * 0.3f, s * 0.92f); close()
                }
                drawPath(bucket, color, style = stroke)
                drawLine(accent, Offset(s * 0.42f, s * 0.5f), Offset(s * 0.44f, s * 0.86f), stroke.width * 0.8f, StrokeCap.Round)
                drawLine(accent, Offset(s * 0.58f, s * 0.5f), Offset(s * 0.56f, s * 0.86f), stroke.width * 0.8f, StrokeCap.Round)
                val r = s * 0.12f
                for ((i, cx) in listOf(0.31f, 0.5f, 0.69f).withIndex()) {
                    val cy = s * (if (i == 1) 0.27f else 0.35f) - hop * (if (i == 1) 1.4f else 0.8f)
                    drawArc(color, 160f, 220f, false, Offset(s * cx - r, cy - r), Size(r * 2, r * 2), style = stroke)
                }
            }
            PlayfulIcon.HISTORY -> {
                // Clock with a rewind arrow; the hand sweeps back when tapped.
                val c = Offset(s / 2, s / 2)
                drawArc(color, -60f, 300f, false, Offset(s * 0.12f, s * 0.12f), Size(s * 0.76f, s * 0.76f), style = stroke)
                val tip = Offset(s * 0.69f, s * 0.17f)
                drawLine(color, tip, Offset(tip.x + s * 0.13f, tip.y + s * 0.02f), stroke.width, StrokeCap.Round)
                drawLine(color, tip, Offset(tip.x + s * 0.01f, tip.y + s * 0.13f), stroke.width, StrokeCap.Round)
                rotate(-360f * t, c) {
                    drawLine(accent, c, Offset(c.x, s * 0.29f), stroke.width, StrokeCap.Round)
                }
                drawLine(accent, c, Offset(s * 0.64f, s * 0.6f), stroke.width, StrokeCap.Round)
            }
            PlayfulIcon.PLAY -> {
                val p = Path().apply {
                    moveTo(s * 0.32f, s * 0.22f); lineTo(s * 0.8f, s * 0.5f); lineTo(s * 0.32f, s * 0.78f); close()
                }
                drawPath(p, color, style = stroke)
            }
        }
    }
}

private fun DrawScope.gear(color: Color, accent: Color, s: Float, stroke: Stroke) {
    val c = Offset(s / 2, s / 2)
    drawCircle(color, s * 0.27f, c, style = stroke)
    drawCircle(accent, s * 0.09f, c, style = Stroke(stroke.width * 0.9f))
    for (k in 0 until 8) {
        val a = k * PI / 4
        val inner = s * 0.31f
        val outer = s * 0.44f
        drawLine(
            color,
            Offset(c.x + (cos(a) * inner).toFloat(), c.y + (sin(a) * inner).toFloat()),
            Offset(c.x + (cos(a) * outer).toFloat(), c.y + (sin(a) * outer).toFloat()),
            stroke.width, StrokeCap.Round,
        )
    }
}
