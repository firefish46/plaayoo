package com.plaayoo.app.ui.library

import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.plaayoo.app.data.MediaRepository
import com.plaayoo.app.data.ResumeStore
import com.plaayoo.app.data.TrackMemory
import com.plaayoo.app.data.Video
import java.io.File

/**
 * Delete and rename through MediaStore. On Android 11+ the system shows its own confirmation
 * (that's the only way an app may change other apps' media); older versions are handled
 * with the legacy write permission or a RecoverableSecurityException prompt.
 */
class FileActions(
    private val context: Context,
    private val launchSender: (IntentSenderRequest, () -> Unit) -> Unit,
    private val askWritePermission: (() -> Unit) -> Unit,
) {
    private val resolver = context.contentResolver

    fun delete(video: Video, done: () -> Unit = {}) {
        val onDeleted = {
            ResumeStore.forget(video.uri)
            TrackMemory.forget(video.uri)
            MediaRepository.scan()
            toast("Deleted")
            done()
        }
        when {
            Build.VERSION.SDK_INT >= 30 -> {
                val sender = MediaStore.createDeleteRequest(resolver, listOf(video.uri)).intentSender
                launchSender(IntentSenderRequest.Builder(sender).build(), onDeleted)
            }
            Build.VERSION.SDK_INT == 29 -> try {
                resolver.delete(video.uri, null, null); onDeleted()
            } catch (e: RecoverableSecurityException) {
                launchSender(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build()) {
                    runCatching { resolver.delete(video.uri, null, null) }.onSuccess { onDeleted() }
                }
            }
            else -> withLegacyWrite {
                val ok = runCatching { File(video.path).delete() }.getOrDefault(false) ||
                    runCatching { resolver.delete(video.uri, null, null) > 0 }.getOrDefault(false)
                if (ok) { resolver.delete(video.uri, null, null); onDeleted() } else toast("Couldn't delete")
            }
        }
    }

    /** [newBase] is the new name without extension; the extension is kept. */
    fun rename(video: Video, newBase: String, done: () -> Unit = {}) {
        val clean = newBase.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (clean.isEmpty()) { toast("Name can't be empty"); return }
        val ext = video.title.substringAfterLast('.', "")
        val newName = if (ext.isEmpty()) clean else "$clean.$ext"
        if (newName == video.title) { done(); return }
        val apply: () -> Unit = {
            val ok = runCatching {
                resolver.update(video.uri, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, newName) }, null, null) > 0
            }.getOrDefault(false)
            if (ok) { MediaRepository.scan(); toast("Renamed"); done() } else toast("Couldn't rename")
        }
        when {
            Build.VERSION.SDK_INT >= 30 -> {
                val sender = MediaStore.createWriteRequest(resolver, listOf(video.uri)).intentSender
                launchSender(IntentSenderRequest.Builder(sender).build(), apply)
            }
            Build.VERSION.SDK_INT == 29 -> try {
                apply()
            } catch (e: RecoverableSecurityException) {
                launchSender(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build(), apply)
            }
            else -> withLegacyWrite {
                // Android 9 and older: rename the file itself, then update MediaStore.
                val from = File(video.path)
                val to = File(from.parentFile, newName)
                if (to.exists()) { toast("A file with that name already exists"); return@withLegacyWrite }
                if (from.renameTo(to)) {
                    @Suppress("DEPRECATION")
                    resolver.update(video.uri, ContentValues().apply {
                        put(MediaStore.MediaColumns.DATA, to.absolutePath)
                        put(MediaStore.MediaColumns.DISPLAY_NAME, newName)
                    }, null, null)
                    MediaScannerConnection.scanFile(context, arrayOf(from.absolutePath, to.absolutePath), null, null)
                    MediaRepository.scan(); toast("Renamed"); done()
                } else toast("Couldn't rename")
            }
        }
    }

    private fun withLegacyWrite(block: () -> Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) block()
        else askWritePermission(block)
    }

    private fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}

@Composable
fun rememberFileActions(): FileActions {
    val context = LocalContext.current
    val pending = remember { arrayOfNulls<() -> Unit>(2) }
    val senderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) pending[0]?.invoke()
        pending[0] = null
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pending[1]?.invoke()
        pending[1] = null
    }
    return remember(context) {
        FileActions(
            context,
            launchSender = { req, then -> pending[0] = then; senderLauncher.launch(req) },
            askWritePermission = { then -> pending[1] = then; permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) },
        )
    }
}
