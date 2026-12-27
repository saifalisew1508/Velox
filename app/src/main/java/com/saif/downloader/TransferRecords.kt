package com.saif.downloader

import android.content.SharedPreferences
import com.saif.downloader.TransferDatabase.Flags
import com.saif.downloader.TransferDatabase.Job
import org.json.JSONObject

// Keep format-specific state lossless across upgrades. Only the already protected
// record may be split into columns. A worker always receives a fresh JSON object.
internal fun TransferSecrets.toRow(id: Long, record: JSONObject): Job {
    check(!record.optBoolean("sourceLocked")) { "Unlock the device and retry." }
    return protectedRow(id, JSONObject(encode(id, record)))
}

private fun protectedRow(id: Long, saved: JSONObject): Job = Job().apply {
    this.id = id
    status = saved.getInt("status")
    pause = saved.optBoolean("pause")
    bytes = saved.optLong("bytes")
    total = saved.optLong("total", -1L)
    nextSegment = saved.optInt("next")
    work = saved.optString("work").takeIf { it.isNotEmpty() }
    output = saved.optString("output").takeIf { it.isNotEmpty() }
    detail = saved.optString("detail").takeIf { it.isNotEmpty() }
    for (field in listOf("status", "pause", "bytes", "total", "next", "work", "output", "detail")) {
        saved.remove(field)
    }
    payload = saved.toString()
}

internal fun Job.protectedRecord(): JSONObject = JSONObject(payload)
    .put("status", status)
    .put("pause", pause)
    .put("bytes", bytes)
    .put("total", total)
    .put("next", nextSegment)
    .put("work", work)
    .put("output", output)
    .put("detail", detail)

internal fun TransferSecrets.importRow(id: Long, raw: String): Job =
    protectedRow(id, forImport(id, JSONObject(raw)))

internal const val LOCKED_SOURCE = "Download key unavailable. Unlock the device and resume."

// All access, including workers starting before the activity, is under StreamStore.lock.
internal class TransferImport(
    private val preferences: SharedPreferences,
    private val jobs: TransferDatabase.Jobs,
    private val secrets: TransferSecrets
) {
    private var scanned = false
    private val deferred = mutableMapOf<Long, JSONObject>()

    fun run() {
        if (scanned && deferred.isEmpty()) return
        val ready = mutableListOf<Job>()
        val cleanup = mutableListOf<String>()
        val retry = mutableMapOf<Long, JSONObject>()
        for ((key, raw) in preferences.all) {
            val id = key.toLongOrNull() ?: continue
            if (id >= 0 || key != id.toString() || raw !is String) continue
            if (!jobs.imported(id)) {
                val row = try {
                    secrets.importRow(id, raw)
                } catch (_: Exception) {
                    // Never delete an unreadable preference or fall back to plaintext in Room.
                    val visible = runCatching { JSONObject(raw) }.getOrNull() ?: continue
                    if (!visible.has("status") || !secrets.legacy(visible)) continue
                    secrets.hideRequest(visible)
                    if (visible.runnableBy(visible.optString("work"))) visible.markPaused(LOCKED_SOURCE)
                    retry[id] = visible
                    continue
                }
                ready.add(row)
            }
            cleanup.add(key)
        }
        // Receipt and insert are one transaction. Only acknowledge after commit.
        if (ready.isNotEmpty()) jobs.importLegacy(ready)
        if (cleanup.isNotEmpty()) {
            val editor = preferences.edit()
            cleanup.forEach { editor.remove(it) }
            // A failed disk write is retried on the next process start via the receipts.
            editor.commit()
        }
        deferred.clear()
        deferred.putAll(retry)
        scanned = true
    }

    fun locked(id: Long): JSONObject? = deferred[id]?.let { JSONObject(it.toString()) }
    fun lockedIds(): Set<Long> = deferred.keys
}

private val legacyFlag = Regex("""(hidden|queued|handled)_(-?[0-9]+)""")

// Called once per process under StreamStore.lock. INSERT IGNORE keeps a consumed
// completion consumed if the process dies between Room and preference cleanup.
internal fun importTransferFlags(preferences: SharedPreferences, jobs: TransferDatabase.Jobs) {
    val values = preferences.all
    val keys = mutableListOf<String>()
    val ids = mutableSetOf<Long>()
    for ((key, value) in values) {
        if (value !is Boolean) continue
        val match = legacyFlag.matchEntire(key) ?: continue
        val id = match.groupValues[2].toLongOrNull() ?: continue
        if (id.toString() != match.groupValues[2]) continue
        keys.add(key)
        ids.add(id)
    }
    if (ids.isEmpty()) return
    jobs.importFlags(ids.map { jobId ->
        Flags().apply {
            id = jobId
            hidden = values["hidden_$jobId"] == true
            completionPending = values["queued_$jobId"] == true && values["handled_$jobId"] != true
        }
    })
    val cleanup = preferences.edit()
    keys.forEach { cleanup.remove(it) }
    cleanup.commit()
}
