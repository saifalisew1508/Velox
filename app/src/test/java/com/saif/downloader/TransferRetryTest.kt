package com.saif.downloader

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException

class TransferRetryTest {
    @Test fun retriesAreBoundedAndOnlyForTransientResponses() {
        for (code in listOf(408, 425, 429, 500, 502, 503, 504)) {
            repeat(3) { assertTrue(retryable(MediaHttpException(code), it)) }
            assertFalse(retryable(MediaHttpException(code), 3))
        }
        for (code in listOf(400, 401, 403, 404, 410, 416, 501)) {
            assertFalse(retryable(MediaHttpException(code), 0))
        }
        assertFalse(retryable(IOException("Full disk"), 0))
        assertFalse(retryable(TransferPaused(), 0))
        assertThrows(SSLHandshakeException::class.java) { networkRead { throw SSLHandshakeException("cert") } }
        val timedOut = assertThrows(NetworkInterrupted::class.java) { networkRead { throw SocketTimeoutException() } }
        assertTrue(retryable(timedOut, 1))
        assertThrows(NetworkInterrupted::class.java) { checkBodyLength(1, 20) }
        assertThrows(IllegalStateException::class.java) { checkBodyLength(21, 20) }
    }

    @Test fun replayRequiresAUsableLinkAndAnExactCheckpoint() {
        val job = JSONObject().put("file", true).put("output", "partial").put("total", 50)
        assertFalse(job.safeToReplay(10, true))
        job.put("validator", "tag")
        assertTrue(job.safeToReplay(10, true))
        assertFalse(job.safeToReplay(50, true))
        assertFalse(job.safeToReplay(10, false))
        assertFalse(job.put("attachment", true).safeToReplay(0, true))
        assertFalse(job.put("pause", true).safeToReplay(10, true))
        val hls = JSONObject().put("identity", "manifest").put("bytes", 25).put("output", "partial")
        assertTrue(hls.safeToReplay(25, true))
        assertFalse(hls.safeToReplay(17, true))
    }
}
