package com.saif.downloader

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BridgePolicyTest {
    private val page = "https://site.test/watch"
    private val frame = "https://player.test/embed"

    @Test fun pagePrivilegesStayWithTheCurrentTopDocument() {
        val message = JSONObject().put("pageTitle", "Page").put("pageUrl", page)
        assertTrue(acceptsBridgeMessage(message, page, "$page#two", true))
        assertFalse(acceptsBridgeMessage(message, page, frame, true))
        assertFalse(acceptsBridgeMessage(message, page, page, false))
        assertFalse(acceptsBridgeMessage(JSONObject().put("allowHighlights", true), frame, page, false))
        assertNull(filterResource("https://tracker.test/event?token=private"))
        assertNull(bridgeUrl("file:///tmp/file"))
    }

    @Test fun embeddedPlayersHaveAFrameBoundAndBoundedMediaChannel() {
        val items = JSONArray()
        val info = JSONObject().put("page", frame)
        val message = JSONObject().put("media", items).put("windowInfo", info)
        repeat(8) { items.put(JSONObject()) }
        assertTrue(acceptsBridgeMessage(message, frame, page, false))
        info.put("page", page)
        assertFalse(acceptsBridgeMessage(message, frame, page, false))
        info.put("page", frame)
        items.put(JSONObject())
        assertFalse(acceptsBridgeMessage(message, frame, page, false))
    }
}
