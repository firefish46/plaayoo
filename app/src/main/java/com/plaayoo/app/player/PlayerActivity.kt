package com.plaayoo.app.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.plaayoo.app.ui.theme.PlaayooTheme

class PlayerActivity : ComponentActivity() {

    lateinit var controller: PlayerController
        private set
    var inPip by mutableStateOf(false)
        private set
    private val audio by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    private val pickSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            controller.addExternalSubtitle(uri)
            controller.show("Subtitle loaded")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()
        volumeControlStream = AudioManager.STREAM_MUSIC

        // The player has its own task (for picture-in-picture), so on Back bring the library's
        // task forward. Using the launcher intent + SINGLE_TOP reuses the existing library
        // exactly where it was (the folder the video came from) instead of opening a new one.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (fromApp) {
                    val folder = controller.item?.uri?.let { com.plaayoo.app.data.MediaRepository.library.value.videoByUri[it]?.folderId }
                    packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                        // Only used if the library was closed and has to start fresh.
                        if (folder != null) launch.putExtra(com.plaayoo.app.MainActivity.EXTRA_OPEN_FOLDER, folder)
                        startActivity(launch)
                    }
                }
                finish()
            }
        })
        controller = PlaybackHolder.obtain(this)
        controller.onFinished = { finish() }
        handleIntent(intent)

        setContent {
            PlaayooTheme(dark = true) {
                PlayerScreen(activity = this, controller = controller)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Videos shared to plaayoo: EXTRA_STREAM (one or many), or a ClipData list. */
    private fun sharedStreams(intent: Intent): List<Uri> {
        val out = mutableListOf<Uri>()
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)?.let(out::add)
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)?.let(out::addAll)
        } else {
            @Suppress("DEPRECATION")
            when (val x = intent.extras?.get(Intent.EXTRA_STREAM)) {
                is Uri -> out += x
                is ArrayList<*> -> out += x.filterIsInstance<Uri>()
            }
        }
        intent.clipData?.let { c -> for (i in 0 until c.itemCount) c.getItemAt(i).uri?.let(out::add) }
        // A shared link (e.g. a video URL from a browser).
        if (out.isEmpty()) intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let { out += Uri.parse(it) }
        return out.distinct()
    }

    /** Opened from inside plaayoo (library, network, notification), not by another app. */
    private var fromApp = false

    private fun handleIntent(intent: Intent) {
        fromApp = intent.getBooleanExtra(EXTRA_FROM_APP, false) || intent.action == ACTION_RESUME
        // Reopened from the media notification: keep playing what's already playing.
        if (intent.action == ACTION_RESUME) {
            if (controller.item == null) finish()
            return
        }
        val uri: Uri = when (intent.action) {
            Intent.ACTION_SEND -> sharedStreams(intent).firstOrNull()
            Intent.ACTION_SEND_MULTIPLE -> sharedStreams(intent).firstOrNull()
            else -> intent.data
        } ?: run { finish(); return }
        if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val all = sharedStreams(intent)
            if (all.size > 1) {
                controller.openList(all)
                return
            }
        }
        val forced = intent.getStringExtra(EXTRA_ENGINE)?.let { runCatching { EngineKind.valueOf(it) }.getOrNull() }
        controller.open(uri, intent.getStringExtra(EXTRA_TITLE), forced)
    }

    // ---- window helpers used by the UI -------------------------------------------------

    fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    fun setKeepScreenOn(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /** 0..1; reads the system brightness the first time. */
    fun brightness(): Float {
        val b = window.attributes.screenBrightness
        if (b >= 0) return b
        val sys = runCatching { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(128)
        return (sys / 255f).coerceIn(0.01f, 1f)
    }

    fun setBrightness(value: Float) {
        window.attributes = window.attributes.apply { screenBrightness = value.coerceIn(0.01f, 1f) }
    }

    fun volumeFraction(): Float {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    fun setVolumeFraction(f: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (f.coerceIn(0f, 1f) * max).toInt(), 0)
    }

    private var videoW = 0
    private var videoH = 0

    /** Called when the video size is known; applies the rotation mode. */
    fun autoOrientation(width: Int, height: Int) {
        if (width > 0 && height > 0) { videoW = width; videoH = height }
        applyRotation(com.plaayoo.app.data.Prefs.current.rotation)
    }

    private fun applyRotation(mode: com.plaayoo.app.data.RotationMode) {
        if (mode == com.plaayoo.app.data.RotationMode.VIDEO && videoW <= 0) return // size not known yet
        requestedOrientation = when (mode) {
            com.plaayoo.app.data.RotationMode.VIDEO -> when {
                videoW >= videoH -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
            // Follows the phone, even when system auto-rotate is off (like MX Player).
            com.plaayoo.app.data.RotationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
            com.plaayoo.app.data.RotationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            com.plaayoo.app.data.RotationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    /** Rotate button: fit video -> auto-rotate -> landscape -> portrait. Remembered. */
    fun cycleRotation() {
        val modes = com.plaayoo.app.data.RotationMode.entries
        val next = modes[(com.plaayoo.app.data.Prefs.current.rotation.ordinal + 1) % modes.size]
        com.plaayoo.app.data.Prefs.update { it.copy(rotation = next) }
        applyRotation(next)
        controller.show(next.label)
    }

    fun pickSubtitleFile() {
        pickSubtitle.launch(arrayOf("application/x-subrip", "text/*", "application/octet-stream", "*/*"))
    }

    fun canPip() = Build.VERSION.SDK_INT >= 26 &&
        packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun enterPip() {
        if (!canPip()) return
        val st = controller.engine?.state?.value
        val w = st?.videoWidth ?: 16
        val h = st?.videoHeight ?: 9
        val ratio = (w.toFloat() / h.coerceAtLeast(1)).coerceIn(0.42f, 2.38f)
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
            .build()
        runCatching { enterPictureInPictureMode(params) }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        if (!isInPictureInPictureMode) hideSystemBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    // ---- background play -------------------------------------------------------------

    private var sessionFuture: com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.MediaController>? = null

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    /** Binding a controller starts the media session (notification, lock screen, headset buttons). */
    private fun connectSession() {
        if (sessionFuture != null) return
        val token = androidx.media3.session.SessionToken(this, android.content.ComponentName(this, PlaybackService::class.java))
        sessionFuture = androidx.media3.session.MediaController.Builder(this, token).buildAsync()
    }

    private fun disconnectSession() {
        sessionFuture?.let { androidx.media3.session.MediaController.releaseFuture(it) }
        sessionFuture = null
    }

    fun setBackgroundPlay(on: Boolean) {
        com.plaayoo.app.data.Prefs.update { it.copy(backgroundPlay = on) }
        if (on) {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            connectSession()
            controller.show("Background play on")
        } else {
            disconnectSession()
            stopService(Intent(this, PlaybackService::class.java))
            controller.show("Background play off")
        }
    }

    override fun onStart() {
        super.onStart()
        controller.setVideoEnabled(true)
        if (com.plaayoo.app.data.Prefs.current.backgroundPlay) connectSession()
    }

    override fun onStop() {
        super.onStop()
        if (isInPictureInPictureMode) return
        val keepPlaying = com.plaayoo.app.data.Prefs.current.backgroundPlay &&
            controller.engine?.state?.value?.playWhenReady == true && !isFinishing
        if (keepPlaying) {
            // Screen off / home: audio continues, video decoding stops to save battery.
            controller.setVideoEnabled(false)
        } else {
            controller.engine?.pause()
        }
        controller.saveProgress(grabFrame = true)
    }

    override fun onDestroy() {
        disconnectSession()
        val playingInBackground = com.plaayoo.app.data.Prefs.current.backgroundPlay &&
            controller.engine?.state?.value?.playWhenReady == true
        if (isFinishing || !playingInBackground) {
            // Back / close: stop playback entirely (like MX Player, background play is for home/screen-off).
            PlaybackHolder.release(this)
        } else {
            // Screen destroyed while audio plays on: when the video ends, stop instead of finishing a dead screen.
            controller.onFinished = { PlaybackHolder.release(applicationContext) }
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_RESUME = "com.plaayoo.app.action.RESUME"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_ENGINE = "engine"
        private const val EXTRA_FROM_APP = "fromApp"

        fun intent(context: Context, uri: Uri, title: String?, engine: EngineKind?): Intent =
            Intent(context, PlayerActivity::class.java)
                .setData(uri)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_ENGINE, engine?.name)
                .putExtra(EXTRA_FROM_APP, true)
    }
}
