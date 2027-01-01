package com.saif.downloader

import org.json.JSONObject

internal fun bridgeUrl(raw: String): String? =
    if (raw.length > 16384 || raw.any { it.isISOControl() }) null else validatedUrl(raw)

// Page UI and opt-ins belong to the current top document. Embedded video
// frames may report their own media, never the enclosing document's identity.
internal fun acceptsBridgeMessage(message: JSONObject, sender: String, current: String, top: Boolean): Boolean {
    if (bridgeUrl(sender) == null || bridgeUrl(current) == null) return false
    if (top && sender.substringBefore('#') != current.substringBefore('#')) return false
    if (message.length() !in 1..5) return false
    if (message.has("formatStatus")) {
        return top && sender.startsWith("https://") && message.length() == 2 &&
            youtubeId(sender) == message.optString("videoId") &&
            message.optString("formatStatus") in setOf("login", "live", "unavailable", "protected", "restricted", "missing")
    }
    if (message.has("formats")) {
        val count = message.optJSONArray("formats")?.length() ?: return false
        return top && count in 1..96 && message.length() <= 4 &&
            youtubeId(sender) == message.optString("videoId") && sender.startsWith("https://")
    }
    if (message.has("pageTitle")) {
        return top && message.optString("pageUrl").substringBefore('#') == sender.substringBefore('#')
    }
    if (message.has("highlights") || message.has("allowHighlights") || message.has("preloadAllowed")) return top
    val items = message.optJSONArray("media") ?: return false
    if (items.length() > 8) return false
    if (message.has("windowInfo")) {
        val info = message.optJSONObject("windowInfo") ?: return false
        if (info.optString("page").substringBefore('#') != sender.substringBefore('#')) return false
    }
    return true
}

internal fun filterResource(raw: String): String? =
    bridgeUrl(raw)?.takeIf { '?' !in it && '#' !in it }
