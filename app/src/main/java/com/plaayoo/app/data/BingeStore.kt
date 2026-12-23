package com.plaayoo.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.json.JSONObject

/** Binge mode state, the user's corrections, and the shelf built from the library. */
object BingeStore : BingeTeaching {
    private lateinit var sp: SharedPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val overrides = HashMap<String, Boolean>()
    private val folderBias = HashMap<String, Float>()
    private val _version = MutableStateFlow(0)

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    lateinit var shelf: StateFlow<BingeShelf>
        private set

    fun init(context: Context) {
        sp = context.getSharedPreferences("binge", Context.MODE_PRIVATE)
        _enabled.value = sp.getBoolean("on", false)
        runCatching {
            val o = JSONObject(sp.getString("overrides", "{}")!!)
            o.keys().forEach { overrides[it] = o.getBoolean(it) }
            val b = JSONObject(sp.getString("folders", "{}")!!)
            b.keys().forEach { folderBias[it] = b.getDouble(it).toFloat() }
        }
        val hidden = Prefs.settings.map { it.hiddenFolders }.distinctUntilChanged()
        shelf = combine(MediaRepository.library, _version, hidden) { lib, _, hiddenIds ->
            if (!lib.loaded) BingeShelf()
            // Never let a classifier problem take the app down: Binge just shows nothing.
            else runCatching { buildBingeShelf(lib.videos.filter { it.folderId !in hiddenIds }, this) }
                .onFailure { android.util.Log.e("Binge", "classification failed", it) }
                .getOrDefault(BingeShelf(analysed = lib.videos.size))
        }.stateIn(scope, SharingStarted.Eagerly, BingeShelf())
    }

    fun setEnabled(on: Boolean) {
        _enabled.value = on
        sp.edit().putBoolean("on", on).apply()
    }

    override fun override(uri: String): Boolean? = synchronized(this) { overrides[uri] }
    override fun folderBias(folderId: String): Float = synchronized(this) { folderBias[folderId] ?: 0f }

    /**
     * Put a video in or out of Binge. Also teaches the folder: two or three corrections in the
     * same folder are enough to flip its other borderline videos.
     */
    fun teach(video: Video, include: Boolean) {
        synchronized(this) {
            if (overrides[video.uri.toString()] == include) return
            overrides[video.uri.toString()] = include
            val b = (folderBias[video.folderId] ?: 0f) + if (include) 0.9f else -0.9f
            folderBias[video.folderId] = b.coerceIn(-3f, 3f)
            sp.edit()
                .putString("overrides", JSONObject(overrides as Map<*, *>).toString())
                .putString("folders", JSONObject(folderBias.mapValues { it.value.toDouble() } as Map<*, *>).toString())
                .apply()
        }
        _version.value++
    }

    fun info(video: Video): MediaInfo =
        shelf.value.info[video.uri]
            ?: runCatching { MediaClassifier.classify(video.facts(), folderBias(video.folderId)) }.getOrNull()
            ?: MediaInfo(MediaKind.OTHER, 0f, video.title.substringBeforeLast('.'), key = "")
}
