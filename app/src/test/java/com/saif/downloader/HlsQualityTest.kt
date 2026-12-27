package com.saif.downloader

import android.app.DownloadManager
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HlsQualityTest {
    private val low = MediaVariant("480p", 700000, "https://example.org/low?token=one",
        "854 × 480", audioUrl = "https://example.org/audio")
    private val high = MediaVariant("1080p", 3700000, "https://example.org/high", "1920 × 1080")

    @Test fun waitsForSelectionWithoutSavingTheVariantUrls() {
        val options = hlsOptions(listOf(low, high, high.copy(audioMissing = true)))
        val job = JSONObject()
        assertNull(job.resolveQuality(options))
        assertFalse(job.toString().contains("example.org"))
        assertEquals(DownloadManager.STATUS_PAUSED, job.optInt("status"))
        val saved = JSONObject(job.toString())
        val choices = saved.qualityChoices()
        assertEquals(2, choices.size)
        assertThrows(IllegalArgumentException::class.java) { saved.chooseQuality(null) }
        assertThrows(IllegalArgumentException::class.java) { saved.chooseQuality("stale") }
        saved.chooseQuality(choices.first { it.label.startsWith("480p") }.key)
        val fresh = low.copy(url = "https://example.org/low?token=two")
        assertEquals(fresh, saved.resolveQuality(hlsOptions(listOf(high, fresh))))
        assertTrue(saved.qualityChoices().isEmpty())
        assertNull(saved.resolveQuality(hlsOptions(listOf(high))))
    }

    @Test fun resumeAllCannotBypassQualityAndOnlyOneUsableVariantCanAutoStart() {
        val job = JSONObject()
        assertEquals(low, job.resolveQuality(hlsOptions(listOf(low, high.copy(audioMissing = true)))))
        job.put("output", "partial")
        assertThrows(RestartRequired::class.java) { job.resolveQuality(hlsOptions(listOf(high))) }
        val paused = Transfer(-1L, "film", "", "video/mp4", DownloadManager.STATUS_PAUSED, 0, 0, -1)
        val waiting = paused.copy(id = -2L, qualities = hlsOptions(listOf(low, high)).map { it.choice })
        assertEquals(listOf(-1L), listOf(waiting, paused).batchIds(true))
    }
}
