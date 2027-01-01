package com.saif.downloader

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import androidx.work.*
import com.saif.downloader.TransferDatabase.Job
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.json.JSONObject

// Keep single-use addresses in memory. Persist transfer state independently of this cache.
internal object LiveTransfers {
    data class Links(
        val link: String,
        val page: String?,
        val poster: String? = null,
        val frame: String? = null,
    )

    val links =
        java.util.Collections.synchronizedMap(
            object : LinkedHashMap<Long, Links>() {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Links>?) =
                    size > 48
            },
        )
}

internal fun JSONObject.runnableBy(workId: String): Boolean =
    optString("work") == workId &&
        when (optInt("status")) {
            DownloadManager.STATUS_PENDING,
            DownloadManager.STATUS_RUNNING -> true
            else -> false
        }

internal fun JSONObject.markPaused(detail: String = "Paused") {
    put("pause", false).put("status", DownloadManager.STATUS_PAUSED).put("detail", detail)
}

internal fun JSONObject.queueAs(workId: String) {
    put("work", workId)
        .put("pause", false)
        .put("status", DownloadManager.STATUS_PENDING)
        .put("detail", "Queued")
}

internal fun JSONObject.pauseForSystemStop(workId: String, reason: Int, startDenied: Boolean) {
    if (!runnableBy(workId)) return
    when {
        optBoolean("pause") -> markPaused()
        reason == WorkInfo.STOP_REASON_FOREGROUND_SERVICE_TIMEOUT ->
            markPaused("Background time limit reached. Open Velox and resume.")
        startDenied -> markPaused("Android blocked background work. Open Velox and resume.")
    }
}

internal class TransferStillClosing : IllegalStateException()

internal class TransferImportPending : IllegalStateException()

class StreamStore(private val context: Context) {
    private val jobs by lazy {
        val dao = TransferDatabase.get(context).jobs()
        if (!flagsImported) {
            val settings = context.getSharedPreferences("downloader_settings", Context.MODE_PRIVATE)
            importTransferFlags(settings, dao)
            flagsImported = true
        }
        dao
    }
    private val migration by lazy {
        TransferImport(
            context.getSharedPreferences("stream_jobs", Context.MODE_PRIVATE),
            jobs,
            secrets,
        )
    }

    companion object {
        private val lock = Any()
        private var flagsImported = false
        private val secrets = TransferSecrets()
        private val active = mutableMapOf<String, TransferControl>()
    }

    // Admission and pause share the record lock. A redelivered or obsolete request
    // must not open the network or touch a destination after Pause/Resume.
    internal fun begin(id: Long, workId: String, control: TransferControl): JSONObject? =
        synchronized(lock) {
            val job = get(id) ?: return@synchronized null
            if (job.optBoolean("sourceLocked") && migration.locked(id) != null)
                throw TransferImportPending()
            if (!job.runnableBy(workId)) return@synchronized null
            if (workId in active) throw TransferStillClosing()
            if (job.optBoolean("pause")) {
                job.markPaused()
                check(put(id, job))
                return@synchronized null
            }
            active[workId] = control
            job
        }

    internal fun end(id: Long, workId: String, reason: Int, startDenied: Boolean) =
        synchronized(lock) {
            active.remove(workId)
            val job = get(id) ?: return@synchronized
            if (!job.runnableBy(workId)) return@synchronized
            job.pauseForSystemStop(workId, reason, startDenied)
            if (job.optInt("status") == DownloadManager.STATUS_PAUSED) check(put(id, job))
        }

    private fun readRecord(row: Job): JSONObject {
        val saved = row.protectedRecord()
        return try {
            secrets.decode(row.id, saved)
        } catch (_: Exception) {
            // Do not re-encode a locked request. Pause only the scheduling fields
            // and leave both the destination and the original envelope intact.
            if (saved.runnableBy(saved.optString("work"))) {
                saved.markPaused(LOCKED_SOURCE)
                row.pause = false
                row.status = DownloadManager.STATUS_PAUSED
                row.detail = LOCKED_SOURCE
                jobs.save(row)
            }
            secrets.hideRequest(saved)
            saved
        }
    }

    fun get(id: Long): JSONObject? =
        synchronized(lock) {
            migration.run()
            jobs.read(id)?.let(::readRecord) ?: migration.locked(id)
        }

    internal fun flags() = synchronized(lock) { jobs.flags().associateBy { it.id } }

    internal fun claimCompletion(id: Long) = synchronized(lock) { jobs.claimCompletion(id) == 1 }

    internal fun hide(id: Long) = synchronized(lock) { jobs.hide(id) }

    internal fun forgetSystemFlags(id: Long) = synchronized(lock) { jobs.deleteFlags(id) }

    private fun insertQueued(id: Long, record: JSONObject): Boolean = synchronized(lock) {
        migration.run()
        check(migration.locked(id) == null) { LOCKED_SOURCE }
        jobs.queue(secrets.toRow(id, record))
        true
    }

    fun put(id: Long, record: JSONObject): Boolean =
        synchronized(lock) {
            migration.run()
            check(migration.locked(id) == null) { LOCKED_SOURCE }
            jobs.save(secrets.toRow(id, record))
            if (
                record.optBoolean("private") &&
                    record.optInt("status") == DownloadManager.STATUS_SUCCESSFUL
            ) {
                LiveTransfers.links.remove(id)
                PlayerFiles.pending.remove(id)
            }
            true
        }

    fun update(id: Long, block: (JSONObject) -> Unit) =
        synchronized(lock) {
            val record = get(id) ?: return@synchronized
            block(record)
            put(id, record)
        }

    internal fun progress(id: Long, work: String, bytes: Long) =
        synchronized(lock) {
            // A late write must not revive a removed job or modify its replacement.
            jobs.progress(id, work, DownloadManager.STATUS_RUNNING, bytes)
        }

    private data class Snapshot(val row: Job, val transfer: Transfer) {
        fun matches(other: Job) =
            !row.pause &&
                row.status == other.status &&
                row.work == other.work &&
                row.pause == other.pause &&
                row.bytes == other.bytes &&
                row.total == other.total &&
                row.nextSegment == other.nextSegment &&
                row.detail == other.detail &&
                row.output == other.output &&
                row.payload == other.payload
    }

    private val cachedRows = mutableMapOf<Long, Snapshot>()

    internal fun savedOutputs(): List<String> =
        synchronized(lock) {
            migration.run()
            val pending =
                migration.lockedIds().mapNotNull { migration.locked(it)?.optString("output") }
            jobs.outputs() + pending
        }

    fun list(): List<Transfer> =
        synchronized(lock) {
            migration.run()
            val rows = jobs.all()
            val present = rows.mapTo(mutableSetOf()) { it.id }
            cachedRows.keys.retainAll(present)
            val transfers =
                rows.mapTo(mutableListOf()) { row ->
                    val id = row.id
                    val cached = cachedRows[id]
                    if (cached != null && cached.matches(row)) return@mapTo cached.transfer
                    val job = readRecord(row)
                    val work = job.optString("work")
                    // The process may have died between requesting a pause and closing the socket.
                    if (job.optBoolean("pause") && work !in active && job.runnableBy(work)) {
                        job.markPaused()
                        put(id, job)
                    }
                    val transfer = job.asTransfer(id)
                    if (!job.optBoolean("sourceLocked")) cachedRows[id] = Snapshot(row, transfer)
                    transfer
                }
            for (id in migration.lockedIds()) {
                if (id !in present) migration.locked(id)?.let { transfers.add(it.asTransfer(id)) }
            }
            transfers
        }

    private fun JSONObject.asTransfer(id: Long): Transfer {
        val hidden = optBoolean("private")
        val source = optString("url")
        val partial =
            has("output") &&
                optLong("bytes") > 0 &&
                (optInt("next") > 0 || optString("validator").isNotEmpty())
        return Transfer(
            id = id,
            name = optString("title"),
            url = if (hidden) "" else source,
            mime = optString("mime", "video/mp2t"),
            status = optInt("status", DownloadManager.STATUS_PENDING),
            reason = 0,
            bytes = optLong("bytes"),
            total = optLong("total", -1),
            stream = !optBoolean("player") && !optBoolean("file"),
            detail = optString("detail").takeIf { it.isNotBlank() },
            canContinue = !optBoolean("restartRequired") && (has("trackSet") || partial),
            site = if (hidden) "" else optString("site"),
            icon = if (hidden) "" else optString("icon"),
            qualities = qualityChoices(),
            privateDownload = hidden,
            hasRecoveryLink = source.isNotBlank() || LiveTransfers.links[id] != null,
            httpDownload =
                usesHttp(
                    source,
                    optString("audioTrack"),
                    PlayerFiles.pending[id],
                    LiveTransfers.links[id]?.link,
                ),
        )
    }

    fun source(id: Long, page: String?, icon: String?) {
        val host = page?.let { Uri.parse(it).host } ?: return
        val logo =
            icon
                ?.let { Uri.parse(it) }
                ?.takeIf { it.scheme == "https" && it.host == host && it.userInfo == null }
        update(id) {
            it.put("site", host)
                .put("icon", logo?.buildUpon()?.clearQuery()?.fragment(null)?.build()?.toString())
        }
    }

    fun enqueue(
        url: String,
        title: String,
        headers: MediaRequestContext = MediaRequestContext(),
        confirmQueued: Boolean = false,
    ): Long {
        require(validatedUrl(url) != null) { "Invalid stream URL" }
        headers.audioTrack?.let { require(validatedUrl(it) != null) { "Invalid audio URL" } }
        val id =
            synchronized(lock) {
                var id = -System.currentTimeMillis()
                while (get(id) != null) id--
                id
            }
        val request = work(id)
        check(
            insertQueued(
                id,
                JSONObject()
                    .put("private", headers.privateMode)
                    .put("url", url)
                    .put("title", safeFileName(title.ifBlank { "Video" }))
                    .put("dashKey", headers.dashKey)
                    .put("audioTrack", headers.audioTrack)
                    .put("directPair", headers.directPair)
                    .put("webmPair", headers.directPair && headers.webmPair)
                    .put("location", AppSettings(context).destination())
                    .put("referer", publicOrigin(headers.referer))
                    .put("userAgent", headers.userAgent)
                    .put("work", request.id.toString())
                    .put("status", DownloadManager.STATUS_PENDING),
            ),
        ) {
            "Could not securely record transfer"
        }
        scheduleNew(id, request, confirmQueued)
        return id
    }

    fun enqueueAttachment(
        response: org.mozilla.geckoview.WebResponse,
        name: String,
        mime: String,
        length: Long,
        page: String? = null,
        icon: String? = null,
        privateMode: Boolean = false,
    ) {
        val settings = AppSettings(context)
        val id =
            synchronized(lock) {
                var key = -System.currentTimeMillis()
                while (get(key) != null) key--
                key
            }
        // The connection is already open. Do not wait for a new network constraint.
        val request = requestFor(id).build()
        val job =
            JSONObject()
                .put("private", privateMode)
                .put("file", true)
                .put("attachment", true)
                .put("title", name)
                .put("mime", mime)
                .put("total", length)
                .put("location", settings.destination())
                .put("folder", settings.destinationLabel())
                .put("work", request.id.toString())
                .put("status", DownloadManager.STATUS_PENDING)
        LiveTransfers.links[id] = LiveTransfers.Links(response.uri, page.takeUnless { privateMode })
        Attachments.register(id, response)
        try {
            check(insertQueued(id, job)) { "Could not record transfer" }
            if (!privateMode) source(id, page, icon)
            WorkManager.getInstance(context).enqueue(request).result.get()
        } catch (e: Exception) {
            Attachments.close(id)
            update(id) {
                it.put("status", DownloadManager.STATUS_FAILED)
                    .put("detail", "Could not schedule file download")
            }
            throw e
        }
    }

    fun enqueueFile(
        url: String,
        name: String,
        mime: String?,
        location: String,
        headers: MediaRequestContext,
        confirmQueued: Boolean = false,
    ): Long {
        val id =
            synchronized(lock) {
                var key = -System.currentTimeMillis()
                while (get(key) != null) key--
                key
            }
        val request = work(id)
        check(
            insertQueued(
                id,
                JSONObject()
                    .put("private", headers.privateMode)
                    .put("file", true)
                    .put("url", url)
                    .put("title", name)
                    .put("mime", mime ?: "application/octet-stream")
                    .put("location", location)
                    .put("referer", publicOrigin(headers.referer))
                    .put("userAgent", headers.userAgent)
                    .put("work", request.id.toString())
                    .put("status", DownloadManager.STATUS_PENDING),
            ),
        ) {
            "Could not securely record transfer"
        }
        scheduleNew(id, request, confirmQueued)
        return id
    }

    fun enqueuePlayer(item: MediaLinkResult): Long {
        val id =
            synchronized(lock) {
                var key = -System.currentTimeMillis()
                while (get(key) != null) key--
                key
            }
        val request = work(id)
        val title =
            safeFileName(item.title.substringBefore('?').ifBlank { "Video" }).take(42) +
                (item.fileQuality()?.let { " " + it + "p" } ?: "")
        PlayerFiles.pending[id] = item.url
        check(
            insertQueued(
                id,
                JSONObject()
                    .put("private", item.request.privateMode)
                    .put("player", true)
                    .put("title", title)
                    .put("mime", "video/mp4")
                    .put("location", AppSettings(context).destination())
                    .put("work", request.id.toString())
                    .put("status", DownloadManager.STATUS_PENDING),
            ),
        ) {
            "Could not securely record transfer"
        }
        WorkManager.getInstance(context).enqueue(request)
        return id
    }

    private fun scheduleNew(id: Long, request: OneTimeWorkRequest, confirmQueued: Boolean) {
        if (!confirmQueued) {
            WorkManager.getInstance(context).enqueue(request)
            return
        }
        // Batch entry runs on IO. Wait only for WorkManager admission, outside the record lock.
        try {
            WorkManager.getInstance(context).enqueue(request).result.get()
        } catch (failure: Exception) {
            if (failure is InterruptedException) Thread.currentThread().interrupt()
            try {
                synchronized(lock) {
                    val key = request.id.toString()
                    val row = jobs.read(id)
                    if (key !in active && row != null && row.pauseRejectedRequest(key)) jobs.save(row)
                }
            } catch (_: Exception) {
                // The initial insert succeeded. If storage is now unavailable, keep the same ID.
            }
            throw RecordedTransfer()
        }
    }

    private fun requestFor(id: Long) =
        OneTimeWorkRequestBuilder<StreamWorker>()
            .setInputData(workDataOf("id" to id))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)

    private fun work(id: Long) =
        requestFor(id)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(
                        if (AppSettings(context).wifiOnly) NetworkType.UNMETERED
                        else NetworkType.CONNECTED,
                    )
                    .build(),
            )
            .build()

    fun recover(id: Long, restart: Boolean) =
        synchronized(lock) {
            val job = get(id) ?: error("Download no longer exists")
            check(job.optInt("status") == DownloadManager.STATUS_FAILED) {
                "Download is no longer failed"
            }
            check(!job.optBoolean("sourceLocked")) { "Unable to unlock the download source" }
            val link = job.optString("url").ifBlank { LiveTransfers.links[id]?.link.orEmpty() }
            check(validatedUrl(link) != null) {
                "Reopen the source page to obtain a fresh download link"
            }
            val request = work(id)
            if (restart) {
                job.optString("output")
                    .takeIf { it.isNotBlank() }
                    ?.let { removeOutput(context, Uri.parse(it)) }
                trackDirectory(context.cacheDir, id).deleteRecursively()
                listOf(
                        "output",
                        "identity",
                        "next",
                        "validator",
                        "bytes",
                        "total",
                        "restartRequired",
                        "paired",
                        "trackSet",
                        "Video",
                        "Audio",
                        "hlsKey",
                        "hlsChoices",
                    )
                    .forEach { job.remove(it) }
                if (job.optBoolean("player")) PlayerFiles.pending[id] = link
            } else
                check(
                    !job.optBoolean("restartRequired") &&
                        (job.has("trackSet") || (job.has("output") && job.optLong("bytes") > 0)),
                ) {
                    "No saved partial file"
                }
            job.put("recover", true)
                .put("pause", false)
                .put("work", request.id.toString())
                .put("status", DownloadManager.STATUS_PENDING)
                .put("detail", "Queued")
            check(put(id, job))
            try {
                WorkManager.getInstance(context).enqueue(request).result.get()
            } catch (e: Exception) {
                update(id) {
                    it.put("status", DownloadManager.STATUS_FAILED)
                        .put("detail", "Could not queue transfer")
                }
                throw e
            }
            Unit
        }

    fun pause(id: Long) {
        val running =
            synchronized(lock) {
                val job = get(id) ?: return
                if (job.optInt("status") != DownloadManager.STATUS_RUNNING) return
                val control = active[job.optString("work")]
                val segmented =
                    !job.optBoolean("file") &&
                        !job.optBoolean("player") &&
                        !job.optBoolean("paired")
                if (control == null) job.markPaused()
                else
                    job.put("pause", true)
                        .put(
                            "detail",
                            if (segmented) "Pausing after current segments" else "Pausing…",
                        )
                check(put(id, job)) { "Could not save pause" }
                control?.takeUnless { segmented }
            }
        running?.stop()
    }

    fun resume(id: Long, qualityKey: String? = null) =
        synchronized(lock) {
            val job = get(id) ?: error("Transfer no longer exists")
            check(job.optInt("status") == DownloadManager.STATUS_PAUSED) {
                "Transfer is not paused"
            }
            check(!job.optBoolean("sourceLocked")) {
                "Download key unavailable. Unlock the device and resume."
            }
            val previousChoices = job.optJSONArray("hlsChoices")
            job.chooseQuality(qualityKey)
            val link =
                job.optString("url").ifBlank {
                    PlayerFiles.pending[id] ?: LiveTransfers.links[id]?.link.orEmpty()
                }
            if (validatedUrl(link) == null) {
                job.put("status", DownloadManager.STATUS_FAILED)
                    .put("detail", "Session link expired. Reopen the website for a new link.")
                check(put(id, job))
                return@synchronized
            }
            val request = work(id)
            if (job.optBoolean("player")) PlayerFiles.pending[id] = link
            if (job.optBoolean("attachment")) job.put("recover", true)
            job.queueAs(request.id.toString())
            check(put(id, job)) { "Could not save resume" }
            try {
                WorkManager.getInstance(context).enqueue(request).result.get()
            } catch (e: Exception) {
                if (previousChoices != null) job.put("hlsChoices", previousChoices)
                job.markPaused("Could not queue transfer. Try again.")
                check(put(id, job))
                throw e
            }
            Unit
        }

    fun remove(id: Long) {
        val record =
            synchronized(lock) {
                val saved = get(id) ?: return
                check(migration.locked(id) == null) { LOCKED_SOURCE }
                saved
            }
        LiveTransfers.links.remove(id)
        Attachments.close(id)
        PlayerFiles.pending.remove(id)
        if (record.optInt("status") == DownloadManager.STATUS_SUCCESSFUL) {
            record
                .optString("output")
                .takeIf { it.isNotBlank() }
                ?.let { removeOutput(context, Uri.parse(it)) }
            record.remove("output")
        }
        synchronized(lock) {
            jobs.remove(id)
            secrets.forget(id)
            cachedRows.remove(id)
        }
        synchronized(lock) { active[record.optString("work")] }?.stop()
        trackDirectory(context.cacheDir, id).deleteRecursively()
        record
            .optString("work")
            .takeIf { it.isNotBlank() }
            ?.let { WorkManager.getInstance(context).cancelWorkById(UUID.fromString(it)) }
        record
            .optString("output")
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { removeOutput(context, Uri.parse(it)) } }
    }
}
