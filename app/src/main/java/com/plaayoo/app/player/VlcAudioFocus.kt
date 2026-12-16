package com.plaayoo.app.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

/** Audio focus for the VLC engine: pause for calls/other apps, duck-free resume afterwards. */
class VlcAudioFocus(context: Context, private val engine: () -> PlayerEngine?) {
    private val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var held = false
    private var pausedByFocus = false

    private val listener = AudioManager.OnAudioFocusChangeListener { change ->
        val e = engine() ?: return@OnAudioFocusChangeListener
        if (e.kind == EngineKind.EXO) return@OnAudioFocusChangeListener
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> { held = false; pausedByFocus = false; e.pause() }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (e.state.value.isPlaying) { pausedByFocus = true; e.pause() }
            }
            AudioManager.AUDIOFOCUS_GAIN -> if (pausedByFocus) { pausedByFocus = false; e.play() }
        }
    }

    private val request: AudioFocusRequest? = if (Build.VERSION.SDK_INT >= 26) {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
            )
            .setOnAudioFocusChangeListener(listener)
            .build()
    } else null

    fun request() {
        if (held) return
        held = if (Build.VERSION.SDK_INT >= 26) {
            am.requestAudioFocus(request!!) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) ==
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    fun abandon() {
        if (!held) return
        held = false
        if (Build.VERSION.SDK_INT >= 26) am.abandonAudioFocusRequest(request!!)
        else @Suppress("DEPRECATION") am.abandonAudioFocus(listener)
    }
}
