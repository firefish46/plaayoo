package com.plaayoo.app.player

import androidx.compose.runtime.Immutable
import kotlin.math.ln

/** A 5-band equalizer, independent of which engine plays. Gains in dB (-12..+12). */
@Immutable
data class EqSettings(
    val enabled: Boolean = false,
    val preset: String = "Flat",
    val gains: List<Float> = List(EQ_BANDS_HZ.size) { 0f },
)

val EQ_BANDS_HZ = listOf(60f, 230f, 910f, 3_600f, 14_000f)

val EQ_PRESETS: Map<String, List<Float>> = linkedMapOf(
    "Flat" to listOf(0f, 0f, 0f, 0f, 0f),
    "Bass boost" to listOf(7f, 4f, 0f, 0f, 0f),
    "Vocal" to listOf(-2f, 0f, 4f, 3f, 0f),
    "Movie" to listOf(4f, 1f, 2f, 3f, 2f),
    "Rock" to listOf(5f, 2f, -2f, 3f, 5f),
    "Pop" to listOf(-1f, 2f, 4f, 2f, -1f),
    "Classical" to listOf(4f, 2f, -1f, 2f, 4f),
    "Treble boost" to listOf(0f, 0f, 0f, 4f, 7f),
    "Night (soft)" to listOf(-3f, 0f, 2f, 1f, -3f),
)

/**
 * Gain at [hz] from the 5 control bands, interpolated on a log-frequency scale — used to map
 * our bands onto however many bands the device (Android Equalizer) or VLC (10 bands) has.
 */
fun eqGainAt(gains: List<Float>, hz: Float): Float {
    val f = ln(hz.coerceAtLeast(1f))
    val pts = EQ_BANDS_HZ.map { ln(it) }
    if (f <= pts.first()) return gains.first()
    if (f >= pts.last()) return gains.last()
    val i = pts.indexOfLast { it <= f }
    val t = (f - pts[i]) / (pts[i + 1] - pts[i])
    return gains[i] + (gains[i + 1] - gains[i]) * t
}

/** Subtitle look. [sizeScale] 1.0 = default size. */
@Immutable
data class SubtitleStyle(
    val sizeScale: Float = 1f,
    val color: Int = 0xFFFFFFFF.toInt(),
    val background: Boolean = false,
)

val SUBTITLE_COLORS = listOf(
    "White" to 0xFFFFFFFF.toInt(),
    "Yellow" to 0xFFFFE14D.toInt(),
    "Cyan" to 0xFF5CE1E6.toInt(),
    "Green" to 0xFF7CF29C.toInt(),
)
