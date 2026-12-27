package com.saif.downloader

import android.app.DownloadManager
import androidx.work.WorkInfo
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LiveTransfersTest {
    @Test fun persistedPauseSurvivesRedeliveryAndOnlyFreshWorkCanRun() {
        for (kind in listOf("file", "player", "paired", "attachment", "stream")) {
            val record = JSONObject().put(kind, true).put("work", "first")
                .put("status", DownloadManager.STATUS_RUNNING).put("bytes", 77)
            record.markPaused()
            // Recreate from saved JSON without a worker, coroutine, or live hold.
            val restored = JSONObject(record.toString())
            assertFalse(kind, restored.runnableBy("first"))
            restored.queueAs("second")
            assertFalse(kind, restored.runnableBy("first"))
            assertTrue(kind, restored.runnableBy("second"))
            assertEquals(77L, restored.getLong("bytes"))
            assertFalse(restored.getBoolean("pause"))
            for (terminal in listOf(DownloadManager.STATUS_FAILED, DownloadManager.STATUS_SUCCESSFUL)) {
                assertFalse(restored.put("status", terminal).runnableBy("second"))
            }
        }
    }

    @Test fun stopReleasesOnlyThisWorkersOpenHandles() {
        val first = TransferControl()
        val other = TransferControl()
        var closed = 0
        first.track("done") { fail("Already closed") }
        first.forget("done")
        first.track("broken") { error("Close failed") }
        first.track("in progress") { closed++ }
        other.track("other") { fail("Wrong transfer") }
        first.stop()
        first.stop()
        assertEquals(1, closed)
        assertThrows(TransferPaused::class.java) { first.track("late") { closed++ } }
        assertEquals(2, closed)
        assertThrows(TransferPaused::class.java) { first.checkRunning() }
        other.checkRunning()
    }

    @Test fun foregroundTimeoutDoesNotRescheduleOrOverwriteANewerRequest() {
        val job = JSONObject().put("work", "old").put("bytes", 57)
            .put("status", DownloadManager.STATUS_RUNNING)
        job.pauseForSystemStop("old", WorkInfo.STOP_REASON_CONSTRAINT_CONNECTIVITY, false)
        assertTrue(job.runnableBy("old"))
        job.pauseForSystemStop("old", WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT, false)
        assertFalse(job.runnableBy("old"))
        assertEquals(DownloadManager.STATUS_PAUSED, job.optInt("status"))
        assertEquals(57L, job.optLong("bytes"))
        job.queueAs("new")
        job.pauseForSystemStop("old", WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT, false)
        assertTrue(job.runnableBy("new"))
        job.pauseForSystemStop("new", WorkInfo.STOP_REASON_NOT_STOPPED, true)
        assertFalse(job.runnableBy("new"))
    }
}
