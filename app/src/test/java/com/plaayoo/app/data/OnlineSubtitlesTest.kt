package com.plaayoo.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

class OnlineSubtitlesTest {
    @Test fun cleansReleaseNames() {
        assertEquals("The Movie 2019", cleanTitleForSearch("The.Movie.2019.1080p.WEB-DL.x264.mkv"))
        assertEquals("Show Name S02E05", cleanTitleForSearch("Show_Name_S02E05_720p_HDTV.mp4"))
        assertEquals("Holiday Clip", cleanTitleForSearch("Holiday Clip.mp4"))
        assertEquals("Film 2001", cleanTitleForSearch("[Film] (2001) BluRay.avi"))
    }

    @Test fun hashOfZeroFileIsItsSize() {
        val f = File.createTempFile("zero", ".bin").apply { deleteOnExit(); writeBytes(ByteArray(200_000)) }
        RandomAccessFile(f, "r").channel.use { ch ->
            assertEquals(String.format("%016x", 200_000L), OpenSubtitles.movieHash(ch, f.length()))
        }
    }

    @Test fun hashSumsHeadAndTailAsLittleEndianLongs() {
        val size = 131_072 // exactly head + tail, no overlap
        val bytes = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        bytes.putLong(0, 5L)              // in the first 64 KiB
        bytes.putLong(size - 8, 7L)       // in the last 64 KiB
        val f = File.createTempFile("pattern", ".bin").apply { deleteOnExit(); writeBytes(bytes.array()) }
        RandomAccessFile(f, "r").channel.use { ch ->
            assertEquals(String.format("%016x", size + 5L + 7L), OpenSubtitles.movieHash(ch, size.toLong()))
        }
    }

    @Test fun tooSmallFilesHaveNoHash() {
        val f = File.createTempFile("tiny", ".bin").apply { deleteOnExit(); writeBytes(ByteArray(10)) }
        RandomAccessFile(f, "r").channel.use { ch -> assertNull(OpenSubtitles.movieHash(ch, 10)) }
    }
}
