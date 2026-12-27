package com.saif.downloader

import android.os.SystemClock
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import kotlin.coroutines.coroutineContext

internal fun trackDirectory(cache: File, id: Long) = File(cache, "tracks-$id")

internal fun trackIdentity(video: ClearPlaylist, audio: ClearPlaylist?): String =
    playlistIdentity(video.ordered().map { it.identity() } + "audio:" +
        audio?.ordered().orEmpty().map { it.identity() })

// Only truncate uncommitted bytes in our own disposable cache. The final SAF or
// MediaStore destination is never used to stage a partially downloaded track.
internal fun cachedSegments(file: File, next: Int, saved: Long, count: Int): Int {
    val usable = next in 1..count && saved > 0 && file.length() >= saved
    val end = if (usable) saved else 0L
    if (file.length() != end) RandomAccessFile(file, "rw").use { it.setLength(end) }
    return if (usable) next else 0
}

internal fun HttpURLConnection.transferLength(offset: Long, previous: Long, key: String, tag: String?): Long {
    if (offset == 0L) return when (responseCode) {
        200 -> contentLengthLong
        206 -> fullFileRange(getHeaderField("Content-Range")) ?: error("Partial file received")
        else -> error("Invalid download response")
    }
    if (!contentEncoding.isNullOrBlank() && !contentEncoding.equals("identity", true)) {
        throw RestartRequired("Cannot resume encoded response. Choose Restart.")
    }
    return remainingTotal(responseCode, getHeaderField("Content-Range"), offset, previous, key, tag, contentLengthLong)
        ?: throw RestartRequired("Server cannot resume this file. Choose Restart.")
}

internal fun HttpURLConnection.transferValidator(): String? =
    if (contentEncoding.isNullOrBlank() || contentEncoding.equals("identity", true))
        validator(getHeaderField("ETag"), getHeaderField("Last-Modified")) else null

internal class TrackCache(
    private val root: File,
    private val store: StreamStore,
    private val id: Long,
    private val control: TransferControl,
    private val connect: (String, Long, String) -> HttpURLConnection,
    private val disconnect: (HttpURLConnection) -> Unit,
    private val fetch: suspend (MediaPart) -> File
) {
    private var completed = 0L

    fun prepare(video: ClearPlaylist, audio: ClearPlaylist?) {
        val identity = trackIdentity(video, audio)
        check(root.isDirectory || root.mkdirs()) { "Cannot create track cache" }
        store.update(id) { job ->
            if (job.optBoolean("pause")) throw TransferPaused()
            if (job.has("identity") || (job.has("trackSet") && job.optString("trackSet") != identity)) {
                throw RestartRequired("Media tracks changed. Choose Restart.")
            }
            job.put("paired", true).put("trackSet", identity)
        }
    }

    suspend fun save(name: String, playlist: ClearPlaylist): File {
        control.checkRunning()
        val parts = playlist.ordered()
        val file = File(root, name)
        val state = store.get(id)?.optJSONObject(name) ?: JSONObject()
        val next = state.optInt("next")
        val bytes = state.optLong("bytes")
        if (next == parts.size && bytes > 0 && file.length() == bytes) {
            completed += bytes
            return file
        }

        if (parts.size == 1 && parts.first().range == null) {
            single(parts.first(), file, state)
        } else {
            var index = cachedSegments(file, next, bytes, parts.size)
            FileOutputStream(file, true).use { out ->
                while (index < parts.size) {
                    control.checkRunning()
                    val batch = orderedBatch(parts.subList(index, minOf(index + 3, parts.size)), fetch)
                    for (chunk in batch) {
                        coroutineContext.ensureActive()
                        control.checkRunning()
                        chunk.inputStream().use { it.copyTo(out, 65536) }
                        chunk.delete()
                    }
                    index += batch.size
                    checkpoint(file, index, "$name · $index / ${parts.size}")
                }
            }
        }
        completed += file.length()
        return file
    }

    private fun checkpoint(file: File, index: Int, detail: String) {
        val bytes = file.length()
        store.update(id) {
            it.put(file.name, JSONObject().put("next", index).put("bytes", bytes))
                .put("bytes", completed + bytes).put("detail", detail)
        }
    }

    private suspend fun single(part: MediaPart, file: File, state: JSONObject) {
        val key = state.optString("validator")
        val previous = state.optLong("total", -1)
        // If a cache file vanished, or no validator was supplied, refetch this track only.
        val offset = file.length().takeIf {
            key.isNotBlank() && (previous < 0 || it < previous)
        } ?: 0L
        val c = connect(part.url, offset, key)
        try {
            val type = c.contentType.orEmpty().lowercase()
            require(!type.startsWith("text/") && !type.contains("json")) { "Invalid track response" }
            val tag = c.transferValidator()
            val total = c.transferLength(offset, previous, key, tag)
            c.inputStream.use { input ->
                FileOutputStream(file, offset > 0).use { out ->
                    check(out.channel.size() == offset) { "Track cache changed" }
                    val checkpoint = JSONObject().put("total", total)
                        .put("validator", tag ?: key.takeIf { offset > 0 })
                    store.update(id) { it.put(file.name, checkpoint).put("detail", file.name) }
                    val buffer = ByteArray(65536)
                    var last = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        control.checkRunning()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        val now = SystemClock.elapsedRealtime()
                        if (now - last >= 800) {
                            last = now
                            store.update(id) { it.put("bytes", completed + file.length()) }
                        }
                    }
                }
            }
            control.checkRunning()
            check(file.length() > 0 && (total < 0 || file.length() == total)) { "Incomplete media track" }
            checkpoint(file, 1, file.name)
        } finally {
            disconnect(c)
        }
    }
}
