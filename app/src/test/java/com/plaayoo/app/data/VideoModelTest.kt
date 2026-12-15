package com.plaayoo.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoModelTest {
    @Test fun resolutionLabels() {
        assertEquals("1080p", resolutionLabel(1920, 1080))
        assertEquals("1080p", resolutionLabel(1080, 1920)) // portrait phone video
        assertEquals("720p", resolutionLabel(1280, 720))
        assertEquals("4K", resolutionLabel(3840, 2160))
        assertEquals("360p", resolutionLabel(640, 360))
        assertEquals("", resolutionLabel(0, 0))
    }

    @Test fun extensionIsLowercased() {
        assertEquals("mkv", extensionOf("Movie.Name.2024.MKV"))
        assertEquals("", extensionOf("noext"))
    }
}
