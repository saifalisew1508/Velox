package com.saif.downloader

import org.junit.Assert.*
import org.junit.Test

class ListenToPageTest {
    @Test fun respectsSpeechLimitAndCompleteUnicodeCharacters() {
        val text = "abcdefg😀more"
        val chunks = speechChunks(text, 8)
        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.all { it.length <= 8 && !it.last().isHighSurrogate() })
        assertEquals(listOf("एक दो।", "तीन चार"), speechChunks("एक दो। तीन चार", 8))
        assertTrue(speechChunks("   ", 8).isEmpty())
    }
}
