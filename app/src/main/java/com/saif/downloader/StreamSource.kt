package com.saif.downloader

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Network and muxing resources have the lifetime and cancellation control of a single worker. */
internal class StreamSource(
    private val cacheDir: File,
    private val store: StreamStore,
    private val id: Long,
    private val workId: String,
    private val control: TransferControl,
) {
    private val requestContext by lazy {
        val j = store.get(id)
        MediaRequestContext(
            j?.optString("referer")?.takeIf { it.isNotBlank() },
            j?.optString("userAgent")?.takeIf { it.isNotBlank() },
        )
    }

    fun disconnect(connection: HttpURLConnection) {
        control.forget(connection)
        connection.disconnect()
    }

    fun connection(
        url: String,
        offset: Long = 0,
        key: String = "",
        span: LongRange? = null,
    ): HttpURLConnection {
        var current = validatedUrl(url) ?: error("Invalid URL")
        repeat(5) {
            val c = URL(current).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.useCaches = false
            requestContext.headers(current).forEach { (name, value) ->
                c.setRequestProperty(name, value)
            }
            c.setRequestProperty("Accept-Encoding", "identity")
            if (span != null) c.setRequestProperty("Range", "bytes=${span.first}-${span.last}")
            else if (offset > 0) {
                c.setRequestProperty("Range", "bytes=$offset-")
                c.setRequestProperty("If-Range", key)
            }
            control.track(c) { c.disconnect() }
            val code =
                try {
                    networkRead { c.responseCode }
                } catch (e: Exception) {
                    disconnect(c)
                    throw e
                }
            if (code in 300..399) {
                val next = c.getHeaderField("Location")
                disconnect(c)
                current = resolveMediaRedirect(current, next) ?: error("Invalid redirect")
            } else {
                if (code !in 200..299) {
                    disconnect(c)
                    throw MediaHttpException(code)
                }
                return c
            }
        }
        error("Too many redirects")
    }

    fun manifest(url: String): Pair<String, String> {
        val c = connection(url)
        try {
            val data = networkRead {
                c.inputStream
            }
                .use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = networkRead { input.read(buf) }
                        if (n < 0) break
                        require(out.size() + n <= 2 * 1024 * 1024) { "Playlist too large" }
                        out.write(buf, 0, n)
                    }
                    checkBodyLength(out.size().toLong(), c.contentLengthLong)
                    out.toString("UTF-8")
                }
            return data to c.url.toString()
        } finally {
            disconnect(c)
        }
    }

    suspend fun fetchSegment(part: MediaPart, folder: File, ts: Boolean): File {
        val file = File.createTempFile("chunk-", ".part", folder)
        val range = part.range
        val c = connection(part.url, span = range)
        try {
            if (range != null) {
                val reply = c.getHeaderField("Content-Range").orEmpty()
                require(
                    c.responseCode == 206 &&
                        reply.startsWith("bytes ${range.first}-${range.last}/", true),
                ) {
                    "Server did not return the requested media range"
                }
            } else if (c.responseCode == 206)
                require(fullFileRange(c.getHeaderField("Content-Range")) != null) {
                    "Only part of the track was returned"
                }
            val type = c.contentType.orEmpty().lowercase()
            require(
                !type.startsWith("text/html") &&
                    !type.contains("json") &&
                    (!type.startsWith("text/") || ts),
            ) {
                "Invalid segment response"
            }
            networkRead { c.inputStream }
                .use { input ->
                    file.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            control.checkRunning()
                            val n = networkRead { input.read(buf) }
                            if (n < 0) break
                            if (n == 0) continue
                            if (ts && out.channel.position() == 0L)
                                require((buf[0].toInt() and 255) == 0x47) {
                                    "Invalid MPEG-TS segment"
                                }
                            out.write(buf, 0, n)
                        }
                    }
                }
            if (range != null) checkBodyLength(file.length(), range.last - range.first + 1)
            checkBodyLength(file.length(), c.contentLengthLong)
            return file
        } finally {
            disconnect(c)
        }
    }

    // Never pass a remote playlist or a server-controlled filename to FFmpeg.
    suspend fun muxTracks(
        folder: File,
        video: ClearPlaylist,
        audio: ClearPlaylist?,
        direct: Boolean,
        webm: Boolean,
    ): File {
        folder.deleteRecursively()
        check(folder.mkdirs()) { "Cannot create track cache" }
        val tracks =
            TrackCache(
                trackDirectory(cacheDir, id),
                store,
                id,
                control,
                workId,
                { url, offset, key -> connection(url, offset, key) },
                ::disconnect,
            ) { part ->
                fetchSegment(part, folder, false)
            }
        tracks.prepare(video, audio)
        val picture = tracks.save("Video", video)
        val sound = audio?.let { tracks.save("Audio", it) }
        control.checkRunning()
        currentCoroutineContext().ensureActive()
        store.update(id) { it.put("detail", "Combining video and audio") }
        val output = File(folder, if (webm) "joined.webm" else "joined.mp4")
        val formats = if (webm) "matroska,webm" else if (direct) "mov" else "mov,mpegts,aac,mp3,ac3,eac3"
        val inputs = arrayOf("-protocol_whitelist", "file", "-format_whitelist", formats)
        val extra =
            if (sound == null) emptyArray<String>() else arrayOf(*inputs, "-i", sound.absolutePath)
        val audioMap = if (sound == null) "0:a:0?" else "1:a:0"
        val container = if (webm) arrayOf("-f", "webm")
            else arrayOf("-movflags", "+faststart", "-f", "mp4")
        fun mux(codec: String): Boolean {
            val session =
                com.arthenica.ffmpegkit.FFmpegSession.create(
                    arrayOf(
                        "-v",
                        "error",
                        "-nostdin",
                        "-y",
                        *inputs,
                        "-i",
                        picture.absolutePath,
                        *extra,
                        "-map",
                        "0:v:0",
                        "-map",
                        audioMap,
                        "-c:v",
                        "copy",
                        "-c:a",
                        codec,
                        *container,
                        output.absolutePath,
                    ),
                )
            // Track the specific native session, never cancel other conversions.
            control.track(session) { session.cancel() }
            try {
                control.checkRunning()
                com.arthenica.ffmpegkit.FFmpegKitConfig.ffmpegExecute(session)
                control.checkRunning()
                return com.arthenica.ffmpegkit.ReturnCode.isSuccess(session.returnCode) &&
                    output.length() > 0
            } finally {
                control.forget(session)
            }
        }
        val copied = mux("copy")
        currentCoroutineContext().ensureActive()
        control.checkRunning()
        check(copied || (!webm && mux("aac"))) {
            "Cannot combine these tracks. Try another quality."
        }
        control.checkRunning()
        return output
    }
}
