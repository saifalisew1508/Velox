package com.saif.downloader

import androidx.compose.runtime.*
import org.mozilla.geckoview.*

class GeckoTab(val session: GeckoSession, initial: String, val privateMode: Boolean) {
    internal var surface by mutableStateOf(TabSurface.initial(initial, false))
    internal var openerKey: String? = null
    val previewKey = java.util.UUID.randomUUID().toString()
    var url by mutableStateOf(initial)
    var title by mutableStateOf("")
    var back by mutableStateOf(false)
    var forward by mutableStateOf(false)
    var videoPresent by mutableStateOf(false)
    var playerSeconds by mutableStateOf<Double?>(null)
    var playerPage: String? = null
    var feedMode by mutableStateOf(false)
    var missingCurrent by mutableStateOf(false)
    var slots by mutableStateOf<Map<String, Int>>(emptyMap())

    internal var requestedVideo by mutableStateOf<String?>(null)
    internal var formatStatus by mutableStateOf("")
    internal var videoCatalog by mutableStateOf<VideoCatalog?>(null)

    internal var speechPort by mutableStateOf<WebExtension.Port?>(null)
    internal var speechReply: ((org.json.JSONObject) -> Unit)? = null
    internal var trackingPermission by mutableStateOf<GeckoSession.PermissionDelegate.ContentPermission?>(null)

    fun resetFeed() {
        trackingPermission = null
        formatStatus = ""
        videoCatalog = null
        playerSeconds = null
        playerPage = null
        videoPresent = false
        feedMode = false
        missingCurrent = false
        slots = emptyMap()
    }

    val sources = mutableStateMapOf<String, MediaLinkResult>()
    internal val cache = PageProbeCache()
    var desktop by mutableStateOf(false)
    var previewImage by mutableStateOf<android.graphics.Bitmap?>(null)
    var waitingForBridge = false
    var generation by mutableIntStateOf(0)
    var lastUse = System.currentTimeMillis()
    internal var tabGroup by mutableStateOf("")
    var loadProgress by mutableIntStateOf(100)
    var captureVersion by mutableIntStateOf(0)
    var snapshotSerial = 0L
    var scrolled = 0
    var hideToolbar by mutableStateOf(false)
    var favicon: String? = null
    var deferredLoad = false
    var pageTitle by mutableStateOf("")
    var pagePoster by mutableStateOf<String?>(null)
    var sourceLanguage by mutableStateOf("")
    var offeredUrl = ""
    var offerTranslation by mutableStateOf(false)
    var highlights by mutableStateOf("")
}
