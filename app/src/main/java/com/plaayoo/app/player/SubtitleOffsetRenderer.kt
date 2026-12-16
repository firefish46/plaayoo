package com.plaayoo.app.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer

/** Shared, live-adjustable subtitle delay (positive = subtitles appear later). */
class SubtitleDelay {
    @Volatile var delayUs: Long = 0
}

/**
 * ExoPlayer has no subtitle-delay setting, so the text renderer is wrapped and given a
 * shifted clock: it picks the cues for (playback time − delay).
 */
@OptIn(UnstableApi::class)
class SubtitleOffsetRenderer(delegate: Renderer, private val delay: SubtitleDelay) : ForwardingRenderer(delegate) {
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        super.render(positionUs - delay.delayUs, elapsedRealtimeUs)
    }

    override fun resetPosition(positionUs: Long, sampleStreamIsResetToKeyFrame: Boolean) {
        super.resetPosition(positionUs - delay.delayUs, sampleStreamIsResetToKeyFrame)
    }
}
