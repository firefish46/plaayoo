package com.plaayoo.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BingeClassifierTest {
    private val S = "/storage/emulated/0"
    private fun f(name: String, folder: String, min: Double, w: Int = 1920, h: Int = 1080, mb: Long = 800) =
        MediaFacts(name, folder.substringAfterLast('/'), "$S/$folder", (min * 60_000).toLong(), w, h, mb * 1024 * 1024)

    private fun kind(m: MediaFacts) = MediaClassifier.classify(m).kind

    @Test fun movies() {
        val cases = listOf(
            f("The.Batman.2022.1080p.WEB-DL.x265.mkv", "Download", 176.0),
            f("Inception (2010) [1080p] [YTS.MX].mp4", "Movies", 148.0),
            f("Parasite.2019.KOREAN.720p.BluRay.H264.AAC-VXT.mp4", "Download/Telegram Desktop", 132.0),
            f("Dune Part Two.mkv", "Movies", 166.0),
            f("Jawan 2023 Hindi HDRip ESub.mkv", "Download", 169.0),
            f("old_movie_dvdrip.avi", "Download", 95.0, 720, 480, 700),
        )
        for (c in cases) assertEquals(c.fileName, MediaKind.MOVIE, kind(c))
    }

    @Test fun episodes() {
        val cases = listOf(
            f("The.Office.US.S02E03.720p.WEB.mkv", "Download", 22.0, mb = 200),
            f("Breaking Bad - 3x07 - One Minute.mp4", "Series/Breaking Bad", 47.0),
            f("Episode 4.mp4", "Series/Dark/Season 2", 52.0, mb = 400),
            f("[SubsPlease] Frieren - 12 (1080p).mkv", "Anime/Frieren", 24.0, mb = 300),
            f("Squid Game E05 1080p.mkv", "Download", 55.0),
        )
        for (c in cases) assertEquals(c.fileName, MediaKind.EPISODE, kind(c))
    }

    @Test fun clips() {
        val cases = listOf(
            f("VID_20231212_184512.mp4", "DCIM/Camera", 1.5, 1080, 1920, 90),
            f("WhatsApp Video 2024-01-05 at 10.22.33.mp4", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video", 0.6, 480, 848, 4),
            f("Screen_Recording_20240102-101010_Chrome.mp4", "Movies", 3.0, 1080, 2340, 40),
            f("Lecture 5 - Dynamic Programming.mp4", "Download", 85.0, mb = 300),
            f("8f3a9c2e1b7d4f60a1c2.mp4", "Telegram/Telegram Video", 2.0, 720, 1280, 10),
            f("PXL_20240601_120000000.mp4", "DCIM/Camera", 12.0, 1920, 1080, 900),
            f("Movie trailer.mp4", "Download", 2.4, mb = 30),
            f("lv_0_20240101120000.mp4", "Movies/CapCut", 0.5, 1080, 1920, 15),
        )
        for (c in cases) assertEquals(c.fileName, MediaKind.OTHER, kind(c))
    }

    @Test fun titlesAreNormalised() {
        assertEquals("The Batman (2022)", MediaClassifier.classify(f("The.Batman.2022.1080p.WEB-DL.x265.mkv", "Download", 176.0)).title)
        assertEquals("Inception (2010)", MediaClassifier.classify(f("Inception (2010) [1080p] [YTS.MX].mp4", "Movies", 148.0)).title)
        val ep = MediaClassifier.classify(f("The.Office.US.S02E03.720p.WEB.mkv", "Download", 22.0))
        assertEquals("The Office US", ep.title)
        assertEquals("S02E03", ep.episodeLabel)
        val dark = MediaClassifier.classify(f("Episode 4.mp4", "Series/Dark/Season 2", 52.0))
        assertEquals("Dark", dark.title)
        assertEquals("S02E04", dark.episodeLabel)
        assertEquals(
            MediaClassifier.normalizeKey("The Office US"),
            MediaClassifier.normalizeKey("the.office.us".replace('.', ' ')),
        )
    }

    @Test fun teachingAFolderFlipsBorderlineFiles() {
        val home = f("Family trip.mp4", "Videos", 95.0)
        assertEquals(MediaKind.MOVIE, kind(home))
        assertEquals(MediaKind.OTHER, MediaClassifier.classify(home, folderBias = -2.4f).kind)
    }
}
