package com.saif.downloader

import org.junit.Assert.*
import org.junit.Test

class DownloadBatchTest {
    @Test fun preservesOrderAndSignedQueriesButIgnoresFragmentsForDuplicates() {
        val first = "https://CDN.example.com/File?token=a%2Bb#first"
        val second = "https://cdn.example.com/File?token=A%2Bb"
        val duplicate = "https://cdn.example.com/File?token=a%2Bb#second"
        val plan = DownloadBatch.parse(listOf("  $first  ", "", duplicate, second).joinToString("\r\n"))
        assertTrue(plan.ready)
        assertEquals(listOf(first, second), plan.links.map { it.url })
        assertEquals(listOf(1, 4), plan.links.map { it.line })
        assertEquals(listOf(3), plan.duplicates)
        assertFalse(plan.links.toString().contains("token"))
    }

    @Test fun oneInvalidLinkBlocksTheWholeDraftWithoutEchoingCredentials() {
        val plan = DownloadBatch.parse(listOf(
            "https://example.org/a", "file:///tmp/file", "https://user:pass@example.org",
            "https://bad.example:70000/x", "https://example.org/a b",
            "javascript:void(0)", "https://example.org/a\tb",
        ).joinToString("\n"))
        assertFalse(plan.ready)
        assertEquals((2..7).toList(), plan.invalid)
        assertFalse(plan.toString().contains("pass"))
    }

    @Test fun mixedHttpNeedsReviewAndSocialPostsNeedTheBrowser() {
        val input = "https://example.org/a.m3u8\nHTTP://files.example.org/b.mp4\nhttps://example.org/c.mpd"
        val plan = DownloadBatch.parse(input)
        assertTrue(plan.ready)
        assertEquals(listOf(2), plan.httpLines)
        val withPost = DownloadBatch.parse(input + "\nhttps://www.instagram.com/reel/123/")
        assertEquals(listOf(4), withPost.posts)
        assertFalse(withPost.ready)
    }

    @Test fun boundsApplyBeforeSubmissionWithoutTruncatingTheList() {
        val all = (1..MAX_BATCH_LINKS).joinToString("\n") { "https://example.org/$it" }
        assertTrue(DownloadBatch.parse(all).ready)
        val extra = DownloadBatch.parse(all + "\nhttps://example.org/extra")
        assertTrue(extra.tooMany)
        assertTrue(extra.links.isEmpty())
        assertFalse(DownloadBatch.parse("  \n ").ready)
        assertTrue(DownloadBatch.parse("x".repeat(MAX_BATCH_CHARACTERS + 1)).tooMany)
    }
}
