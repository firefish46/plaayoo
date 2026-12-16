package com.plaayoo.app.player

import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import kotlin.math.log10
import kotlin.math.roundToInt

/** Volume boost and equalizer for ExoPlayer, attached to the player's own audio session. */
class ExoAudioEffects(private val sessionId: Int) {
    private var enhancer: LoudnessEnhancer? = null
    private var equalizer: Equalizer? = null

    /** [gain] 1.0 = normal, 2.0 = +100 % (about +6 dB). */
    fun setBoost(gain: Float) {
        if (gain <= 1.001f) {
            enhancer?.enabled = false
            return
        }
        val e = enhancer ?: runCatching { LoudnessEnhancer(sessionId) }.getOrNull()?.also { enhancer = it } ?: return
        runCatching {
            e.setTargetGain((2000 * log10(gain)).roundToInt())
            e.enabled = true
        }
    }

    fun setEqualizer(eq: EqSettings) {
        if (!eq.enabled) {
            equalizer?.let { runCatching { it.enabled = false } }
            return
        }
        val e = equalizer ?: runCatching { Equalizer(0, sessionId) }.getOrNull()?.also { equalizer = it } ?: return
        runCatching {
            val range = e.bandLevelRange // millibels
            for (b in 0 until e.numberOfBands) {
                val hz = e.getCenterFreq(b.toShort()) / 1000f
                val mb = (eqGainAt(eq.gains, hz) * 100).roundToInt().coerceIn(range[0].toInt(), range[1].toInt())
                e.setBandLevel(b.toShort(), mb.toShort())
            }
            e.enabled = true
        }
    }

    fun release() {
        runCatching { enhancer?.release() }
        runCatching { equalizer?.release() }
        enhancer = null
        equalizer = null
    }
}
