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
        val controller = PlaybackHolder.controller ?: run {
            // Started by a headset/Bluetooth play button after the app was closed: there's
            // nothing to resume. Android requires startForeground() before stopping a service
            // started with startForegroundService(), or the app crashes.
            startForegroundBriefly()
            stopSelf()
            return
        }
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

    private fun startForegroundBriefly() {
        val channel = "playback"
        val nm = getSystemService(android.app.NotificationManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(channel) == null) {
            nm.createNotificationChannel(
                android.app.NotificationChannel(channel, "Playback", android.app.NotificationManager.IMPORTANCE_LOW)
            )
        }
        val n = androidx.core.app.NotificationCompat.Builder(this, channel)
            .setSmallIcon(com.plaayoo.app.R.drawable.ic_launcher_foreground)
            .setContentTitle("plaayoo")
            .setSilent(true)
            .build()
        runCatching {
            androidx.core.app.ServiceCompat.startForeground(
                this, 1002, n,
                if (android.os.Build.VERSION.SDK_INT >= 29) android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
            )
            androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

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
