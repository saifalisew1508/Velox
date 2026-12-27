package com.saif.downloader

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TrackCacheTest {
    @Test fun audioSelectionAndByteRangesBelongToTheCheckpoint() {
        val first = ClearPlaylist(listOf(MediaPart("v", 0L..30L)), null)
        val second = ClearPlaylist(listOf(MediaPart("v", 31L..60L)), null)
        assertNotEquals(trackIdentity(first, first), trackIdentity(first, second))
        assertNotEquals(trackIdentity(first, null), trackIdentity(second, null))
        assertEquals(trackIdentity(first, second), trackIdentity(first.copy(), second.copy()))
    }

    @Test fun discardUncommittedTailAndRefetchAnEvictedTrack() {
        val file = File.createTempFile("track", ".part")
        try {
            file.writeText("abcXYZ")
            assertEquals(3, cachedSegments(file, 3, 3, 7))
            assertEquals("abc", file.readText())
            file.writeText("ab")
            assertEquals(0, cachedSegments(file, 3, 3, 7))
            assertEquals(0L, file.length())
            file.delete()
            assertEquals(0, cachedSegments(file, 3, 3, 7))
        } finally {
            file.delete()
        }
    }
}
