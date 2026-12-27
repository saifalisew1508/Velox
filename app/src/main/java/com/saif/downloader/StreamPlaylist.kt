package com.saif.downloader

import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

internal data class MediaPart(val url: String, val range: LongRange? = null) {
    fun identity() = if (range == null) url else "$url ${range.first}-${range.last}"
}

internal data class ClearPlaylist(val parts: List<MediaPart>, val init: MediaPart?) {
    val segments
        get() = parts.map { it.url }

    fun ordered() = listOfNotNull(init) + parts
}

private fun byteSpan(spec: String, implicit: Long?): LongRange {
    val length = spec.substringBefore('@').toLongOrNull() ?: error("Invalid byte count")
    val start = if ('@' in spec) spec.substringAfter('@').toLongOrNull() else implicit
    require(start != null && start >= 0 && length > 0 && length <= Long.MAX_VALUE - start) {
        "Invalid byte range"
    }
    return start until start + length
}

internal fun parseClearVodHls(text: String, base: String): ClearPlaylist {
    val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    require(lines.firstOrNull() == "#EXTM3U") { "Not an HLS playlist" }
    require(lines.any { it == "#EXT-X-ENDLIST" }) {
        "Live streams cannot be saved as a completed video"
    }
    require(lines.none { it.startsWith("#EXT-X-STREAM-INF") || it.startsWith("#EXT-X-MEDIA:") }) {
        "Select a single muxed video quality"
    }
    require(lines.none(::encryptedHls)) { "Encrypted stream not supported" }
    require(lines.none { it.startsWith("#EXT-X-DISCONTINUITY") || it.startsWith("#EXT-X-GAP") }) {
        "This playlist requires a more advanced muxer"
    }
    require(lines.any { it.startsWith("#EXTINF:") }) { "No media segments" }
    fun resolve(value: String) = resolveMediaRedirect(base, value) ?: error("Invalid media URL")
    val maps = lines.filter { it.startsWith("#EXT-X-MAP:") }
    require(maps.distinct().size <= 1) { "Multiple initialization sections are unsupported" }
    val init =
        maps.firstOrNull()?.let {
            val map = hlsAttributes(it)
            MediaPart(
                resolve(map["URI"] ?: error("Invalid initialization section")),
                map["BYTERANGE"]?.let { spec -> byteSpan(spec, null) },
            )
        }
    val parts = mutableListOf<MediaPart>()
    var range: String? = null
    for (line in lines) {
        if (line.startsWith("#EXT-X-BYTERANGE:")) {
            require(range == null) { "Duplicate byte range" }
            range = line.substringAfter(':')
        } else if (!line.startsWith("#")) {
            val url = resolve(line)
            val implicit = parts.lastOrNull()?.takeIf { it.url == url }?.range?.last?.plus(1L)
            parts += MediaPart(url, range?.let { byteSpan(it, implicit) })
            range = null
        }
    }
    require(range == null && parts.size == lines.count { it.startsWith("#EXTINF:") }) {
        "Missing media segment"
    }
    require(parts.isNotEmpty() && parts.size <= 30000) { "Invalid segment count" }
    return ClearPlaylist(parts, init)
}

// Fetch a bounded batch in parallel. awaitAll preserves the playlist order.
internal suspend fun <I, T> orderedBatch(items: List<I>, fetch: suspend (I) -> T): List<T> =
    coroutineScope {
        require(items.size <= 3)
        items.map { link -> async(Dispatchers.IO) { fetch(link) } }.awaitAll()
    }

internal fun playlistIdentity(links: List<String>): String =
    MessageDigest.getInstance("SHA-256")
        .digest(links.joinToString("\n").toByteArray())
        .joinToString("") { "%02x".format(it) }

internal fun resumeIndex(
    samePlaylist: Boolean,
    index: Int,
    count: Int,
    recorded: Long,
    actual: Long,
): Int =
    if (samePlaylist && index in 1 until count && actual > 0 && recorded == actual) index else 0
