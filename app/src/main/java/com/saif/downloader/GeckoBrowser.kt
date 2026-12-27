package com.saif.downloader

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import org.json.JSONObject
import org.mozilla.geckoview.*

internal fun socialPage(url: String): Boolean {
    val host = validatedUrl(url)?.let { Uri.parse(it).host?.lowercase() } ?: return false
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
        if (AppSettings(context).flag("siteIsolation", false)) builder.fissionEnabled(true)
        return GeckoRuntime.create(context.applicationContext, builder.build()).also {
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

    init {
        try {
            applyDns(settings.geckoDns, settings.dnsLevel(), settings.values("dnsExceptions"))
        } catch (_: IllegalArgumentException) {
            // A malformed saved custom URL must not force a silent plaintext fallback.
            applyDns("https://invalid.invalid/dns-query", "Max", emptyList())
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
        val now = System.currentTimeMillis()
        val days =
            when (settings.choice("expire", "Manually")) {
                "After one day" -> 1
                "After one week" -> 7
                "After one month" -> 30
                else -> 0
            }
        urls.forEachIndexed { i, url ->
            val stamp = times.getOrNull(i)?.substringAfter('|')?.toLongOrNull() ?: now
            if (keepRestoredTab(i, days, now, stamp)) {
                newTab(url)
                tabs.last().lastUse = stamp
                tabs.last().title = labels.getOrNull(i)?.substringAfter('|', "").orEmpty()
            }
        }
        if (tabs.isEmpty()) newTab()
        selected = 0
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
        }
        applyAppearance()
        val protection = settings.choice("protection", "Standard")
        runtime.settings.contentBlocking.setAntiTracking(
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
        runtime.settings.setFingerprintingProtection(settings.flag("fingerprint", true))
        runtime.settings.setFingerprintingProtectionPrivateBrowsing(true)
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
        require(level in setOf("Default", "Off", "Max", "Increased")) { "Unknown DNS mode" }
        val manual = level == "Increased" || level == "Max"
        val url = if (manual) resolverUrl(endpoint) else ""
        require(exceptions.size <= 100 && exceptions.all(::validDnsException)) {
            "Invalid DNS exception"
        }
        val mode =
            when (level) {
                "Default" -> GeckoRuntimeSettings.TRR_MODE_OFF
                "Increased" -> GeckoRuntimeSettings.TRR_MODE_FIRST
                "Max" -> GeckoRuntimeSettings.TRR_MODE_ONLY
                else -> GeckoRuntimeSettings.TRR_MODE_DISABLED
            }
        runtime.settings.apply {
            setDohAutoselectEnabled(level == "Default")
            setTrustedRecursiveResolverExcludedDomains(exceptions)
            setTrustedRecursiveResolverUri(url)
            setTrustedRecursiveResolverMode(mode)
        }
        settings.saveDns(level, url, exceptions)
    }

    fun applyCookies() {
        val mode =
            when {
                !settings.cookies -> ContentBlocking.CookieBehavior.ACCEPT_NONE
                settings.choice("protection", "Standard") == "Off" ->
                    ContentBlocking.CookieBehavior.ACCEPT_ALL
                settings.choice("protection", "Standard") == "Custom" &&
                    !settings.flag("isolate", true) -> ContentBlocking.CookieBehavior.ACCEPT_ALL
                else -> ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
            }
        runtime.settings.contentBlocking.setCookieBehavior(mode)
        runtime.settings.contentBlocking.setCookieBehaviorPrivateMode(mode)
    }

    fun quit(finish: () -> Unit) {
        if (settings.flag("quitTabs", true)) {
            settings.save("gecko_tabs", emptyList())
            settings.save("gecko_labels", emptyList())
            settings.save("gecko_times", emptyList())
            initializing = true
        } else persist()
        if (settings.flag("quitHistory", true)) {
            settings.save("history", emptyList())
            settings.save("searches", emptyList())
            closedTabs.clear()
        }
        var flags = 0L
        if (settings.flag("quitCookies", true))
            flags =
                flags or
                    StorageController.ClearFlags.COOKIES or
                    StorageController.ClearFlags.DOM_STORAGES or
                    StorageController.ClearFlags.AUTH_SESSIONS
        if (settings.flag("quitCache", true))
            flags = flags or StorageController.ClearFlags.ALL_CACHES
        if (settings.flag("quitPermissions", true))
            flags = flags or StorageController.ClearFlags.SITE_SETTINGS
        if (flags == 0L) finish()
        else
            runtime.storageController
                .clearData(flags)
                .accept(
                    { finish() },
                    {
                        initializing = false
                        android.widget.Toast.makeText(
                                context,
                                "Could not clear all selected data. Please retry.",
                                android.widget.Toast.LENGTH_LONG,
                            )
                            .show()
                    },
                )
    }

    fun clearCookies() {
        runtime.storageController.clearData(StorageController.ClearFlags.COOKIES)
    }

    fun clearSites() {
        dismissUndo()
        attachment?.discardBody()
        attachment = null
        runtime.storageController.clearData(StorageController.ClearFlags.SITE_DATA)
        settings.save("gecko_tabs", emptyList())
        settings.save("gecko_labels", emptyList())
        settings.save("history", emptyList())
        settings.save("searches", emptyList())
        closedTabs.clear()
        tabs.forEach { it.session.close() }
        tabs.clear()
        newTab()
    }

    fun persist() {
        if (closed || initializing || !settings.restoreTabs) return
        tabs.getOrNull(selected)?.lastUse = System.currentTimeMillis()
        val normal =
            tabs.filter { !it.privateMode }.sortedByDescending { it === tabs.getOrNull(selected) }
        settings.save("gecko_tabs", normal.map { it.url })
        settings.save(
            "gecko_times",
            normal.filter { validatedUrl(it.url) != null }.mapIndexed { i, t -> "$i|" + t.lastUse },
        )
        settings.save(
            "gecko_labels",
            normal
                .filter { validatedUrl(it.url) != null }
                .mapIndexed { i, t -> "$i|" + t.title.take(120) },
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
        if (!privateMode)
            session.historyDelegate =
                object : GeckoSession.HistoryDelegate {
                    override fun onVisited(
                        session: GeckoSession,
                        url: String,
                        lastVisitedURL: String?,
                        flags: Int,
                    ): GeckoResult<Boolean> {
                        return GeckoResult.fromValue(
                            settings.recordVisit(url) &&
                                (url == tab.url || url in settings.values("history")),
                        )
                    }

                    override fun getVisited(
                        session: GeckoSession,
                        urls: Array<out String>,
                    ): GeckoResult<BooleanArray> {
                        val visited =
                            if (settings.historyEnabled) settings.values("history").toHashSet()
                            else emptySet<String>()
                        return GeckoResult.fromValue(
                            BooleanArray(urls.size) { urls[it] in visited },
                        )
                    }
                }
        session.progressDelegate =
            object : GeckoSession.ProgressDelegate {
                override fun onPageStart(session: GeckoSession, url: String) {
                    tab.loadProgress = 4
                }

                override fun onProgressChange(session: GeckoSession, progress: Int) {
                    if (tab.loadProgress < 100)
                        tab.loadProgress = maxOf(tab.loadProgress, progress.coerceIn(1, 100))
                }

                override fun onPageStop(session: GeckoSession, success: Boolean) {
                    tab.loadProgress = 100
                    if (success && !privateMode) tab.captureVersion++
                }
            }
        session.scrollDelegate =
            object : GeckoSession.ScrollDelegate {
                private val afterScroll = Runnable {
                    if (!closed && tab === tabs.getOrNull(selected)) tab.captureVersion++
                }

                override fun onScrollChanged(session: GeckoSession, scrollX: Int, scrollY: Int) {
                    if (scrollY < 30 || scrollY < tab.scrolled - 5) tab.hideToolbar = false
                    else if (scrollY > 150 && scrollY > tab.scrolled + 5) tab.hideToolbar = true
                    if (
                        !privateMode && scrollY != tab.scrolled && tab === tabs.getOrNull(selected)
                    ) {
                        handler.removeCallbacks(afterScroll)
                        handler.postDelayed(afterScroll, 350)
                    }
                    tab.scrolled = scrollY
                }
            }
        session.navigationDelegate =
            object : GeckoSession.NavigationDelegate {
                override fun onLoadRequest(
                    session: GeckoSession,
                    request: GeckoSession.NavigationDelegate.LoadRequest,
                ): GeckoResult<AllowOrDeny>? {
                    val target = Uri.parse(request.uri)
                    if (!isAppLink(target)) return null
                    if (
                        !closed &&
                            tab === tabs.getOrNull(selected) &&
                            request.hasUserGesture &&
                            !request.isRedirect
                    )
                        openAppLink(context, settings, target, privateMode)
                    return GeckoResult.fromValue(AllowOrDeny.DENY)
                }

                override fun onNewSession(
                    session: GeckoSession,
                    uri: String,
                ): GeckoResult<GeckoSession>? {
                    if (closed || tab !== tabs.getOrNull(selected)) return null
                    if (uri.isNotBlank() && uri != "about:blank" && validatedUrl(uri) == null)
                        return null
                    // Gecko opens the child itself and preserves the target window relationship.
                    val child =
                        createTab(
                            uri.takeUnless { it == "about:blank" }.orEmpty(),
                            privateMode,
                            true,
                            tab.previewKey,
                        ) ?: return null
                    return GeckoResult.fromValue(child)
                }

                override fun onLocationChange(
                    session: GeckoSession,
                    url: String?,
                    perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                    hasUserGesture: Boolean,
                ) {
                    if (closed || tab !in tabs || tab.waitingForBridge) return
                    tab.surface = tab.surface.location(url)
                    if (url == null) return
                    val next = url.takeUnless { it.equals("about:blank", true) }.orEmpty()
                    if (tab.url != next) {
                        tab.offerTranslation = false
                        tab.sourceLanguage = ""
                        tab.favicon = null
                        tab.pageTitle = ""
                        tab.pagePoster = null
                        tab.title = ""
                        tab.highlights = ""
                        tab.hideToolbar = false
                        tab.scrolled = 0
                        if (tab.url.substringBefore('#') != next.substringBefore('#'))
                            tab.previewImage = null
                        tab.resetFeed()
                        tab.sources.clear()
                        tab.cache.clear()
                        tab.generation++
                    }
                    tab.url = next
                    if (next.isBlank()) return
                    if (!privateMode && settings.recordVisit(next))
                        settings.save("history", listOf(next) + settings.values("history"))
                    persist()
                }

                override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                    tab.back = canGoBack
                }

                override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                    tab.forward = canGoForward
                }
            }
        session.contentDelegate =
            object : GeckoSession.ContentDelegate {
                override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                    if (
                        closed ||
                            tab !== tabs.getOrNull(selected) ||
                            attachment != null ||
                            response.fullLength() == null ||
                            response.body == null ||
                            validatedUrl(response.uri) == null
                    ) {
                        response.discardBody()
                        if (!closed)
                            android.widget.Toast.makeText(
                                    context,
                                    when {
                                        attachment != null -> "Confirm the pending download first"
                                        response.statusCode >= 400 ->
                                            mediaHttpFailure(response.statusCode)
                                        response.statusCode == 206 ->
                                            "Server sent only a partial file"
                                        else -> "No downloadable response received"
                                    },
                                    android.widget.Toast.LENGTH_LONG,
                                )
                                .show()
                        return
                    }
                    attachmentTab = tab
                    attachment = response
                }

                override fun onTitleChange(session: GeckoSession, title: String?) {
                    if (!tab.deferredLoad && tab.title != title.orEmpty()) {
                        tab.title = title.orEmpty()
                        if (!privateMode) {
                            tab.captureVersion++
                            persist()
                        }
                    }
                }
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
