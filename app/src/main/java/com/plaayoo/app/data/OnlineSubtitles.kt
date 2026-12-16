package com.plaayoo.app.data

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

@Immutable
data class SubtitleResult(
    val fileId: Long,
    val release: String,
    val language: String,
    val downloads: Int,
    /** Found by the file's own hash: made for exactly this release. */
    val exactMatch: Boolean,
    val hearingImpaired: Boolean,
)

class SubtitleApiException(message: String) : Exception(message)

/**
 * OpenSubtitles.com REST API. Needs the user's own free API key (Settings); logging in is
 * optional and only raises the daily download limit.
 */
object OpenSubtitles {
    /** Overridable only for tests. */
    internal var BASE = "https://api.opensubtitles.com/api/v1"
    private val USER_AGENT = "plaayoo v${com.plaayoo.app.BuildConfig.VERSION_NAME}"
    private var token: String? = null
    private var tokenFor: String? = null

    suspend fun search(apiKey: String, query: String, languages: Collection<String>, movieHash: String?): List<SubtitleResult> =
        withContext(Dispatchers.IO) {
            // The API wants parameters sorted and lowercase, or it redirects.
            val params = sortedMapOf<String, String>()
            if (languages.isNotEmpty()) params["languages"] = languages.map { it.lowercase() }.sorted().joinToString(",")
            movieHash?.let { params["moviehash"] = it }
            params["order_by"] = "download_count"
            params["order_direction"] = "desc"
            if (query.isNotBlank()) params["query"] = query.trim().lowercase()
            val qs = params.entries.joinToString("&") { (k, v) -> "$k=" + URLEncoder.encode(v, "UTF-8").replace("+", "%20").replace("%2C", ",") }
            val json = request("GET", "$BASE/subtitles?$qs", apiKey, null, null)
            val data = json.optJSONArray("data") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until data.length()) {
                    val a = data.getJSONObject(i).optJSONObject("attributes") ?: continue
                    val file = a.optJSONArray("files")?.optJSONObject(0) ?: continue
                    add(
                        SubtitleResult(
                            fileId = file.optLong("file_id"),
                            release = a.optString("release").ifBlank { file.optString("file_name") },
                            language = a.optString("language"),
                            downloads = a.optInt("download_count"),
                            exactMatch = a.optBoolean("moviehash_match", false),
                            hearingImpaired = a.optBoolean("hearing_impaired", false),
                        )
                    )
                }
            }.sortedByDescending { it.exactMatch }
        }

    /** Downloads the subtitle as SRT into the app's storage and returns the file. */
    suspend fun download(context: Context, apiKey: String, user: String, password: String, result: SubtitleResult): File =
        download(File(context.filesDir, "subtitles"), apiKey, user, password, result)

    internal suspend fun download(dir: File, apiKey: String, user: String, password: String, result: SubtitleResult): File =
        withContext(Dispatchers.IO) {
            val auth = if (user.isNotBlank() && password.isNotBlank()) loginToken(apiKey, user, password) else null
            val body = JSONObject().put("file_id", result.fileId).put("sub_format", "srt").toString()
            val json = request("POST", "$BASE/download", apiKey, auth, body)
            val link = json.optString("link").ifBlank {
                throw SubtitleApiException(json.optString("message").ifBlank { "Download not available" })
            }
            dir.mkdirs()
            val safe = result.release.replace(Regex("[^\\w.\\- ]"), "_").take(80).ifBlank { "subtitle" }
            val out = File(dir, "${safe}.${result.language}.${result.fileId}.srt")
            val conn = (URL(link).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 30_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            try {
                if (conn.responseCode !in 200..299) throw SubtitleApiException("Download failed (${conn.responseCode})")
                conn.inputStream.use { input -> out.outputStream().use { input.copyTo(it) } }
            } finally {
                conn.disconnect()
            }
            out
        }

    private fun loginToken(apiKey: String, user: String, password: String): String? {
        val key = "$apiKey|$user"
        if (tokenFor == key && token != null) return token
        return runCatching {
            val body = JSONObject().put("username", user).put("password", password).toString()
            request("POST", "$BASE/login", apiKey, null, body).optString("token").ifBlank { null }
        }.getOrNull().also { token = it; tokenFor = key }
    }

    private fun request(method: String, url: String, apiKey: String, bearer: String?, body: String?): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000; readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("Api-Key", apiKey)
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
            bearer?.let { setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(body.toByteArray()) }
            }
        }
        try {
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
                throw SubtitleApiException(
                    when (code) {
                        401, 403 -> "The API key was refused. Check it in Settings."
                        406, 429 -> msg.ifBlank { "Daily download limit reached. Log in (Settings) for more, or try tomorrow." }
                        else -> msg.ifBlank { "Server error ($code)" }
                    }
                )
            }
            return JSONObject(text)
        } catch (e: IOException) {
            throw SubtitleApiException("No connection to OpenSubtitles")
        } finally {
            conn.disconnect()
        }
    }

    /** OpenSubtitles "movie hash" of a local video; null for network streams. */
    fun movieHash(context: Context, uri: Uri): String? = runCatching {
        if (uri.scheme != "content" && uri.scheme != "file") return null
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            java.io.FileInputStream(pfd.fileDescriptor).channel.use { ch -> movieHash(ch, pfd.statSize) }
        }
    }.getOrNull()

    /** size + 64-bit little-endian sums of the first and last 64 KiB. */
    fun movieHash(channel: FileChannel, size: Long): String? {
        val chunk = 65536
        if (size < chunk) return null
        var hash = size
        fun sum(position: Long) {
            val buf = ByteBuffer.allocate(chunk).order(ByteOrder.LITTLE_ENDIAN)
            var read = 0
            while (read < chunk) {
                val n = channel.read(buf, position + read)
                if (n <= 0) break
                read += n
            }
            buf.flip()
            while (buf.remaining() >= 8) hash += buf.long
        }
        sum(0)
        sum(maxOf(0, size - chunk))
        return String.format(java.util.Locale.US, "%016x", hash)
    }
}

private val JUNK_TOKEN = Regex(
    "(?i)^(2160p|1080p|720p|480p|4k|uhd|hdr|x264|x265|h\\.?264|h\\.?265|hevc|avc|10bit|web|webrip|web-dl|webdl|" +
        "bluray|blu-ray|brrip|bdrip|hdrip|dvdrip|hdtv|aac\\d?|ddp?\\d?|dts|ac3|proper|repack|extended|yify|yts|amzn|nf)$"
)

/** "The.Movie.2019.1080p.WEB-DL.x264.mkv" -> "The Movie 2019" (good search text for subtitles). */
fun cleanTitleForSearch(fileName: String): String {
    val base = fileName.substringBeforeLast('.').replace(Regex("[._\\[\\]()]"), " ")
    val out = mutableListOf<String>()
    for (t in base.split(Regex("\\s+")).filter { it.isNotBlank() }) {
        if (JUNK_TOKEN.matches(t)) break
        out += t
        if (Regex("(?i)^s\\d{1,2}e\\d{1,3}$").matches(t)) break
    }
    return out.joinToString(" ").ifBlank { base.trim() }
}

/** Languages offered in the search sheet (OpenSubtitles codes). */
val SUBTITLE_LANGUAGES = linkedMapOf(
    "en" to "English", "bn" to "Bengali", "hi" to "Hindi", "ur" to "Urdu", "ar" to "Arabic", "es" to "Spanish",
    "fr" to "French", "de" to "German", "pt-br" to "Portuguese (BR)", "id" to "Indonesian", "ms" to "Malay",
    "ta" to "Tamil", "te" to "Telugu", "ml" to "Malayalam", "tr" to "Turkish", "ru" to "Russian", "it" to "Italian",
    "ja" to "Japanese", "ko" to "Korean", "zh-cn" to "Chinese", "fa" to "Persian", "ne" to "Nepali",
)
