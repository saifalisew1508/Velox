package com.saif.downloader

import android.app.DownloadManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BatchQueueTest {
    private val input = (1..4).joinToString("\n") { "https://example.org/$it.mp4" }

    @Test fun retryIncludesOnlyUnrecordedRows() = runBlocking {
        val calls = mutableListOf<String>()
        val batch = DownloadBatch.parse(input)
        val result = batch.submit { url ->
            calls.add(url)
            when (calls.size) {
                2 -> throw RecordedTransfer()
                3 -> error("Data unavailable")
            }
            -calls.size.toLong()
        }
        assertEquals(input.lines(), calls)
        assertEquals(2, result.queued)
        assertEquals(listOf(2), result.recordedLines)
        assertEquals(listOf(3), result.retry.map { it.line })
        assertEquals(listOf(input.lines()[2]), result.retry.map { it.url })
    }

    @Test fun cancellationStopsBeforeTheNextAdmission() {
        var calls = 0
        assertThrows(CancellationException::class.java) {
            runBlocking {
                DownloadBatch.parse(input).submit {
                    calls++
                    throw CancellationException()
                }
            }
        }
        assertEquals(1, calls)
    }

    @Test fun badInputNeverCallsTheEngine() {
        var calls = 0
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { DownloadBatch.parse(input + "\nfile://abc").submit { calls++; -1L } }
        }
        assertEquals(0, calls)
    }

    @Test fun rejectionCannotOverwriteReplacementOrStartedWork() {
        val row = TransferDatabase.Job().apply {
            work = "new"
            status = DownloadManager.STATUS_PENDING
            payload = "sealed"
            bytes = 200
        }
        assertFalse(row.pauseRejectedRequest("old"))
        row.status = DownloadManager.STATUS_RUNNING
        assertFalse(row.pauseRejectedRequest("new"))
        row.status = DownloadManager.STATUS_PENDING
        assertTrue(row.pauseRejectedRequest("new"))
        assertEquals(DownloadManager.STATUS_PAUSED, row.status)
        assertEquals("sealed", row.payload)
        assertEquals(200L, row.bytes)
    }
}
