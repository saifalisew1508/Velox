package com.saif.downloader

import android.net.Uri
import org.json.JSONObject
import org.mozilla.geckoview.*

internal const val MEDIA_EXTENSION = "media-bridge@android-downloader.local"

internal fun bindMediaBridge(
    tab: GeckoTab,
    ext: WebExtension,
    settings: AppSettings,
    isOpen: () -> Boolean,
    isSelected: () -> Boolean,
) {
    tab.session.webExtensionController.setMessageDelegate(
        ext,
        object : WebExtension.MessageDelegate {
            override fun onConnect(port: WebExtension.Port) {
                val sender = port.sender
                if (!isOpen() || port.name != "downloader" ||
                    sender.session !== tab.session || !sender.isTopLevel ||
                    sender.environmentType != WebExtension.MessageSender.ENV_TYPE_CONTENT_SCRIPT ||
                    !sender.webExtension.isBuiltIn || sender.webExtension.id != MEDIA_EXTENSION ||
                    bridgeUrl(sender.url) == null || !settings.toolEnabled("listen")
                ) {
                    port.disconnect()
                    return
                }
                tab.speechPort?.disconnect()
                tab.speechPort = port
                port.setDelegate(object : WebExtension.PortDelegate {
                    override fun onDisconnect(port: WebExtension.Port) {
                        if (tab.speechPort === port) tab.speechPort = null
                    }

                    override fun onPortMessage(message: Any, port: WebExtension.Port) {
                        if (port !== tab.speechPort || !isOpen() || !isSelected() ||
                            !settings.toolEnabled("listen") || message !is JSONObject ||
                            message.length() != 4 || message.optString("page") != tab.url ||
                            message.optString("text").length > 30000
                        ) return
                        tab.speechReply?.invoke(message)
                    }
                })
            }

            override fun onMessage(
                nativeApp: String,
                message: Any,
                sender: WebExtension.MessageSender,
            ): GeckoResult<Any>? {
                if (
                    !isOpen() ||
                        nativeApp != "downloader" ||
                        sender.session !== tab.session ||
                        sender.environmentType !=
                            WebExtension.MessageSender.ENV_TYPE_CONTENT_SCRIPT ||
                        !sender.webExtension.isBuiltIn ||
                        sender.webExtension.id != MEDIA_EXTENSION ||
                        message !is JSONObject
                )
                    return null
                val page = sender.url
                if (!acceptsBridgeMessage(message, page, tab.url, sender.isTopLevel)) return null
                if (message.has("formatStatus")) {
                    if (tab.videoCatalog == null) tab.formatStatus = message.optString("formatStatus")
                    return GeckoResult.fromValue<Any>(true)
                }
                if (message.has("formats")) {
                    val catalog = parseVideoCatalog(page, message) ?: return null
                    tab.videoCatalog = catalog
                    return GeckoResult.fromValue<Any>(true)
                }
                if (message.optBoolean("preloadAllowed"))
                    return GeckoResult.fromValue<Any>(
                        !tab.privateMode &&
                            isSelected() &&
                            page == tab.url &&
                            settings.flag("preload", true),
                    )
                if (message.optBoolean("allowHighlights"))
                    return GeckoResult.fromValue<Any>(
                        page == tab.url && settings.toolEnabled("summaries"),
                    )
                if (
                    message.has("highlights") &&
                        page == tab.url &&
                        settings.toolEnabled("summaries")
                ) {
                    tab.highlights = message.optString("highlights").take(1400)
                    return null
                }
                if (message.has("pageTitle")) {
                    if (
                        page.substringBefore("#") == tab.url.substringBefore("#") &&
                            message.optString("pageUrl").substringBefore("#") ==
                                page.substringBefore("#")
                    ) {
                        tab.favicon = bridgeUrl(message.optString("pageIcon"))
                        tab.pageTitle = message.optString("pageTitle").take(160)
                        tab.pagePoster = bridgeUrl(message.optString("pagePoster"))
                    }
                    return null
                }
                val array = message.optJSONArray("media") ?: return null
                val info = message.optJSONObject("windowInfo")
                if (info != null) {
                    val top = sender.isTopLevel
                    val visible = info.optBoolean("video")
                    if (
                        (visible && (top || !tab.videoPresent)) ||
                            tab.playerPage == page ||
                            (!tab.videoPresent && top)
                    ) {
                        tab.playerPage = if (visible) page else null
                        tab.playerSeconds =
                            info.optDouble("seconds").takeIf { visible && it.isFinite() && it > 0 }
                        tab.videoPresent = info.optBoolean("video")
                        tab.feedMode = info.optBoolean("feed") && tab.videoPresent
                        tab.missingCurrent = info.optBoolean("missing")
                        tab.slots = buildMap {
                            for (j in 0 until minOf(5, array.length())) {
                                val row = array.optJSONObject(j) ?: continue
                                val url = bridgeUrl(row.optString("url")) ?: continue
                                put(url, row.optInt("slot"))
                            }
                        }
                    }
                }
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val link = bridgeUrl(item.optString("url")) ?: continue
                    if (AdBlock.blocked(link, AdBlock.host(tab.url), settings)) continue
                    val type =
                        if (item.optString("type") == "Image") "Image"
                        else if (item.optString("type") == "HLS" || mediaSuffix(link) == "m3u8")
                            "HLS"
                        else if (item.optString("type") == "DASH" || mediaSuffix(link) == "mpd")
                            "DASH"
                        else "Video"
                    val height = normalizedHeight(item.optInt("height").takeIf { it in 1..32768 })
                    val width = item.optInt("width").takeIf { it in 1..32768 }
                    val secs = item.optDouble("duration").takeIf { it.isFinite() && it > 0 }
                    val frame =
                        item.optString("frame").takeIf {
                            it.startsWith("data:image/jpeg;base64,") && it.length < 80000
                        }
                    val poster = bridgeUrl(item.optString("poster"))
                    val audio =
                        bridgeUrl(item.optString("audioTrack"))?.takeIf {
                            item.optBoolean("published") &&
                                type == "Video" &&
                                Uri.parse(it).host?.endsWith(".googlevideo.com") == true &&
                                Uri.parse(link).host?.endsWith(".googlevideo.com") == true
                        }
                    val media =
                        MediaLinkResult(
                            link,
                            type,
                            playerGroup =
                                item
                                    .optString("playerGroup")
                                    .takeIf { it.isNotBlank() && it.length <= 80 }
                                    ?.let { "$page#$it" },
                            sourceQuality = item.optInt("sourceQuality").takeIf { it in 1..16384 },
                            backupPoster = bridgeUrl(item.optString("backupPoster")),
                            published = item.optBoolean("published"),
                            bytes = item.optLong("bytes").takeIf { it > 0 },
                            inferred = item.optBoolean("inferred"),
                            hintSeconds =
                                item.optDouble("hintSeconds").takeIf { it.isFinite() && it > 0 },
                            title =
                                item.optString("title").take(160).ifBlank { mediaFileTitle(link) },
                            thumbnail = poster,
                            thumbnailFrame = frame,
                            duration = secs,
                            width = width,
                            height = height,
                            playback = item.optBoolean("playback"),
                            request =
                                MediaRequestContext(
                                    publicOrigin(page),
                                    item.optString("agent").take(500),
                                    audio,
                                    audio != null,
                                    privateMode = tab.privateMode,
                                ),
                        )
                    val key = link + ":" + (height ?: 0)
                    // Replace the early no-metadata observation rather than duplicating it.
                    val previous =
                        tab.sources[key]
                            ?: if (height != null) tab.sources.remove(link + ":0") else null
                    if (
                        height == null &&
                            tab.sources.values.any { it.url == link && it.height != null }
                    )
                        continue
                    if (!media.playback && tab.sources[key]?.playback == true) continue
                    if (previous?.published == true && !media.published && !media.playback) continue
                    val merged =
                        if (previous == null) media
                        else
                            media.copy(
                                playerGroup = media.playerGroup ?: previous.playerGroup,
                                sourceQuality = media.sourceQuality ?: previous.sourceQuality,
                                backupPoster = media.backupPoster ?: previous.backupPoster,
                                bytes = media.bytes ?: previous.bytes,
                                title =
                                    media.title.takeUnless { it == mediaFileTitle(link) }
                                        ?: previous.title,
                                thumbnail = poster ?: previous.thumbnail,
                                thumbnailFrame = frame ?: previous.thumbnailFrame,
                            )
                    if (previous == null && tab.sources.size >= 256) continue
                    if (
                        tab.sources[key] != merged &&
                            (info == null || previous == null || !previous.playback)
                    )
                        tab.sources[key] = merged
                }
                return null
            }
        },
        "downloader",
    )
}
