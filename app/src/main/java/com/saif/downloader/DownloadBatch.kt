package com.saif.downloader

import java.net.URI

internal const val MAX_BATCH_LINKS = 20
internal const val MAX_BATCH_CHARACTERS = 65_536

// A draft lives only in the entry dialog. Do not include signed URLs in toString or errors.
internal class BatchLink(val line: Int, val url: String)

internal class DownloadBatch private constructor(
    val links: List<BatchLink>,
    val invalid: List<Int>,
    val posts: List<Int>,
    val duplicates: List<Int>,
    val tooMany: Boolean,
) {
    val httpLines = links.filter { usesHttp(it.url) }.map { it.line }
    val ready = links.isNotEmpty() && invalid.isEmpty() && posts.isEmpty() && !tooMany

    companion object {
        fun parse(text: String): DownloadBatch {
            fun oversized() = DownloadBatch(emptyList(), emptyList(), emptyList(), emptyList(), true)
            if (text.length > MAX_BATCH_CHARACTERS) return oversized()
            val links = mutableListOf<BatchLink>()
            val invalid = mutableListOf<Int>()
            val posts = mutableListOf<Int>()
            val duplicates = mutableListOf<Int>()
            val seen = hashSetOf<String>()
            var count = 0
            for ((index, raw) in text.lineSequence().withIndex()) {
                if (raw.isBlank()) continue
                if (++count > MAX_BATCH_LINKS) return oversized()
                val line = index + 1
                val url = externalWebUrl(raw.trim())
                when {
                    url == null -> invalid.add(line)
                    socialPage(url) -> posts.add(line)
                    seen.add(requestKey(url)) -> links.add(BatchLink(line, url))
                    else -> duplicates.add(line)
                }
            }
            return DownloadBatch(links, invalid, posts, duplicates, false)
        }

        // Fragments never reach the HTTP server. Preserve case and encoding in the
        // path and query, and pass the original URL, not this key, to the worker.
        private fun requestKey(url: String): String {
            val uri = URI(url)
            return uri.scheme.lowercase() + "://" + uri.rawAuthority.lowercase() +
                uri.rawPath.orEmpty() + (uri.rawQuery?.let { "?" + it } ?: "")
        }
    }
}
