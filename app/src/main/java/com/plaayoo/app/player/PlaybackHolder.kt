package com.plaayoo.app.player

import android.content.Context
import android.content.Intent

/**
 * Keeps the one active [PlayerController] at app level, so playback can continue in the
 * background after the player screen is gone (background audio, notification controls).
 */
object PlaybackHolder {
    var controller: PlayerController? = null
        private set

    fun obtain(context: Context): PlayerController =
        controller ?: PlayerController(context.applicationContext).also { controller = it }

    /** Stops playback completely: releases the engine and the media notification. */
    fun release(context: Context) {
        controller?.release()
        controller = null
        context.applicationContext.stopService(Intent(context.applicationContext, PlaybackService::class.java))
    }
}
