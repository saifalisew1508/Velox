package com.saif.downloader

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLinksTest {
    @Test fun keepUserLinksBeforeAndAfterTheSeed() {
        val mine = "https://www.google.com/search?q=me"
        val other = "https://example.org"
        assertEquals(emptyList<String>(), removeStarterBlock(legacySites))
        assertEquals(listOf(mine, other), removeStarterBlock(listOf(mine) + legacySites + other))
        val edited = legacySites.dropLast(1)
        assertEquals(edited, removeStarterBlock(edited))
    }

    @Test fun moveOnlyTheHomeLinkAndKeepVideoShortcuts() {
        val video = "https://www.youtube.com/watch?v=abc"
        val home = "https://youtube.com/"
        val links = withYouTube(listOf("https://example.org", video, home, "https://www.youtube.com"))
        assertEquals(listOf("https://example.org", home, video), links)
        assertEquals(links, withYouTube(links))
        assertEquals("https://www.youtube.com", withYouTube(legacySites)[1])
        assertEquals(listOf("https://www.youtube.com"), withYouTube(emptyList()))
    }
}
