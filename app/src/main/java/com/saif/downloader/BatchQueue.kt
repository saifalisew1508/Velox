package com.saif.downloader

import android.app.DownloadManager
import com.saif.downloader.TransferDatabase.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// Room owns this row even if WorkManager could not accept it. Submitting the URL
// again would create a second row with a different transfer ID.
internal class RecordedTransfer : IllegalStateException("Check this item in Downloads")

internal fun Job.pauseRejectedRequest(requestId: String): Boolean {
    if (work != requestId || status != DownloadManager.STATUS_PENDING) return false
    status = DownloadManager.STATUS_PAUSED
    pause = false
    detail = "Could not queue transfer. Tap Resume to try again."
    return true
}

internal class BatchResult(
    val queued: Int,
    val recordedLines: List<Int>,
    val retry: List<BatchLink>,
)

internal suspend fun DownloadBatch.submit(enqueue: (String) -> Long): BatchResult {
    require(ready) { "Check the list before starting downloads" }
    val recorded = mutableListOf<Int>()
    val rejected = mutableListOf<BatchLink>()
    var queued = 0
    for (link in links) {
        currentCoroutineContext().ensureActive()
        try {
            enqueue(link.url)
            queued++
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RecordedTransfer) {
            recorded += link.line
        } catch (_: Exception) {
            // The editor retains only unrecorded inputs. Never show exception text or signed links.
            rejected += link
        }
    }
    return BatchResult(queued, recorded, rejected)
}

internal suspend fun DownloadEngine.enqueueBatch(batch: DownloadBatch) = withContext(Dispatchers.IO) {
    batch.submit { url -> enqueue(url, confirmQueued = true) }
}
