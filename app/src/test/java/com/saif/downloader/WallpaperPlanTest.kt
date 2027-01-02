package com.saif.downloader

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class WallpaperPlanTest {
    @Test fun retireBundledVideosWithoutChangingImports() {
        assertEquals(ADAPTIVE_WALL, savedWallpaper("file:///android_asset/Prism%20Flow.mp4"))
        for (value in listOf("file:///private/user.mp4", CRYSTAL_DAY, CRYSTAL_NIGHT, DAILY_WALL)) {
            assertEquals(value, savedWallpaper(value))
        }
    }

    @Test fun matchLayoutAndTheme() {
        assertEquals("Circuit Lines", resolveWallpaper(ADAPTIVE_WALL, false, false, 0L))
        assertEquals("Vector Waves", resolveWallpaper(ADAPTIVE_WALL, true, false, 0L))
        assertEquals("Pearl Tiles", resolveWallpaper(ADAPTIVE_WALL, false, true, 0L))
        assertEquals("Blue Satin", resolveWallpaper(ADAPTIVE_WALL, true, true, 0L))
    }

    @Test fun rolloverIsLocalSevenEvenOnNewYear() {
        val morning = LocalDateTime.of(2027, 1, 1, 7, 0)
        assertEquals(wallpaperDay(morning) - 1, wallpaperDay(morning.minusSeconds(1)))
        assertEquals(wallpaperDay(morning), wallpaperDay(morning.plusHours(23)))
    }

    @Test fun rotateEntireCollectionAndKeepManualSelections() {
        for (dark in listOf(false, true)) {
            val names = if (dark) nightArt else dayArt
            val cycle = (-2L..2L).map { resolveWallpaper(DAILY_WALL, dark, true, it) }
            assertEquals(names.toSet(), cycle.toSet())
            for (manual in listOf("Plain", "file:///wall.jpg", names.last())) {
                assertEquals(manual, resolveWallpaper(manual, dark, false, 10L))
            }
        }
    }
}
