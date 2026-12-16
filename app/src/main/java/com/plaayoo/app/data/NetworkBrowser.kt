package com.plaayoo.app.data

import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.videolan.libvlc.Dialog
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.MediaBrowser

@Immutable
data class NetEntry(val uri: Uri, val title: String, val isDirectory: Boolean)

@Immutable
data class BrowseState(val entries: List<NetEntry> = emptyList(), val loading: Boolean = true, val error: String? = null)

/** A login prompt from an SMB/FTP server; answer with [NetworkBrowser.login] or [NetworkBrowser.cancelLogin]. */
@Immutable
data class LoginRequest(val title: String, val text: String, val defaultUser: String, internal val dialog: Dialog.LoginDialog)

/**
 * libVLC's network browser: discovers SMB shares and DLNA/UPnP media servers on the local
 * network and lists folders on them. One instance per screen; call [release] when done.
 */
class NetworkBrowser(context: Context) {
    private val app = context.applicationContext
    private val libVlc = LibVLC(app, arrayListOf("--no-stats"))
    private val handler = Handler(Looper.getMainLooper())
    private var browser: MediaBrowser? = null
    private var currentUri: Uri? = null
    private val multicast: WifiManager.MulticastLock? = runCatching {
        (app.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("plaayoo:discovery")
            .apply { setReferenceCounted(false) }
    }.getOrNull()

    private val _state = MutableStateFlow(BrowseState())
    val state: StateFlow<BrowseState> = _state.asStateFlow()
    private val _login = MutableStateFlow<LoginRequest?>(null)
    val login: StateFlow<LoginRequest?> = _login.asStateFlow()

    init {
        Dialog.setCallbacks(libVlc, object : Dialog.Callbacks {
            override fun onDisplay(dialog: Dialog.ErrorMessage) {
                _state.value = _state.value.copy(loading = false, error = dialog.text ?: dialog.title)
            }
            override fun onDisplay(dialog: Dialog.LoginDialog) {
                _login.value = LoginRequest(dialog.title ?: "Sign in", dialog.text ?: "", dialog.defaultUsername ?: "", dialog)
            }
            override fun onDisplay(dialog: Dialog.QuestionDialog) {
                // e.g. untrusted certificate prompts: refuse by default.
                dialog.dismiss()
            }
            override fun onDisplay(dialog: Dialog.ProgressDialog) {}
            override fun onCanceled(dialog: Dialog?) {
                if (_login.value?.dialog === dialog) _login.value = null
            }
            override fun onProgressUpdate(dialog: Dialog.ProgressDialog) {}
        })
    }

    private val listener = object : MediaBrowser.EventListener {
        override fun onMediaAdded(index: Int, media: IMedia) {
            val entry = toEntry(media) ?: return
            val list = _state.value.entries
            if (list.any { it.uri == entry.uri }) return
            _state.value = _state.value.copy(entries = sortEntries(list + entry))
        }

        override fun onMediaRemoved(index: Int, media: IMedia) {
            val uri = media.uri ?: return
            _state.value = _state.value.copy(entries = _state.value.entries.filter { it.uri != uri })
        }

        override fun onBrowseEnd() {
            _state.value = _state.value.copy(loading = false)
        }
    }

    private fun toEntry(media: IMedia): NetEntry? {
        val uri = media.uri ?: return null
        val title = media.getMeta(IMedia.Meta.Title)?.takeIf { it.isNotBlank() } ?: titleForUrl(uri)
        val isDir = media.type == IMedia.Type.Directory
        if (!isDir) {
            // Only show videos (UPnP items often have no extension in the URL; keep those).
            val ext = (title.substringAfterLast('.', "").ifEmpty { uri.lastPathSegment?.substringAfterLast('.', "") ?: "" }).lowercase()
            if (ext.isNotEmpty() && ext !in VIDEO_EXTENSIONS && uri.scheme != "http" && uri.scheme != "https") return null
        }
        return NetEntry(uri, title, isDir)
    }

    private fun sortEntries(list: List<NetEntry>) =
        list.sortedWith(compareBy<NetEntry> { !it.isDirectory }.thenComparator { a, b -> compareNatural(a.title, b.title) })

    private fun fresh(): MediaBrowser {
        browser?.release()
        _state.value = BrowseState(loading = true)
        return MediaBrowser(libVlc, listener, handler).also { browser = it }
    }

    /** Finds SMB shares and DLNA/UPnP servers on the local network. */
    fun discover() {
        currentUri = null
        multicast?.acquire()
        fresh().discoverNetworkShares()
        // Discovery never "ends"; stop the spinner after a while so an empty network shows a message.
        handler.postDelayed({ if (currentUri == null) _state.value = _state.value.copy(loading = false) }, 8_000)
    }

    fun browse(uri: Uri) {
        currentUri = uri
        fresh().browse(NetworkStore.withCredentials(uri), MediaBrowser.Flag.Interact)
    }

    fun login(user: String, password: String, remember: Boolean) {
        val req = _login.value ?: return
        _login.value = null
        currentUri?.host?.let { NetworkStore.saveLogin(it, user, password, remember) }
        req.dialog.postLogin(user, password, false)
    }

    fun cancelLogin() {
        _login.value?.dialog?.dismiss()
        _login.value = null
        _state.value = _state.value.copy(loading = false, error = "Sign-in cancelled")
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        multicast?.takeIf { it.isHeld }?.release()
        browser?.release()
        browser = null
        Dialog.setCallbacks(libVlc, null)
        libVlc.release()
    }
}
