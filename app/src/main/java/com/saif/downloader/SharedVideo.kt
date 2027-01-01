package com.saif.downloader

import java.net.URI
import org.json.JSONObject

private val videoIdPattern = Regex("[A-Za-z0-9_-]{11}")
private val videoHosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")
private val shortHosts = setOf("youtu.be", "www.youtu.be")

internal fun isYouTubePage(url: String): Boolean {
    val uri = URI(externalWebUrl(url) ?: return false)
    return uri.port == -1 && (uri.host.lowercase() in videoHosts || uri.host.lowercase() in shortHosts)
}

internal fun youtubeId(url: String): String? {
    if (!isYouTubePage(url)) return null
    val uri = URI(url.trim())
    val parts = uri.rawPath.trim('/').split('/')
    val id = when {
        uri.host.lowercase() in shortHosts -> parts.singleOrNull()
        uri.rawPath == "/watch" -> uri.rawQuery.orEmpty().split('&')
            .singleOrNull { it.startsWith("v=") }?.substring(2)
        parts.size == 2 && parts[0] in setOf("shorts", "live", "embed") -> parts[1]
        else -> null
    }
    return id?.takeIf(videoIdPattern::matches)
}

internal fun sharedVideoPage(input: String): String =
    youtubeId(input)?.let { "https://www.youtube.com/watch?v=$it" } ?: input

internal data class VideoFormat(
    val url: String,
    val mime: String,
    val adaptive: Boolean,
    val codec: String,
    val quality: String,
    val language: String,
    val primary: Boolean,
    val height: Int,
    val fps: Int,
    val bitrate: Long,
    val bytes: Long,
    val estimate: Long = 0,
) {
    val audio get() = mime.startsWith("audio/")
    val manifest get() = mime.startsWith("application/")
    val audioLabel get() = listOf(
        language, container.uppercase(), codec,
        if (bitrate > 0) "${bitrate / 1000} kbps" else ""
    ).filter { it.isNotBlank() }.joinToString(" · ")
    val container get() = when (mime) {
        "audio/mp4" -> "m4a"
        "video/3gpp" -> "3gp"
        "application/vnd.apple.mpegurl" -> "HLS"
        "application/dash+xml" -> "DASH"
        else -> mime.substringAfter('/')
    }

    fun compatible(other: VideoFormat) = adaptive && !audio && other.audio &&
        (mime == "video/mp4" && other.mime == "audio/mp4" ||
            mime == "video/webm" && other.mime == "audio/webm")

    fun expired(now: Long): Boolean = URI(url).rawQuery.orEmpty().split('&')
        .firstOrNull { it.startsWith("expire=") }?.substringAfter('=')?.toLongOrNull()
        ?.let { it <= now } == true
}

internal fun VideoFormat.partners(rows: List<VideoFormat>): List<VideoFormat> =
    rows.filter { compatible(it) }
        .sortedWith(compareByDescending<VideoFormat> { it.primary }.thenByDescending { it.bitrate })

internal fun VideoFormat.downloadSize(audioTrack: VideoFormat?): Pair<Long, Boolean>? {
    val parts = listOfNotNull(this, audioTrack)
    if (parts.any { it.bytes <= 0 && it.estimate <= 0 }) return null
    return parts.sumOf { if (it.bytes > 0) it.bytes else it.estimate } to
        parts.any { it.bytes <= 0 }
}

internal fun suggestedFormat(rows: List<VideoFormat>): VideoFormat? {
    val playable = rows.filter { row ->
        !row.manifest && !row.audio && (!row.adaptive || rows.any { row.compatible(it) })
    }
    val balanced = playable.filter { it.height in 1..720 }
    return balanced.maxWithOrNull(compareBy<VideoFormat> { it.height }
        .thenBy { it.mime == "video/mp4" }.thenBy { !it.adaptive })
        ?: playable.minByOrNull { it.height }
        ?: rows.firstOrNull { it.audio && it.primary }
        ?: rows.firstOrNull { !it.manifest }
}

internal data class VideoCatalog(
    val id: String, val title: String, val agent: String, val rows: List<VideoFormat>,
)

private val allowedFormats = setOf("video/mp4", "video/webm", "video/3gpp", "audio/mp4",
    "audio/webm", "application/vnd.apple.mpegurl", "application/dash+xml")

private fun String.displayText(limit: Int) = take(limit).filterNot {
    it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069'
}

internal fun parseVideoCatalog(page: String, message: JSONObject): VideoCatalog? {
    val id = youtubeId(page) ?: return null
    if (!page.startsWith("https://") || message.optString("videoId") != id) return null
    val array = message.optJSONArray("formats") ?: return null
    if (array.length() !in 1..96) return null
    val seen = hashSetOf<String>()
    val rows = mutableListOf<VideoFormat>()
    var remaining = 384000
    for (i in 0 until array.length()) {
        val row = array.optJSONObject(i) ?: continue
        val url = externalWebUrl(row.optString("url")) ?: continue
        val uri = URI(url)
        if (uri.scheme != "https" || !uri.host.lowercase().endsWith(".googlevideo.com") ||
            uri.port != -1 || uri.fragment != null ||
            uri.query.orEmpty().split('&').any { it.substringBefore('=').equals("range", true) }) continue
        val mime = row.optString("mime")
        if (mime !in allowedFormats || !seen.add(url)) continue
        remaining -= url.length
        if (remaining < 0) return null
        rows += VideoFormat(url, mime, row.optBoolean("adaptive"), row.optString("codec").displayText(60),
            row.optString("quality").displayText(24), row.optString("language").displayText(48),
            row.optBoolean("primary"), row.optInt("height").coerceIn(0, 32768),
            row.optInt("fps").coerceIn(0, 480), row.optLong("bitrate").coerceIn(0L, 1_000_000_000L),
            row.optLong("bytes").coerceIn(0L, 10_000_000_000_000L),
            row.optLong("estimate").coerceIn(0L, 10_000_000_000_000L))
    }
    if (rows.isEmpty()) return null
    return VideoCatalog(id, message.optString("title").displayText(140).ifBlank { "Video" },
        message.optString("agent").displayText(500), rows.sortedWith(
            compareBy<VideoFormat> { it.manifest }.thenBy { it.audio }
                .thenByDescending { it.height }.thenByDescending { it.fps }.thenByDescending { it.bitrate }))
}
