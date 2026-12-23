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
