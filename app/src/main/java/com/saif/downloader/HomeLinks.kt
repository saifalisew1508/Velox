package com.saif.downloader

// Exact order and spelling originally appended to both lists by starterSites25.
internal val legacySites = listOf(
    "https://www.google.com", "https://www.cricbuzz.com", "https://www.facebook.com",
    "https://www.instagram.com", "https://x.com", "https://www.reddit.com",
    "https://www.threads.com", "https://hdhub4u.eat/", "https://vegamovies.is",
    "https://toonworld4all.me"
)

internal fun removeStarterBlock(bookmarks: List<String>): List<String> {
    // No provenance was saved. Never delete individual matches in an edited list.
    val first = bookmarks.indexOf(legacySites.first())
    if (first < 0 || first + legacySites.size > bookmarks.size) return bookmarks
    val end = first + legacySites.size
    if (bookmarks.subList(first, end) != legacySites) return bookmarks
    return bookmarks.take(first) + bookmarks.drop(end)
}

private val youtubeHome = Regex("https?://(?:(?:www|m)[.])?youtube[.]com/?", RegexOption.IGNORE_CASE)

internal fun withYouTube(links: List<String>): List<String> {
    val youtube = links.firstOrNull(youtubeHome::matches) ?: "https://www.youtube.com"
    val updated = links.filterNot(youtubeHome::matches).toMutableList()
    updated.add(minOf(1, updated.size), youtube)
    return updated
}
