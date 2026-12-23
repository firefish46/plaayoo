package com.plaayoo.app.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest

/**
 * The exact frame where the user stopped watching, for Continue watching cards.
 * Grabbed off the main thread when the player saves its position on exit; a later stop of the
 * same video replaces the earlier grab.
 */
object ResumeFrames {
    private lateinit var dir: File
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val jobs = HashMap<String, Job>()
    private lateinit var appContext: Context
    private val _version = MutableStateFlow(0)
    /** Bumps when a new frame is saved. */
    val version: StateFlow<Int> = _version.asStateFlow()

    fun init(context: Context) {
        appContext = context.applicationContext
        dir = File(context.filesDir, "resume_frames").apply { mkdirs() }
    }

    private fun name(uri: Uri): String =
        MessageDigest.getInstance("SHA-1").digest(uri.toString().toByteArray()).joinToString("") { "%02x".format(it) }

    /** File holding the frame and the position it was taken at, or null if there is none. */
    fun frame(uri: Uri): Pair<File, Long>? {
        val f = File(dir, name(uri) + ".jpg")
        if (!f.exists()) return null
        val pos = File(dir, name(uri) + ".pos").takeIf { it.exists() }?.readText()?.toLongOrNull() ?: 0L
        return f to pos
    }

    fun capture(uri: Uri, positionMs: Long, durationMs: Long) {
        // Only local files: a network stream would be fetched again just for a picture.
        if (uri.scheme != "content" && uri.scheme != "file") return
        val key = uri.toString()
        synchronized(jobs) {
            jobs[key]?.cancel()
            jobs[key] = scope.launch {
                val finished = durationMs > 0 && positionMs >= durationMs - maxOf(5_000L, durationMs / 33)
                if (finished || positionMs < 1_000) { forget(uri); return@launch }
                val bmp = grab(uri, positionMs) ?: return@launch
                val base = name(uri)
                runCatching {
                    val tmp = File(dir, "$base.tmp")
                    tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }
                    tmp.renameTo(File(dir, "$base.jpg"))
                    File(dir, "$base.pos").writeText(positionMs.toString())
                }
                bmp.recycle()
                _version.value++
            }
        }
    }

    fun forget(uri: Uri) {
        val base = name(uri)
        File(dir, "$base.jpg").delete(); File(dir, "$base.pos").delete()
        _version.value++
    }

    private fun grab(uri: Uri, positionMs: Long): Bitmap? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(appContext, uri)
            val us = positionMs * 1000
            // OPTION_CLOSEST decodes up to the exact frame, not the nearest keyframe.
            if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, 640, 360)
            else r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)?.let { scale(it) }
        } finally {
            runCatching { r.release() }
        }
    }.getOrNull()

    private fun scale(b: Bitmap): Bitmap {
        if (b.width <= 640) return b
        val h = (b.height * 640f / b.width).toInt()
        return Bitmap.createScaledBitmap(b, 640, h, true).also { if (it !== b) b.recycle() }
    }
}
