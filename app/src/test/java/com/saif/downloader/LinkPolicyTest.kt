package com.saif.downloader

import org.junit.Assert.*
import org.junit.Test

class LinkPolicyTest {
    @Test fun exportedActivityOnlyAcceptsBoundedWebLinks() {
        val url = "https://example.org:8443/file?q=1#part"
        assertEquals(url, externalWebUrl(url))
        assertEquals(url, sharedWebUrl("See $url."))
        for (value in listOf("data:text/html,hello", "file:///secret", "intent://test", "content://media",
            "https://user@host/", "https://host:65536", "https://host:0", "https://host\\@other/",
            "https://host/\r\nfoo", "https://host/" + "a".repeat(16384))) {
            assertNull(value.take(60), externalWebUrl(value))
        }
        assertNull(sharedWebUrl("No web link"))
        assertNull(sharedWebUrl("a".repeat(33000) + url))
    }

    @Test fun onlyUpgradeWebPagesAndNeverRewriteSignedDownloadLinks() {
        val url = "HTTP://example.org:80/path?q=%2F#f"
        assertEquals("https://example.org/path?q=%2F#f", webViewTarget(url, DEFAULT_HTTPS_MODE))
        assertEquals(url, webViewTarget(url, "Off"))
        assertEquals("http://localhost:8080/", webViewTarget("http://localhost:8080/", DEFAULT_HTTPS_MODE))
        assertTrue(usesHttp("https://video", "HTTP://audio"))
        assertFalse(usesHttp("https://example.org/?url=http://a", null))
        assertNull(resolveMediaRedirect("https://example.org", "http://other.org"))
    }

    @Test fun mediaRequestsUseOriginOnlyAndDoNotDowngradeSecureReferrers() {
        val request = MediaRequestContext("https://example.org:8443/private?q=session#fragment", "Velox")
        assertEquals("https://example.org:8443/", request.headers("https://media.test")["Referer"])
        assertFalse(request.headers("http://media.test").containsKey("Referer"))
        assertFalse(MediaRequestContext("https://u:p@host.test/").headers().containsKey("Referer"))
        assertEquals("Velox", request.headers("http://media.test")["User-Agent"])
        assertEquals("https://media.test/next", resolveMediaRedirect("https://media.test/file", "/next"))
        assertNull(resolveMediaRedirect("https://media.test/file", "HTTP://media.test/file"))
    }
}
