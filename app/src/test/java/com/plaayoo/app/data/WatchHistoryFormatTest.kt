package com.plaayoo.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WatchHistoryFormatTest {
    @Test fun exportThenImportKeepsEverything() {
        val list = listOf(
            WatchEntry("1", "Dark", MediaKind.EPISODE, "dark", 1000, 2000, listOf("S01E01", "S01E02"), 1),
            WatchEntry("2", "Inception (2010)", MediaKind.MOVIE, "inception", 3000, 4000, emptyList(), 3),
        )
        assertEquals(list, WatchHistory.parse(WatchHistory.toJson(list)))
    }

    @Test fun rejectsOtherFiles() {
        assertThrows(IllegalArgumentException::class.java) { WatchHistory.parse("""{"entries":[]}""") }
        assertThrows(IllegalArgumentException::class.java) { WatchHistory.parse("not json") }
    }
}

class WatchHistoryStoreTest {
    private fun fresh(): java.io.File = kotlin.io.path.createTempDirectory("wh").toFile().also { WatchHistory.initIn(it) }

    @org.junit.Test fun savesLogsEpisodesAndSurvivesRestart() {
        val dir = fresh()
        WatchHistory.record("Dark (my fav)", MediaKind.EPISODE, "dark", "S01E01")
        WatchHistory.record("", MediaKind.EPISODE, "dark", "S01E02")
        WatchHistory.record("Inception (2010)", MediaKind.MOVIE, "inception", null)
        WatchHistory.record("Inception (2010)", MediaKind.MOVIE, "inception", null)
        WatchHistory.initIn(dir) // reload from disk
        val dark = WatchHistory.find("dark")!!
        assertEquals("Dark (my fav)", dark.name)
        assertEquals(listOf("S01E01", "S01E02"), dark.episodes)
        assertEquals(2, WatchHistory.find("inception")!!.timesWatched)
        org.junit.Assert.assertFalse(WatchHistory.shouldAsk("dark"))
    }

    @org.junit.Test fun declinedTitlesAreNotAskedAgain() {
        fresh()
        org.junit.Assert.assertTrue(WatchHistory.shouldAsk("tenet"))
        WatchHistory.decline("tenet")
        org.junit.Assert.assertFalse(WatchHistory.shouldAsk("tenet"))
    }

    @org.junit.Test fun importMergesWithExisting() {
        fresh()
        WatchHistory.record("Dark", MediaKind.EPISODE, "dark", "S01E01")
        val other = WatchHistory.toJson(listOf(
            WatchEntry("x", "Dark", MediaKind.EPISODE, "dark", 1, 2, listOf("S01E03")),
            WatchEntry("y", "Arrival (2016)", MediaKind.MOVIE, "arrival", 1, 2),
        ))
        assertEquals(2, WatchHistory.importJson(other))
        assertEquals(listOf("S01E01", "S01E03"), WatchHistory.find("dark")!!.episodes)
        assertEquals(2, WatchHistory.entries.value.size)
    }
}
