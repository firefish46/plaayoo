package com.plaayoo.app.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/** Recent stream URLs and SMB logins. */
object NetworkStore {
    private lateinit var sp: SharedPreferences
    private val _history = MutableStateFlow<List<String>>(emptyList())
    val history: StateFlow<List<String>> = _history.asStateFlow()

    /** host -> (user, password). Saved ones are also kept in [sp]; the rest only for this session. */
    private val logins = mutableMapOf<String, Pair<String, String>>()

    fun init(context: Context) {
        sp = context.getSharedPreferences("network", Context.MODE_PRIVATE)
        _history.value = runCatching {
            val a = JSONArray(sp.getString("history", "[]"))
            List(a.length()) { a.getString(it) }
        }.getOrDefault(emptyList())
        sp.all.keys.filter { it.startsWith("login:") }.forEach { k ->
            val v = sp.getString(k, null) ?: return@forEach
            val i = v.indexOf('\n')
            if (i > 0) logins[k.removePrefix("login:")] = v.substring(0, i) to v.substring(i + 1)
        }
    }

    fun addToHistory(url: String) {
        val list = (listOf(url) + _history.value.filter { it != url }).take(15)
        _history.value = list
        sp.edit().putString("history", JSONArray(list).toString()).apply()
    }

    fun removeFromHistory(url: String) {
        val list = _history.value.filter { it != url }
        _history.value = list
        sp.edit().putString("history", JSONArray(list).toString()).apply()
    }

    fun saveLogin(host: String, user: String, password: String, remember: Boolean) {
        logins[host] = user to password
        if (remember) sp.edit().putString("login:$host", "$user\n$password").apply()
    }

    fun forgetLogin(host: String) {
        logins.remove(host)
        sp.edit().remove("login:$host").apply()
    }

    /** smb://host/share/x.mkv -> smb://user:pass@host/share/x.mkv when a login is known. */
    fun withCredentials(uri: Uri): Uri {
        val host = uri.host ?: return uri
        if (uri.userInfo != null || uri.scheme?.lowercase() !in setOf("smb", "ftp", "sftp")) return uri
        val (user, pass) = logins[host] ?: return uri
        val info = Uri.encode(user) + ":" + Uri.encode(pass)
        return uri.buildUpon().encodedAuthority("$info@${uri.encodedAuthority}").build()
    }
}

/** Schemes only VLC can open. http/https/HLS/DASH go to ExoPlayer first. */
val VLC_ONLY_SCHEMES = setOf("smb", "ftp", "sftp", "rtsp", "rtmp", "rtmps", "mms", "mmsh", "udp", "rtp", "upnp", "nfs")

val VIDEO_EXTENSIONS = setOf(
    "mp4", "m4v", "mkv", "webm", "avi", "mov", "wmv", "asf", "flv", "f4v", "3gp", "3g2", "ts", "m2ts", "mts",
    "mpg", "mpeg", "m2v", "vob", "ogv", "ogm", "rm", "rmvb", "divx", "xvid", "dv", "mxf", "m3u8", "mpd",
)

/** A readable name for a stream URL: last path segment, decoded, or the host. */
fun titleForUrl(uri: Uri): String =
    uri.lastPathSegment?.takeIf { it.isNotBlank() }?.let { Uri.decode(it) } ?: uri.host ?: uri.toString()
