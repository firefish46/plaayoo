package com.plaayoo.app.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Media session + notification for background audio. Bound by the player screen while
 * "Background play" is on; Media3 promotes it to a foreground service while audio plays.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var sessionPlayer: EngineSessionPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val playingListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = holdLocks(isPlaying)
    }

    override fun onCreate() {
        super.onCreate()
        val controller = PlaybackHolder.controller ?: run { stopSelf(); return }
        val player = EngineSessionPlayer(controller).also { it.addListener(playingListener) }
        sessionPlayer = player
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, PlayerActivity::class.java).setAction(PlayerActivity.ACTION_RESUME),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player).setSessionActivity(open).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** Swiping the app away from recents while paused ends playback; while playing it continues. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val playing = PlaybackHolder.controller?.engine?.state?.value?.isPlaying == true
        if (!playing) {
            PlaybackHolder.release(this)
            stopSelf()
        }
    }

    override fun onDestroy() {
        holdLocks(false)
        session?.release()
        sessionPlayer?.removeListener(playingListener)
        sessionPlayer?.release()
        session = null
        sessionPlayer = null
        super.onDestroy()
    }

    /** Keeps the CPU (and Wi-Fi, for network streams) awake while audio plays with the screen off. */
    private fun holdLocks(on: Boolean) {
        if (on) {
            if (wakeLock == null) {
                wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "plaayoo:playback")
                    .apply { setReferenceCounted(false) }
            }
            if (wifiLock == null) {
                @Suppress("DEPRECATION")
                wifiLock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                    .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "plaayoo:stream")
                    .apply { setReferenceCounted(false) }
            }
            wakeLock?.acquire(6 * 60 * 60 * 1000L)
            wifiLock?.acquire()
        } else {
            wakeLock?.takeIf { it.isHeld }?.release()
            wifiLock?.takeIf { it.isHeld }?.release()
        }
    }
}
