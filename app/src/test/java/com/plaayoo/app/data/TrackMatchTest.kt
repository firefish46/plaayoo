package com.plaayoo.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackMatchTest {
    private data class T(val label: String, val lang: String?)
    private fun match(tracks: List<T>, choice: TrackMemory.Choice) = matchTrack(tracks, choice, { it.label }, { it.lang })

    private val tracks = listOf(T("English · AAC · 5.1", "en"), T("Hindi · AAC · 5.1", "hi"), T("Commentary", "en"))

    @Test fun matchesSameLabelFirst() {
        assertEquals(tracks[1], match(tracks, TrackMemory.Choice(0, "xx", "Hindi · AAC · 5.1")))
    }

    @Test fun fallsBackToUniqueLanguage() {
        // Label differs (e.g. VLC names tracks differently), but only one Hindi track exists.
        assertEquals(tracks[1], match(tracks, TrackMemory.Choice(0, "hi", "Track 2 - [Hindi]")))
    }

    @Test fun ambiguousLanguageFallsBackToPosition() {
        assertEquals(tracks[2], match(tracks, TrackMemory.Choice(2, "en", "something else")))
    }

    @Test fun outOfRangePositionGivesNothing() {
        assertNull(match(tracks, TrackMemory.Choice(9, null, "missing")))
    }
}
