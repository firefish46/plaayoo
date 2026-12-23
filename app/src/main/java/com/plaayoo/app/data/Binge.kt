package com.plaayoo.app.data

import kotlin.math.exp

/**
 * Binge: finds the movies and series among all the videos on the phone.
 *
 * There is no reliable tag for "this is a film", so each video gets a score from many weak
 * signals (a tiny hand-tuned logistic model): the file name (S01E02, a year, release tags like
 * 1080p WEB-DL x265), how long it is, its shape (portrait clips are phone recordings), the
 * folder it lives in (Camera, WhatsApp, Screen recordings vs Movies, Series), and its siblings
 * (several files with the same show name and episode numbers). Names are then normalised into a
 * clean title ("The.Movie.2019.1080p.WEB-DL.mkv" -> "The Movie (2019)") and episodes are grouped
 * into shows by that normalised name.
 *
 * The user can correct it: marking a video in or out of Binge overrides that video and also
 * nudges the score of every other video in the same folder, so it learns which folders hold
 * films and which hold clips.
 */
enum class MediaKind { MOVIE, EPISODE, OTHER }

data class MediaInfo(
    val kind: MediaKind,
    /** 0..1 confidence that this is a movie or an episode. */
    val score: Float,
    /** Clean display title: "The Movie (2019)" or, for episodes, the show name. */
    val title: String,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    /** Normalised grouping key for a show or movie ("the office us"). */
    val key: String,
) {
    val episodeLabel: String?
        get() = if (episode == null) null else "S%02dE%02d".format(season ?: 1, episode)
}

/** What the classifier needs to know about a file; kept separate from Android types for tests. */
data class MediaFacts(
    val fileName: String,
    val folderName: String,
    val folderPath: String,
    val durationMs: Long,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0,
)

fun Video.facts() = MediaFacts(title, folderName, folderPath, durationMs, width, height, size)

object MediaClassifier {

    private val SXXEXX = Regex("(?i)(?<![a-z0-9])s(\\d{1,2})[ ._-]*e(\\d{1,3})(?!\\d)")
    private val NXNN = Regex("(?<![0-9])(\\d{1,2})x(\\d{2,3})(?![0-9p])")
    private val EP_WORD = Regex("(?i)(?<![a-z])(?:ep|episode|epi|e)[ ._-]*(\\d{1,3})(?!\\d)")
    /** Anime / fansub style: "[Group] Show - 12 (1080p)". */
    private val DASH_EP = Regex("(?<=\\s-\\s)(\\d{1,3})(?:v\\d)?(?=\\s|$|[\\[(])")
    private val SEASON_WORD = Regex("(?i)(?<![a-z])(?:season|series|s)[ ._-]*(\\d{1,2})(?!\\d)")
    private val YEAR = Regex("(?<![0-9])(19[3-9]\\d|20[0-3]\\d)(?![0-9])")
    private val DATE = Regex("(?<![0-9])(19|20)\\d{2}[-_.]?(0[1-9]|1[0-2])[-_.]?(0[1-9]|[12]\\d|3[01])(?![0-9])")
    private val TIME = Regex("(?<![0-9])\\d{2}[.:_-]\\d{2}[.:_-]\\d{2}(?![0-9])")
    private val RELEASE_TAG = Regex(
        "(?i)(?<![a-z0-9])(2160p|1080p|720p|480p|4k|uhd|hdr10?|dolby[ ._-]?vision|web[ ._-]?dl|webrip|web|bluray|blu[ ._-]?ray|" +
            "brrip|bdrip|hdrip|dvdrip|dvdscr|hdtv|hdcam|camrip|x264|x265|h[ ._]?264|h[ ._]?265|hevc|avc|xvid|divx|10bit|aac[0-9.]*|" +
            "ac3|eac3|ddp?[0-9.]*|dts(-hd)?|atmos|truehd|yify|yts|rarbg|psa|pahe|galaxyrg|tgx|ettv|eztv|nf|amzn|dsnp|hmax|atvp|" +
            "hulu|proper|repack|extended|uncut|remastered|imax|dual[ ._-]?audio|multi|esub|esubs|hindi|dubbed|org|hc|hq)(?![a-z0-9])",
    )
    private val JUNK_NAME = Regex(
        "(?i)^(vid|img|pxl|mvimg|video|movie_?\\d|screen[ _-]?record|screenrecord|screenrecorder|record|rec|inshot|capcut|vn|" +
            "youcut|snapchat|snap|fb_vid|fb_img|lv_0|tiktok|telegram|whatsapp|received|signal|trim|vid-|mp4_|" +
            "lv_|status|reel|story|instavideo|savefrom|ssstik|y2mate|snaptik|kinemaster|edited|export)",
    )
    private val CLIP_WORD = Regex(
        "(?i)(?<![a-z])(lecture|lesson|tutorial|class|course|webinar|meeting|zoom|call|vlog|stream|gameplay|" +
            "unboxing|review|trailer|teaser|promo|sample|status|shorts|whatsapp|recording|screencast|wedding|birthday)(?![a-z])",
    )
    private val HEXISH = Regex("(?i)^[0-9a-f_-]{12,}$")
    private val NEG_FOLDER = Regex(
        "(?i)(^|/)(dcim|camera|whatsapp|telegram|screenshots?|screen ?record(ings|er)?|screenrecorder|snapchat|instagram|" +
            "tiktok|messenger|facebook|recordings?|\\.statuses|statuses|capcut|inshot|kinemaster|youcut|video ?editor|" +
            "bluetooth|signal|viber|imo|line|wechat|discord|zoom|meet|ringtones|notifications|alarms|android/(data|media))(/|$)",
    )
    private val POS_FOLDER = Regex(
        "(?i)(^|/|\\s)(movies?|films?|cinema|series|tv|tv ?shows?|shows|season ?\\d+|s\\d{1,2}|anime|netflix|prime|" +
            "kdrama|k-drama|drama|web ?series|torrents?|bollywood|hollywood|tollywood|seasons?|episodes?)(/|$|\\s)",
    )

    private fun sigmoid(z: Double) = (1.0 / (1.0 + exp(-z))).toFloat()

    /**
     * Classify one file. [folderBias] is what the user has taught us about its folder
     * (positive: holds films; negative: holds clips). [siblingEpisodes] is how many other
     * files share this file's show name and have an episode number.
     */
    fun classify(f: MediaFacts, folderBias: Float = 0f, siblingEpisodes: Int = 0): MediaInfo {
        val base = f.fileName.substringBeforeLast('.')
        val name = base.replace('_', ' ')
        val minutes = f.durationMs / 60_000.0

        val sxe = SXXEXX.find(name) ?: NXNN.find(name)
        val epWord = if (sxe == null) EP_WORD.find(name) ?: DASH_EP.find(name) else null
        // Season from the folder ("Season 2", "S02") when the name only has an episode number.
        val folderSeason = SEASON_WORD.find(f.folderName)?.groupValues?.get(1)?.toIntOrNull()
        var season = sxe?.groupValues?.get(1)?.toIntOrNull() ?: if (epWord != null) (SEASON_WORD.find(name)?.groupValues?.get(1)?.toIntOrNull() ?: folderSeason) else null
        val episode = sxe?.groupValues?.get(2)?.toIntOrNull() ?: epWord?.groupValues?.get(1)?.toIntOrNull()
        if (episode != null && season == null) season = folderSeason ?: 1

        val isDated = DATE.containsMatchIn(name) || TIME.containsMatchIn(name)
        val year = if (isDated) null else YEAR.findAll(name).map { it.value.toInt() }.lastOrNull()
        val tags = RELEASE_TAG.findAll(name).count()
        val junkName = JUNK_NAME.containsMatchIn(base.trim()) || HEXISH.matches(base.replace(" ", ""))
        val clipWord = CLIP_WORD.containsMatchIn(name) || CLIP_WORD.containsMatchIn(f.folderName)
        val negFolder = NEG_FOLDER.containsMatchIn(f.folderPath) || NEG_FOLDER.containsMatchIn("/" + f.folderName)
        val posFolder = POS_FOLDER.containsMatchIn(f.folderPath) || POS_FOLDER.containsMatchIn(" " + f.folderName + " ")
        val portrait = f.height > 0 && f.width > 0 && f.height > f.width * 1.1
        val big = f.sizeBytes > 350L * 1024 * 1024

        // Logistic model: hand-tuned weights, each feature roughly in -3..+3.
        var z = -1.6
        if (sxe != null) z += 3.2
        if (epWord != null) z += 1.4
        if (year != null) z += 1.3
        z += minOf(tags, 4) * 0.75
        if (junkName) z -= 3.0
        if (isDated) z -= 1.6
        if (clipWord) z -= 1.8
        if (negFolder) z -= 2.6
        if (posFolder) z += 1.2
        if (portrait) z -= 2.8
        if (big) z += 0.5
        z += when {
            f.durationMs <= 0 -> 0.0
            minutes < 3 -> -3.0
            minutes < 12 -> -1.4
            minutes < 18 -> -0.3
            minutes < 70 -> if (episode != null || posFolder) 0.9 else 0.2
            minutes < 240 -> 2.0 // feature length
            else -> 0.4
        }
        if (siblingEpisodes >= 1 && episode != null) z += 1.0 + minOf(siblingEpisodes, 5) * 0.2
        z += folderBias

        val score = sigmoid(z)
        val episodic = episode != null && (sxe != null || siblingEpisodes >= 1 || minutes in 15.0..80.0 || posFolder)
        val kind = when {
            score < 0.5f -> MediaKind.OTHER
            episodic -> MediaKind.EPISODE
            else -> MediaKind.MOVIE
        }
        val title = if (kind == MediaKind.EPISODE || (kind == MediaKind.OTHER && episode != null)) {
            val at = sxe?.range?.first ?: epWord?.range?.first
            // For "Show - 12", cut before the dash too.
            showName(name, at?.let { i -> name.lastIndexOf(" - ", i).takeIf { it >= 0 && i - it <= 3 } ?: i }, f)
        } else movieTitle(name, year)
        return MediaInfo(kind, score, title, year, if (episode != null) season else null, episode, normalizeKey(title))
    }

    /** "The.Office.US.S02E03.720p" -> "The Office US"; falls back to the folder for "Episode 3.mp4". */
    fun showName(name: String, markerAt: Int?, f: MediaFacts): String {
        val before = if (markerAt != null) name.substring(0, markerAt) else name
        var t = tidy(cutAtTags(before))
        t = t.replace(Regex("(?i)[ -]*(season|series|s)[ ._-]*\\d{1,2}\\s*$"), "").trim()
        if (t.length < 2 || t.equals("episode", true) || t.equals("ep", true)) {
            // "Season 1" folders: use the folder above.
            val folder = if (SEASON_WORD.matches(f.folderName.trim()) || f.folderName.trim().matches(Regex("(?i)season.*|s\\d{1,2}")))
                f.folderPath.trimEnd('/').substringBeforeLast('/').substringAfterLast('/')
            else f.folderName
            t = tidy(cutAtTags(folder))
        }
        return titleCase(t)
    }

    /** "The.Movie.2019.1080p.WEB-DL.x265" -> "The Movie (2019)". */
    fun movieTitle(name: String, year: Int?): String {
        var t = name
        if (year != null) {
            val i = t.lastIndexOf(year.toString())
            if (i > 0) t = t.substring(0, i)
        }
        t = tidy(cutAtTags(t))
        if (t.isBlank()) t = tidy(name)
        val clean = titleCase(t)
        return if (year != null && clean.isNotBlank()) "$clean ($year)" else clean
    }

    private fun cutAtTags(s: String): String {
        val m = RELEASE_TAG.find(s) ?: return s
        return if (m.range.first > 2) s.substring(0, m.range.first) else s
    }

    private fun tidy(s: String): String = s
        .replace(Regex("\\[[^\\]]*\\]|\\{[^}]*\\}"), " ") // [YTS.MX], {group}
        .replace(Regex("[._]+"), " ")
        .replace(Regex("[()]"), " ")
        .replace(Regex("\\s+-\\s*$|^\\s*-\\s+"), " ")
        .replace(Regex("\\s{2,}"), " ")
        .trim(' ', '-', '–', ':', '+')

    private fun titleCase(s: String): String = s.split(' ').joinToString(" ") { w ->
        if (w.length > 1 && w.all { it.isUpperCase() || it.isDigit() }) w // keep "US", "MCU", "II"
        else w.replaceFirstChar { it.uppercaseChar() }
    }

    fun normalizeKey(title: String): String = title.lowercase()
        .replace(Regex("\\(\\d{4}\\)"), "")
        .replace(Regex("[^\\p{L}\\p{Nd}]+"), " ")
        .replace(Regex("\\b(the|a|an)\\b"), " ")
        .replace(Regex("\\s+"), " ").trim()
}

/** A show: all episodes found for one normalised name. */
data class Show(val key: String, val title: String, val episodes: List<Pair<Video, MediaInfo>>) {
    val seasons: Int get() = episodes.mapNotNull { it.second.season }.distinct().size.coerceAtLeast(1)
}

data class BingeShelf(
    val movies: List<Pair<Video, MediaInfo>> = emptyList(),
    val shows: List<Show> = emptyList(),
    val info: Map<android.net.Uri, MediaInfo> = emptyMap(),
    val analysed: Int = 0,
)

/** Runs the classifier over the whole library, with sibling evidence and the user's corrections. */
fun buildBingeShelf(videos: List<Video>, teach: BingeTeaching): BingeShelf {
    // Pass 1: without sibling evidence, to find show names.
    val first = videos.associateWith { MediaClassifier.classify(it.facts(), teach.folderBias(it.folderId)) }
    val episodesPerKey = first.values.filter { it.episode != null }.groupingBy { it.key }.eachCount()
    // Pass 2: episodes that share a show name support each other.
    val info = videos.associateWith { v ->
        val pre = first.getValue(v)
        val siblings = ((episodesPerKey[pre.key] ?: 0) - 1).coerceAtLeast(0)
        val c = if (siblings > 0 && pre.episode != null) MediaClassifier.classify(v.facts(), teach.folderBias(v.folderId), siblings) else pre
        when (teach.override(v.uri.toString())) {
            true -> if (c.kind == MediaKind.OTHER) c.copy(kind = if (c.episode != null) MediaKind.EPISODE else MediaKind.MOVIE, score = 1f) else c.copy(score = 1f)
            false -> c.copy(kind = MediaKind.OTHER, score = 0f)
            null -> c
        }
    }
    val movies = info.entries.filter { it.value.kind == MediaKind.MOVIE }
        .map { it.key to it.value }.sortedByDescending { it.first.dateAdded }
    val shows = info.entries.filter { it.value.kind == MediaKind.EPISODE }
        .groupBy { it.value.key }
        .map { (key, eps) ->
            val sorted = eps.map { it.key to it.value }
                .sortedWith(compareBy({ it.second.season ?: 0 }, { it.second.episode ?: 0 }, { it.first.title }))
            // Most common spelling of the name wins.
            val title = sorted.groupingBy { it.second.title }.eachCount().maxBy { it.value }.key
            Show(key, title, sorted)
        }
        .sortedByDescending { s -> s.episodes.maxOf { it.first.dateAdded } }
    return BingeShelf(movies, shows, info.mapKeys { it.key.uri }, videos.size)
}

/** The user's corrections: per-video overrides, and what they imply about each folder. */
interface BingeTeaching {
    fun override(uri: String): Boolean?
    fun folderBias(folderId: String): Float
}
