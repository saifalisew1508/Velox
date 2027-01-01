package com.saif.downloader

import android.content.Context
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.mozilla.geckoview.*

internal fun socialPage(url: String): Boolean {
    if (isYouTubePage(url)) return true
    val host = validatedUrl(url)?.let { java.net.URI(it).host.lowercase() } ?: return false
    return listOf(
            "instagram.com",
            "facebook.com",
            "fb.watch",
            "fb.com",
            "tiktok.com",
            "x.com",
            "twitter.com",
            "reddit.com",
            "redd.it",
        )
        .any {
            host == it || host.endsWith("." + it)
        } && !isVideoRequest(url) && mediaSuffix(url) !in listOf("png", "jpg", "webp", "jpeg")
}

internal object GeckoHost {
    private var runtime: GeckoRuntime? = null

    fun get(context: Context): GeckoRuntime {
        runtime?.let {
            return it
        }
        val builder = GeckoRuntimeSettings.Builder()
        val preferences = AppSettings(context)
        if (preferences.flag("siteIsolation", false)) builder.fissionEnabled(true)
        val startup = builder.build()
        startup.restoreBrowserDns(preferences)
        return GeckoRuntime.create(context.applicationContext, startup).also {
            runtime = it
        }
    }
}

class GeckoBrowser(private val context: Context, private val settings: AppSettings) {
    val runtime = GeckoHost.get(context)
    val controller = runtime.webExtensionController
    internal val addons = ExtensionActions(this)
    var manageId by mutableStateOf("")
    val tabs = mutableStateListOf<GeckoTab>()
    internal val previewsEnabled get() = settings.flag("previews", true)
    val closedTabs = mutableStateListOf<String>()
    var selected by mutableIntStateOf(0)
    val current
        get() = tabs[selected]

    var attachmentTab: GeckoTab? = null
    var attachment by mutableStateOf<WebResponse?>(null)
    val fileScope =
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    var startSection = ""
    var focusAddress by mutableStateOf(false)
    var bridgeStatus by mutableStateOf("Starting media detector…")
    private var extension: WebExtension? = null
    private var closed = false
    private var initializing = true
    private var bridgeReady = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val startWaiting = Runnable {
        if (!closed) {
            bridgeReady = true
            tabs
                .filter { it.waitingForBridge && !it.deferredLoad }
                .forEach {
                    it.waitingForBridge = false
                    if (it.url.isNotBlank()) it.session.loadUri(it.url)
                }
        }
    }

    fun loadRestored(tab: GeckoTab) {
        if (!tab.deferredLoad) return
        tab.deferredLoad = false
        if (bridgeReady) {
            tab.waitingForBridge = false
            tab.session.loadUri(tab.url)
        }
    }

    fun activate(tab: GeckoTab) {
        val index = tabs.indexOf(tab)
        if (index >= 0) {
            selected = index
            persist()
        }
    }

    internal fun moveTab(from: GeckoTab, to: GeckoTab): Boolean {
        val reordered = moveInGroup(tabs, from, to) { it.privateMode == from.privateMode }
            ?: return false
        val active = current
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
            reordered.forEachIndexed { i, item -> if (tabs[i] !== item) tabs[i] = item }
            selected = tabs.indexOf(active)
        }
        persist()
        return true
    }

    init {
        if (!runtime.settings.restoreBrowserDns(settings)) {
            android.widget.Toast.makeText(
                    context,
                    "Invalid saved DNS. Choose a provider in Privacy and security.",
                    android.widget.Toast.LENGTH_LONG,
                )
                .show()
        }
        applyPreferences()
        val urls =
            if (settings.restoreTabs)
                settings.values("gecko_tabs").filter { validatedUrl(it) != null }.take(20)
            else emptyList()
        val labels = settings.values("gecko_labels")
        val times = settings.values("gecko_times")
        val groups = settings.values("gecko_groups")
        val now = System.currentTimeMillis()
        val days =
            when (settings.choice("expire", "Manually")) {
                "After one day" -> 1
                "After one week" -> 7
                "After one month" -> 30
                else -> 0
            }
        val slots = restoredSlots(times, urls.size)
        val kept = mutableListOf<Pair<Int, GeckoTab>>()
        urls.forEachIndexed { i, url ->
            val stamp = times.getOrNull(i)?.substringAfter('|')?.toLongOrNull() ?: now
            if (keepRestoredTab(i, days, now, stamp)) {
                newTab(url)
                kept += slots[i] to tabs.last()
                tabs.last().lastUse = stamp
                tabs.last().tabGroup = restoredGroup(groups, i, slots[i])
                tabs.last().title = labels.getOrNull(i)?.substringAfter('|', "").orEmpty()
            }
        }
        if (tabs.isEmpty()) newTab()
        val initial = tabs.first()
        kept.sortedBy { it.first }.forEachIndexed { i, pair -> tabs[i] = pair.second }
        selected = tabs.indexOf(initial)
        if (settings.flag("private_start", false)) newTab(privateMode = true)
        else if (urls.isNotEmpty() && settings.openHome(now) && tabs.size < 20) newTab()
        initializing = false
        if (!current.privateMode) warmIcons(context.applicationContext, fileScope)
        controller.list().accept({ addons.update(it.orEmpty()) }, {})
        // Start initial URLs once. A late extension must never reload a form or a POST.
        handler.postDelayed(startWaiting, 1500)
        controller
            .ensureBuiltIn("resource://android/assets/media-bridge/", MEDIA_EXTENSION)
            .accept(
                { ext ->
                    if (!closed && ext != null && ext.isBuiltIn && ext.id == MEDIA_EXTENSION) {
                        extension = ext
                        ext.setMessageDelegate(
                            object : WebExtension.MessageDelegate {
                                override fun onMessage(
                                    nativeApp: String,
                                    message: Any,
                                    sender: WebExtension.MessageSender,
                                ): GeckoResult<Any>? {
                                    if (
                                        closed ||
                                            nativeApp != "velox_filter" ||
                                            !sender.webExtension.isBuiltIn ||
                                            sender.webExtension.id != MEDIA_EXTENSION ||
                                            sender.session != null ||
                                            sender.environmentType !=
                                                WebExtension.MessageSender.ENV_TYPE_EXTENSION ||
                                            message !is JSONObject ||
                                            message.length() != 2 ||
                                            !settings.adBlock
                                    ) {
                                        return GeckoResult.fromValue<Any>(false)
                                    }
                                    val page =
                                        filterResource(message.optString("page"))
                                            ?: return GeckoResult.fromValue<Any>(false)
                                    val resource =
                                        filterResource(message.optString("resource"))
                                            ?: return GeckoResult.fromValue<Any>(false)
                                    val blocked =
                                        AdBlock.blocked(resource, AdBlock.host(page), settings)
                                    return GeckoResult.fromValue<Any>(blocked)
                                }
                            },
                            "velox_filter",
                        )
                        tabs.forEach { attachBridge(it, ext) }
                        bridgeStatus = "Media detector ready"
                    }
                    handler.removeCallbacks(startWaiting)
                    startWaiting.run()
                },
                { error ->
                    bridgeStatus = "Media detector failed: " + (error?.message ?: "Unknown error")
                    handler.removeCallbacks(startWaiting)
                    startWaiting.run()
                },
            )
    }

    internal fun applyAppearance() {
        runtime.settings.setPreferredColorScheme(
            when (settings.theme) {
                "Dark" -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
                "Light" -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
                else -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
            },
        )
    }

    fun applyPreferences() {
        val offer = settings.toolEnabled("translations") && settings.flag("offerTranslation", false)
        runtime.settings.setTranslationsOfferPopup(offer)
        tabs.forEach {
            if (!offer) it.offerTranslation = false
            if (!settings.toolEnabled("summaries")) it.highlights = ""
            if (!settings.toolEnabled("listen")) {
                it.speechReply = null
                it.speechPort?.disconnect()
                it.speechPort = null
            }
        }
        applyAppearance()
        val protection = settings.choice("protection", "Standard")
        val blocking = runtime.settings.contentBlocking
        val custom = protection == "Custom"
        val strict = protection == "Strict"
        blocking.setEnhancedTrackingProtectionLevel(
            when (protection) {
                "Off" -> ContentBlocking.EtpLevel.NONE
                "Strict" -> ContentBlocking.EtpLevel.STRICT
                else -> ContentBlocking.EtpLevel.DEFAULT
            }
        )
        val configurable = strict || custom
        val major = !configurable || settings.flag("fixMajor", true)
        blocking.setAllowListBaselineTrackingProtection(major)
        blocking.setAllowListConvenienceTrackingProtection(
            major && (!configurable || settings.flag("fixMinor", false))
        )
        blocking.setBounceTrackingProtectionMode(
            if (custom && settings.flag("redirectProtection", false))
                ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_ENABLED
            else ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_DISABLED
        )
        blocking.setAntiTracking(
            when (protection) {
                "Off" -> ContentBlocking.AntiTracking.NONE
                "Strict" -> ContentBlocking.AntiTracking.STRICT
                "Custom" ->
                    trackerTypes.entries.fold(0) { mask, (name, bit) ->
                        if (settings.flag("block_$name", true)) mask or bit else mask
                    }
                else -> ContentBlocking.AntiTracking.DEFAULT
            },
        )
        val fingerprint = settings.fingerprintScope()
        runtime.settings.setFingerprintingProtection(fingerprint == "All tabs")
        runtime.settings.setFingerprintingProtectionPrivateBrowsing(fingerprint != "Off")
        runtime.settings.setGlobalPrivacyControl(settings.flag("gpc", false))
        applyCookies()
        tabs.forEach { it.session.settings.setUseTrackingProtection(protection != "Off") }
        runtime.settings.setAllowInsecureConnections(
            when (settings.httpsMode) {
                "All tabs" -> GeckoRuntimeSettings.HTTPS_ONLY
                "Private tabs" -> GeckoRuntimeSettings.HTTPS_ONLY_PRIVATE
                else -> GeckoRuntimeSettings.ALLOW_ALL
            },
        )
        runtime.settings.setForceUserScalableEnabled(settings.flag("forceZoom", false))
        val scale = settings.choice("zoom", "System").toIntOrNull()
        runtime.settings.setAutomaticFontSizeAdjustment(scale == null)
        if (scale != null) runtime.settings.setFontSizeFactor(scale / 100f)
        val locale = settings.choice("language", "System")
        runtime.settings.setLocales(if (locale == "System") null else arrayOf(locale))
    }

    fun applyDns(endpoint: String, level: String, exceptions: List<String>) {
        val url = runtime.settings.configureBrowserDns(endpoint, level, exceptions)
        settings.saveDns(level, url, exceptions)
    }

    fun applyCookies() {
        val mode =
            when {
                !settings.cookies -> ContentBlocking.CookieBehavior.ACCEPT_NONE
                settings.choice("protection", "Standard") == "Off" ->
                    ContentBlocking.CookieBehavior.ACCEPT_ALL
                settings.choice("protection", "Standard") == "Custom" ->
                    when (settings.choice("cookiePolicy", settings.defaultCookiePolicy())) {
                        "Block all cookies" -> ContentBlocking.CookieBehavior.ACCEPT_NONE
                        "Block all third-party cookies" -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
                        "Block cookies from unvisited sites" -> ContentBlocking.CookieBehavior.ACCEPT_VISITED
                        "Block tracker cookies" -> ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS
                        "Allow all cookies" -> ContentBlocking.CookieBehavior.ACCEPT_ALL
                        else -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
                    }
                else -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
            }
        runtime.settings.contentBlocking.setCookieBehavior(mode)
        runtime.settings.contentBlocking.setCookieBehaviorPrivateMode(mode)
    }

    fun quit(finish: () -> Unit) {
        val selected = DataCategory.values().filter { it.onQuit(settings) }
        if (DataCategory.TABS !in selected) persist()
        clearBrowsingData(selected.toSet(), quitting = true) { success ->
            if (success) finish()
            else {
                initializing = false
                android.widget.Toast.makeText(
                    context, "Could not clear all selected data. Please retry.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    internal fun clearBrowsingData(
        selection: Set<DataCategory>,
        quitting: Boolean = false,
        complete: (Boolean) -> Unit
    ) {
        if (DataCategory.TABS in selection) {
            forgetTabSession()
            if (quitting) initializing = true else closeOpenTabs()
        }
        if (DataCategory.HISTORY in selection) {
            settings.save("history", emptyList())
            closedTabs.clear()
            dismissUndo()
        }
        if (DataCategory.SEARCHES in selection) {
            settings.save("searches", emptyList())
        }
        if (DataCategory.CACHE in selection) {
            clearPreviews()
            cachedTabs().forEach { it.cache.clear() }
        }
        val flags = selection.fold(0L) { mask, item -> mask or item.mask }
        fun clearGecko() {
            if (closed) return
            if (flags == 0L) complete(true)
            else runtime.storageController.clearData(flags).accept({
                if (DataCategory.PERMISSIONS in selection)
                    cachedTabs().forEach { it.trackingPermission = null }
                complete(true)
            }, { complete(false) })
        }
        if (DataCategory.DOWNLOADS !in selection) return clearGecko()
        fileScope.launch {
            val success = runCatching {
                val engine = DownloadEngine(context.applicationContext)
                engine.list().filter { it.complete && !it.hiddenFromHistory }
                    .forEach { engine.hideFromHistory(it.id) }
            }.isSuccess
            withContext(Dispatchers.Main) {
                if (success) clearGecko() else complete(false)
            }
        }
    }

    fun clearCookies() {
        runtime.storageController.clearData(StorageController.ClearFlags.COOKIES)
    }

    private fun forgetTabSession() {
        listOf("gecko_tabs", "gecko_labels", "gecko_times", "gecko_groups")
            .forEach { settings.save(it, emptyList()) }
    }

    private fun closeOpenTabs() {
        dismissUndo()
        attachment?.discardBody()
        attachment = null
        attachmentTab = null
        tabs.forEach { it.session.close() }
        tabs.clear()
        newTab()
    }

    fun clearSites() {
        forgetTabSession()
        settings.save("history", emptyList())
        settings.save("searches", emptyList())
        closedTabs.clear()
        closeOpenTabs()
        runtime.storageController.clearData(StorageController.ClearFlags.SITE_DATA)
    }

    fun persist() {
        if (closed || initializing) return
        tabs.getOrNull(selected)?.lastUse = System.currentTimeMillis()
        if (!settings.restoreTabs) return
        val normal = tabs.filter { !it.privateMode && validatedUrl(it.url) != null }
        val active = tabs.getOrNull(selected)
        val order = normal.indices.sortedByDescending { normal[it] === active }
        settings.saveTabSession(
            urls = order.map { normal[it].url },
            times = order.map { "$it|" + normal[it].lastUse },
            labels = order.map { "$it|" + normal[it].title.take(120) },
            groups = order.map { "$it|" + normal[it].tabGroup },
        )
    }

    private fun attachBridge(tab: GeckoTab, ext: WebExtension) {
        bindMediaBridge(
            tab,
            ext,
            settings,
            isOpen = { !closed && tab in tabs },
            isSelected = { tab === tabs.getOrNull(selected) },
        )
    }

    internal fun extensionTab() = createTab("", current.privateMode, true)

    fun newTab(url: String = "", privateMode: Boolean = false) {
        createTab(url, privateMode, false)
    }

    private fun createTab(
        url: String,
        privateMode: Boolean,
        fromWindow: Boolean,
        opener: String? = null,
    ): GeckoSession? {
        if (tabs.count { it.privateMode == privateMode } >= 20 && !initializing) {
            android.widget.Toast.makeText(
                    context,
                    "Close a tab to open another",
                    android.widget.Toast.LENGTH_SHORT,
                )
                .show()
            return null
        }
        val session =
            GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(privateMode).build())
        session.settings.setUseTrackingProtection(
            settings.choice("protection", "Standard") != "Off",
        )
        val tab = GeckoTab(session, url, privateMode)
        (context as? MainActivity)?.let {
            session.permissionDelegate =
                GeckoAccess(it.siteAccess, tab) { !closed && tabs.getOrNull(selected) === tab }
        }
        tab.observeTranslations(settings)
        if (settings.flag("desktopDefault", false)) {
            tab.desktop = true
            session.settings.userAgentMode = GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
            session.settings.viewportMode = GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
        }
        tab.openerKey = opener
        tab.surface = TabSurface.initial(url, fromWindow)
        tab.deferredLoad = initializing && tabs.isNotEmpty() && url.isNotBlank()
        tab.waitingForBridge = !fromWindow && !bridgeReady && url.isNotBlank()
        bindSessionDelegates(tab, settings, context, handler, isClosed = { closed }) { childUrl ->
            createTab(childUrl, privateMode, fromWindow = true, opener = tab.previewKey)
        }
        tabs.add(tab)
        selected = tabs.lastIndex
        extension?.let { attachBridge(tab, it) }
        addons.attach(session)
        if (!fromWindow) {
            session.open(runtime)
            if (!tab.deferredLoad && !tab.waitingForBridge && url.isNotBlank()) session.loadUri(url)
        }
        persist()
        return session
    }

    fun navigate(value: String, engine: String = settings.defaultEngine(current.privateMode)) {
        val input = value.trim()
        if (input.isEmpty()) return
        val target =
            validatedUrl(input)
                ?: (if (!input.contains(' ') && input.contains('.'))
                    validatedUrl("https://" + input)
                else null)
                ?: settings.searchUrl(engine, input)
        if (
            !current.privateMode &&
                settings.searchHistory &&
                target == settings.searchUrl(engine, input)
        )
            settings.save("searches", listOf(input) + settings.values("searches"))
        current.surface = TabSurface.WEB
        current.offerTranslation = false
        current.sourceLanguage = ""
        current.favicon = null
        current.waitingForBridge = false
        current.hideToolbar = false
        current.highlights = ""
        current.scrolled = 0
        current.previewImage = null
        current.resetFeed()
        current.sources.clear()
        current.cache.clear()
        current.generation++
        current.pageTitle = ""
        current.pagePoster = null
        current.title = ""
        current.url = target
        current.session.loadUri(target)
        persist()
    }

    private fun destination(tab: GeckoTab) =
        backTarget(
            tab.back,
            tab.openerKey,
            tab.privateMode,
            tabs.map { it.previewKey to it.privateMode },
        )

    internal fun canReturn(tab: GeckoTab) = destination(tab) != BackTarget.HOME

    internal fun goBack(tab: GeckoTab) {
        if (closed || tabs.getOrNull(selected) !== tab) return
        when (destination(tab)) {
            BackTarget.HISTORY -> tab.session.goBack()
            BackTarget.OPENER -> {
                val parent = tabs.first { it.previewKey == tab.openerKey }
                val childIndex = selected
                activate(parent)
                closeTab(childIndex)
            }
            BackTarget.HOME -> home()
        }
    }

    fun home() {
        current.openerKey = null
        current.surface = TabSurface.HOME
        current.waitingForBridge = false
        current.title = ""
        current.pageTitle = ""
        current.pagePoster = null
        current.hideToolbar = false
        current.highlights = ""
        current.scrolled = 0
        current.previewImage = null
        current.resetFeed()
        current.sources.clear()
        current.cache.clear()
        current.generation++
        current.url = ""
        current.session.loadUri("about:blank")
        persist()
    }

    fun reload() {
        if (current.waitingForBridge) return
        current.loadProgress = 4
        current.pageTitle = ""
        current.pagePoster = null
        current.hideToolbar = false
        current.highlights = ""
        current.scrolled = 0
        current.resetFeed()
        current.sources.clear()
        current.cache.clear()
        current.generation++
        current.session.reload()
    }

    private var pending: GeckoTab? = null

    internal fun cachedTabs(): List<GeckoTab> = tabs.toList() + listOfNotNull(pending)
    private var oldIndex = 0
    private var replacement: GeckoTab? = null
    var undoKey by mutableStateOf<String?>(null)
        private set

    fun dismissUndo() {
        pending?.session?.close()
        pending = null
        replacement = null
        undoKey = null
    }

    fun undoClose() {
        val old = pending ?: return
        if (tabs.count { it.privateMode == old.privateMode } >= 20) return
        val extra = replacement
        pending = null
        replacement = null
        undoKey = null
        tabs.add(oldIndex.coerceIn(0, tabs.size), old)
        selected = tabs.indexOf(old)
        if (extra != null && extra in tabs && extra.url.isBlank()) {
            tabs.remove(extra)
            addons.forget(extra.session)
            extra.session.close()
            selected = tabs.indexOf(old)
        }
        if (!old.privateMode) closedTabs.remove(old.url)
        addons.attach(old.session)
        persist()
    }

    fun closeTab(index: Int, allowUndo: Boolean = false) {
        val old = tabs.getOrNull(index) ?: return
        if (allowUndo) dismissUndo()
        if (attachmentTab === old) {
            attachment?.discardBody()
            attachment = null
            attachmentTab = null
        }
        val active = current
        val count = tabs.size
        if (active === old && tabs.none { it !== old && it.privateMode == old.privateMode })
            newTab(privateMode = old.privateMode)
        if (!old.privateMode && settings.historyEnabled && validatedUrl(old.url) != null) {
            closedTabs.remove(old.url)
            closedTabs.add(0, old.url)
            if (closedTabs.size > 20) closedTabs.removeAt(20)
        }
        if (allowUndo) {
            pending = old
            oldIndex = index
            undoKey = old.previewKey
            if (tabs.size > count) replacement = current
            controller.setTabActive(old.session, false)
        }
        // GeckoView releases its previous session when selection is updated.
        val keep = current
        addons.forget(old.session)
        tabs.removeAt(index)
        selected =
            if (old === keep) {
                tabs.indices
                    .filter { tabs[it].privateMode == old.privateMode }
                    .minByOrNull { kotlin.math.abs(it - index) }
                    ?: index.coerceAtMost(tabs.lastIndex)
            } else tabs.indexOf(keep)
        if (!allowUndo)
            android.os.Handler(android.os.Looper.getMainLooper()).post { old.session.close() }
        persist()
    }

    fun close() {
        dismissUndo()
        closed = true
        extension?.setMessageDelegate(null, "velox_filter")
        addons.close()
        handler.removeCallbacks(startWaiting)
        attachment?.discardBody()
        attachment = null
        fileScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        tabs.forEach { it.session.close() }
        tabs.clear()
        controller.setPromptDelegate(null)
    }
}
