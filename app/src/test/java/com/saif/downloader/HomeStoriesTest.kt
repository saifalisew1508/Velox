package com.saif.downloader

import org.junit.Assert.*
import org.junit.Test

class HomeStoriesTest {
    @Test fun onlyShowUniqueWebStories() {
        val item = "<item><title>Hello</title><link>https://example.org/story</link></item>"
        val hidden = "<item><title>Test</title><link>javascript:alert(1)</link></item>"
        val expected = listOf(Story("Hello", "https://example.org/story"))
        assertEquals(expected, parseStories("<rss><channel>$item$item$hidden</channel></rss>"))
        assertEquals(expected, parseStories("""<feed xmlns="http://www.w3.org/2005/Atom">
            <entry><title>Hello</title><link href="https://example.org/story"/></entry></feed>"""))
    }

    @Test fun rejectCredentialLocalAndEntityInputs() {
        listOf("https://u:p@example.org/rss", "https://localhost/feed", "https://127.0.0.1/feed",
            "https://example.org/?token=1", "http://example.org/feed").forEach { assertNull(storyUrl(it, true)) }
        assertTrue(runCatching { parseStories("<!DOCTYPE rss><rss/>") }.isFailure)
    }
}
