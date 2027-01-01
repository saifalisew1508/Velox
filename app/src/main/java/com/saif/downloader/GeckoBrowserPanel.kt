package com.saif.downloader

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.*
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission as SitePermission
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeckoBrowserPanel(
    browser: GeckoBrowser,
    settings: AppSettings,
    onPage: (String) -> Unit,
    onQuit: () -> Unit,
    onSettings: () -> Unit,
    onLegacy: () -> Unit,
    onVerifiedDownload: (MediaLinkResult) -> Unit,
    onStream: (String, String, MediaRequestContext) -> Unit,
) {
    val tab = browser.current
    val hostWindow = LocalActivity.current?.window
    var detail by remember(tab) { mutableStateOf("") }
    val overview = remember(browser) { MutableTransitionState(false) }
    val dialog = if (overview.targetState) "Tabs" else detail
    val showingTabs = overview.currentState || overview.targetState || !overview.isIdle
    val motion = LocalMotion.current.enabled
    // Keep protection through the exit of the last private card, including Undo.
    var hadPrivate by remember(showingTabs) { mutableStateOf(false) }
    val containsPrivate = showingTabs && browser.tabs.any { it.privateMode }
    if (containsPrivate) SideEffect { hadPrivate = true }
    val shield = tab.privateMode || containsPrivate || hadPrivate
    DisposableEffect(shield, hostWindow) {
        val secure = android.view.WindowManager.LayoutParams.FLAG_SECURE
        val added =
            shield &&
                !settings.flag("privateScreens", false) &&
                ((hostWindow?.attributes?.flags ?: 0) and secure) == 0
        if (added) hostWindow?.addFlags(secure)
        onDispose { if (added) hostWindow?.clearFlags(secure) }
    }
    LaunchedEffect(tab) {
        browser.loadRestored(tab)
        browser.tabs.forEach { browser.controller.setTabActive(it.session, it == tab) }
    }
    var preview by remember(tab) { mutableStateOf<MediaLinkResult?>(null) }
    var results by remember(tab, tab.url) { mutableStateOf<List<MediaLinkResult>>(emptyList()) }
    var revision by remember(tab) { mutableIntStateOf(0) }
    var busy by remember(tab) { mutableStateOf(false) }
    fun find(force: Boolean = false) {
        if (force) {
            tab.cache.clear()
            results = emptyList()
            revision++
        }
        detail = "Media"
    }
    var formatId by remember(tab) { mutableStateOf<String?>(null) }
    LaunchedEffect(tab, tab.requestedVideo) {
        val request = tab.requestedVideo ?: return@LaunchedEffect
        tab.requestedVideo = null
        overview.targetState = false
        detail = ""
        formatId = request
    }
    val slots = tab.slots
    val secondsNow = tab.playerSeconds
    val sources =
        if (dialog == "Media")
            tab.sources.values.filter {
                !tab.feedMode ||
                    slots.isEmpty() ||
                    it.url in slots ||
                    (tab.missingCurrent && it.kind in listOf("HLS", "DASH", "Video"))
            }
        else emptyList()
    fun ordered(items: Collection<MediaLinkResult>): List<MediaLinkResult> {
        val grouped = groupSources(items)
        val slotOrder = mapOf(0 to 0, -1 to 1, -2 to 2, 1 to 3, 2 to 4)
        val sorted =
            grouped.sortedWith(
                compareBy<MediaLinkResult> {
                        when {
                            slots[it.url] == 0 -> 0
                            tab.missingCurrent && it.published && it.verified -> 1
                            tab.missingCurrent &&
                                it.verified &&
                                it.kind in listOf("HLS", "DASH") &&
                                it.variants.isNotEmpty() &&
                                secondsNow != null &&
                                it.duration != null &&
                                kotlin.math.abs(it.duration - secondsNow) < 1.5 -> 2
                            else -> 3 + (slots[it.url]?.let { slot -> slotOrder[slot] } ?: 5)
                        }
                    }
                    .thenByDescending { it.playerFile || it.verified }
                    .thenByDescending { it.variants.isNotEmpty() }
                    .thenByDescending { it.height ?: 0 }
                    .thenByDescending { it.duration ?: 0.0 },
            )
        return if (tab.feedMode) sorted.distinctBy { it.url }.take(5) else sorted
    }
    LaunchedEffect(tab, tab.url, dialog, revision, sources, slots, secondsNow) {
        if (dialog != "Media") return@LaunchedEffect
        val generation = tab.generation
        val observed =
            sources
                .filterNot { AdBlock.blocked(it.url, AdBlock.host(tab.url), settings) }
                .sortedWith(
                    compareByDescending<MediaLinkResult> { it.playback }
                        .thenByDescending { it.duration ?: 0.0 },
                )
        val known = linkedMapOf<Triple<String, Int?, Int?>, MediaLinkResult>()
        fun append(item: MediaLinkResult) {
            val key = Triple(item.finalUrl ?: item.url, item.width, item.height)
            if (known[key] == null || known[key]?.verified == false && item.verified)
                known[key] = item
        }
        // Skip preliminary GETs for loaded progressive files, including extensionless player
        // endpoints.
        val playerUrls = observed.filter { it.progressivePlayer() }.map { it.url }.toSet()
        val pending = observed.filter { source ->
            if (source.url in playerUrls) {
                if (source.playback) append(source.copy(playerFile = true))
                return@filter false
            }
            val cached = tab.cache.get(source)
            if (cached != null) append(cached)
            cached == null
        }
        results = ordered(known.values)
        busy = pending.isNotEmpty()
        try {
            for (batch in
                pending.chunked(
                    settings.choice("parallel", "3").toIntOrNull()?.coerceIn(1, 4) ?: 3,
                )) {
                if (tab.generation != generation) break
                val checked =
                    batch
                        .map { source ->
                            async(Dispatchers.IO) { source to MediaProbe.enrich(source) }
                        }
                        .awaitAll()
                if (tab.generation != generation) break
                for ((source, result) in checked) {
                    tab.cache.put(source, result)
                    append(result)
                }
                results = ordered(known.values)
            }
        } finally {
            busy = false
        }
    }
    BackHandler(!showingTabs && tab.surface == TabSurface.WEB) { browser.goBack(tab) }
    if (dialog == "VPN/DNS") {
        NetworkScreen(browser, settings) { detail = "" }
        return
    }
    if (dialog == "History" || dialog == "Bookmarks") {
        LibraryScreen(browser, settings, dialog) { detail = "" }
        return
    }
    ExtensionPopup(browser.addons)
    if (dialog == "Extensions") {
        GeckoExtensions(browser, onClose = { detail = "" })
        return
    }
    fun route(action: String) {
        overview.targetState = action == "Tabs"
        detail = ""
        when (action) {
            "Settings" -> onSettings()
            "Ad blocking" -> {
                browser.startSection = "Ad blocking"
                onSettings()
            }
            "Search settings" -> {
                browser.startSection = "Search"
                onSettings()
            }
            "Tab settings" -> {
                browser.startSection = "Tabs"
                onSettings()
            }
            "Customize homepage" -> {
                browser.startSection = "Homepage"
                onSettings()
            }
            "Protection settings" -> {
                browser.startSection = "Enhanced Tracking Protection"
                onSettings()
            }
            "Passwords" -> {
                browser.startSection = "Passwords"
                onSettings()
            }
            "Quit" -> onQuit()
            "Downloads",
            "Files" -> onPage(action)
            "Legacy browser" -> onLegacy()
            "Find media" -> {
                val id = youtubeId(tab.url)
                if (id != null) formatId = id else find()
            }
            "Tabs" -> Unit
            else -> detail = action
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (!(overview.currentState && overview.targetState && overview.isIdle)) {
            Box(if (showingTabs) Modifier.clearAndSetSemantics {} else Modifier) {
                BrowserChrome(browser, settings, dialog, ::route)
            }
        }
        AnimatedVisibility(
            visibleState = overview,
            enter = if (motion) fadeIn(tween(155)) + scaleIn(tween(205), initialScale = .95f)
                else EnterTransition.None,
            exit = if (motion) fadeOut(tween(145)) + scaleOut(tween(155), targetScale = .96f)
                else ExitTransition.None,
        ) {
            // A modal hit target keeps empty grid space from forwarding touches to a web view.
            val exiting = !overview.targetState
            Box(Modifier.fillMaxSize().pointerInput(exiting) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (exiting) event.changes.forEach { it.consume() }
                    }
                }
            }) {
                TabGrid(browser, settings.flag("previews", true), settings, ::route) { route("") }
            }
        }
    }
    browser.attachment?.let { response ->
        if (browser.attachmentTab === tab) SiteDownload(browser, response) { onPage("Downloads") }
        else
            LaunchedEffect(response, tab) {
                if (browser.attachment === response) {
                    response.discardBody()
                    browser.attachment = null
                    browser.attachmentTab = null
                }
            }
    }
    if (dialog == "Protection")
        ModalBottomSheet(onDismissRequest = { detail = "" }) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                coil.compose.AsyncImage(R.drawable.velox, null, Modifier.size(54.dp))
                Text(
                    "Privacy report",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(12.dp),
                )
                Text("Tracking protection · " + settings.choice("protection", "Standard"))
                Text("HTTPS-Only Mode · " + settings.httpsMode)
                Text("Secure DNS · " + settings.dnsLevel())
                if (tab.url.isNotBlank()) {
                    val permission = tab.trackingPermission
                    if (permission != null && settings.choice("protection", "Standard") != "Off") {
                        val excluded = permission.value == SitePermission.VALUE_ALLOW
                        TextButton(onClick = {
                            if (browser.current === tab && tab.trackingPermission === permission) {
                                browser.runtime.storageController.setPermission(
                                    permission,
                                    if (excluded) SitePermission.VALUE_DENY else SitePermission.VALUE_ALLOW
                                )
                                detail = ""
                                browser.reload()
                            }
                        }) {
                            Text(if (excluded) "Enable protection for this site" else "Disable protection for this site")
                        }
                    }
                    var report by remember(tab, tab.url) { mutableStateOf("Reading blocking log…") }
                    LaunchedEffect(tab, tab.url) {
                        browser.runtime.contentBlockingController
                            .getLog(tab.session)
                            .accept(
                                { entries ->
                                    val blocked =
                                        entries.orEmpty().mapNotNull { entry ->
                                            val count =
                                                entry.blockingData
                                                    .filter { it.blocked }
                                                    .sumOf { it.count }
                                            if (count > 0) entry.origin to count else null
                                        }
                                    report =
                                        "Blocked events · " +
                                            blocked.sumOf { it.second } +
                                            "\n" +
                                            blocked.joinToString("\n") {
                                                it.first + " · " + it.second
                                            }
                                },
                                { report = "Blocking log unavailable" },
                            )
                    }
                    Text(
                        report,
                        Modifier.heightIn(max = 210.dp).verticalScroll(rememberScrollState()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                TextButton(
                    onClick = {
                        detail = ""
                        browser.startSection = "Enhanced Tracking Protection"
                        onSettings()
                    },
                ) {
                    Text("Manage protection")
                }
            }
        }
    formatId?.let { id ->
        FormatSheet(
            browser, id, close = { formatId = null },
            scanPage = {
                formatId = null
                find(force = true)
            },
            file = onVerifiedDownload, stream = onStream
        )
    }
    if (dialog == "Media")
        ModalBottomSheet(
            onDismissRequest = { detail = "" },
            containerColor = MaterialTheme.colorScheme.background,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                val cards =
                    remember(results, slots) {
                        fileCards(results, slots.entries.firstOrNull { it.value == 0 }?.key)
                    }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (busy) "Checking media…"
                        else if (results.isEmpty()) "Media" else "Media · ${cards.size}",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (!busy) TextButton(onClick = { find(true) }) { Text("Rescan") }
                }
                if (!busy && results.isEmpty() && !tab.missingCurrent)
                    Text(
                        if (tab.videoPresent) "No supported media source found."
                        else "Play a video to check available files.",
                    )
                if (
                    !busy && results.isNotEmpty() && results.none { it.verified || it.playerFile }
                ) {
                    if (results.any { it.failure?.contains("403") == true }) {
                        Text(
                            "Access denied. Refresh the page and play the video again, or use the site’s Download button.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(
                            onClick = {
                                detail = ""
                                results = emptyList()
                                browser.reload()
                            },
                        ) {
                            Text("Refresh page")
                        }
                    } else
                        Text(
                            "No downloadable source verified.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                }
                if (!tab.videoPresent && socialPage(tab.url) && results.isEmpty() && !busy)
                    Text(
                        "Play the post or open its photo. Available files appear here automatically.",
                    )
                if (busy && cards.isEmpty()) LoadingRows("Checking media", 2)
                else if (busy && LocalMotion.current.enabled) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyColumn(
                    Modifier.heightIn(max = 480.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (tab.missingCurrent && !busy && results.isEmpty())
                        item {
                            Text(
                                "This player may use separate fragments or restricted media. Try the site’s download option.",
                            )
                        }
                    items(
                        cards,
                        key = { "${it.primary.url}|${it.primary.width}|${it.primary.height}" },
                    ) { card ->
                        val item = card.primary
                        when (val slot = slots[item.url]) {
                            null ->
                                if (item.published)
                                    Text("Current post", color = MaterialTheme.colorScheme.primary)
                                else Unit
                            0 -> Text("Now playing", color = MaterialTheme.colorScheme.primary)
                            else -> Text(if (slot < 0) "Previous " + (-slot) else "Next " + slot)
                        }
                        val seconds = item.duration
                        val hint = item.hintSeconds
                        val mismatch =
                            item.inferred &&
                                seconds != null &&
                                hint != null &&
                                kotlin.math.abs(seconds - hint) > maxOf(3.0, seconds * .02)
                        val display =
                            when {
                                mismatch ->
                                    item.copy(
                                        title = mediaFileTitle(item.url),
                                        thumbnail = null,
                                        thumbnailFrame = null,
                                        backupPoster = null,
                                    )
                                item.playback ||
                                    item.inferred ||
                                    item.playerFile ||
                                    item.kind in listOf("HLS", "DASH") -> {
                                    val fallback =
                                        tab.pageTitle.ifBlank { tab.title }.trim().take(160)
                                    val usable =
                                        fallback.isNotBlank() &&
                                            !fallback.startsWith("http", true) &&
                                            fallback != mediaFileTitle(item.url)
                                    val generic =
                                        item.title.isBlank() ||
                                            item.title == mediaFileTitle(item.url) ||
                                            item.title.lowercase() in
                                                listOf("player", "video", "video player")
                                    item.copy(
                                        title = if (generic && usable) fallback else item.title,
                                        thumbnail = item.thumbnail ?: tab.pagePoster,
                                        backupPoster = item.backupPoster ?: tab.pagePoster,
                                    )
                                }
                                else -> item
                            }
                        MediaResultCard(
                            display,
                            {
                                detail = ""
                                onVerifiedDownload(it)
                            },
                            {
                                preview = it
                                detail = ""
                            },
                            { url, title, request ->
                                detail = ""
                                onStream(url, title, request)
                            },
                            card.choices,
                        )
                    }
                }
            }
        }
    preview?.let { MediaPreview(it) { preview = null } }
}
