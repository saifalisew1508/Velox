package com.saif.downloader

import java.time.LocalDateTime

internal const val ADAPTIVE_WALL = "Adaptive"
internal const val DAILY_WALL = "Daily"
internal val dayArt = listOf("Circuit Lines", "Pearl Tiles", "Scientific Network", "White Ribbons", "Light Vector Waves")
internal val nightArt = listOf("Vector Waves", "Blue Satin", "Digital Tiles", "Neon Panels", "Aurora Waves")

internal fun wallpaperDay(now: LocalDateTime) = now.minusHours(7).toLocalDate().toEpochDay()

internal fun resolveWallpaper(choice: String, dark: Boolean, wide: Boolean, day: Long): String {
    val art = if (dark) nightArt else dayArt
    val start = if (wide) 1 else 0
    return when (choice) {
        ADAPTIVE_WALL -> art[start]
        DAILY_WALL -> art[Math.floorMod(day + start, art.size.toLong()).toInt()]
        else -> choice
    }
}

internal const val CRYSTAL_DAY = "Crystal Day"
internal const val CRYSTAL_NIGHT = "Crystal Night"

internal fun savedWallpaper(value: String) =
    if (value.startsWith("file:///android_asset/")) ADAPTIVE_WALL else value
