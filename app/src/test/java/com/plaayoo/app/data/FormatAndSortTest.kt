package com.plaayoo.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatAndSortTest {

    @Test fun durationFormatting() {
        assertEquals("00:00", formatDuration(0))
        assertEquals("00:59", formatDuration(59_999))
        assertEquals("01:05", formatDuration(65_000))
        assertEquals("1:00:00", formatDuration(3_600_000))
        assertEquals("2:03:04", formatDuration((2 * 3600 + 3 * 60 + 4) * 1000L))
        assertEquals("--:--", formatDuration(-1))
    }

    @Test fun sizeFormatting() {
        assertEquals("0 B", formatSize(0))
        assertEquals("512 B", formatSize(512))
        assertEquals("1.5 MB", formatSize(1_572_864))
        assertEquals("2.00 GB", formatSize(2L * 1024 * 1024 * 1024))
    }

    @Test fun naturalSortPutsEpisode2BeforeEpisode10() {
        val names = listOf("Episode 10.mkv", "Episode 2.mkv", "episode 1.mkv", "Episode 02b.mkv")
        val sorted = names.sortedWith { a, b -> compareNatural(a, b) }
        assertEquals(listOf("episode 1.mkv", "Episode 2.mkv", "Episode 02b.mkv", "Episode 10.mkv"), sorted)
    }

    @Test fun naturalSortIsCaseInsensitiveAndHandlesPrefixes() {
        assertTrue(compareNatural("abc", "ABD") < 0)
        assertTrue(compareNatural("movie", "movie 2") < 0)
        assertEquals(0, compareNatural("S01E05", "S01E05"))
    }
}
