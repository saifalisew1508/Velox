package com.saif.downloader

import org.json.JSONArray
import org.json.JSONObject

data class HlsQuality(val key: String, val label: String)
internal data class HlsOption(val choice: HlsQuality, val variant: MediaVariant)

// An index is not a stable selection. Masters can reorder renditions on reload.
// Ignore rotating query tokens only when the paths, resolution and rate are unique.
internal fun hlsOptions(variants: List<MediaVariant>): List<HlsOption> {
    val available = variants.filterNot { it.audioMissing || it.url.isNullOrBlank() }
        .distinctBy { it.url to it.audioUrl }.qualityOrder()
    fun fields(v: MediaVariant) = listOf(
        v.url.orEmpty().substringBefore('?'), v.audioUrl.orEmpty().substringBefore('?'),
        v.resolution.orEmpty(), v.bandwidth.toString()
    )
    val counts = available.groupingBy(::fields).eachCount()
    val labels = mutableMapOf<String, Int>()
    return available.map { v ->
        val base = fields(v)
        val key = playlistIdentity(if (counts[base] == 1) base else base + listOf(v.url.orEmpty(), v.audioUrl.orEmpty()))
        val rate = v.bandwidth?.let { "${it / 1000} kbps" }
        val label = listOfNotNull(v.label, rate).distinct().joinToString(" · ")
        val ordinal = (labels[label] ?: 0) + 1
        labels[label] = ordinal
        HlsOption(HlsQuality(key, if (ordinal == 1) label else "$label ($ordinal)"), v)
    }
}

internal fun JSONObject.qualityChoices(): List<HlsQuality> {
    val values = optJSONArray("hlsChoices") ?: return emptyList()
    return List(values.length()) { index ->
        val item = values.getJSONObject(index)
        HlsQuality(item.getString("key"), item.getString("label"))
    }
}

internal fun JSONObject.chooseQuality(key: String?) {
    val choices = qualityChoices()
    if (choices.isEmpty() && key == null) return
    require(choices.any { it.key == key }) { "Select an available quality" }
    put("hlsKey", key)
    remove("hlsChoices")
}

// Called under the record lock. Returning null parks the worker without fetching
// child manifests. Keep only labels and opaque IDs in the saved decision.
internal fun JSONObject.resolveQuality(options: List<HlsOption>): MediaVariant? {
    require(options.isNotEmpty()) { "No playable quality" }
    val selected = if (has("hlsKey")) options.firstOrNull { it.choice.key == optString("hlsKey") }
        else options.singleOrNull()
    if (selected != null) {
        put("hlsKey", selected.choice.key)
        remove("hlsChoices")
        return selected.variant
    }
    if (has("output") || has("trackSet")) throw RestartRequired("Quality changed. Choose Restart.")
    val values = JSONArray()
    for ((choice, _) in options) {
        values.put(JSONObject().put("label", choice.label).put("key", choice.key))
    }
    put("hlsChoices", values)
    markPaused("Choose video quality")
    return null
}
