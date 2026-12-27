package com.saif.downloader

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoView

internal val searchEngines =
    linkedMapOf(
        "Google" to "https://www.google.com/search?q=",
        "Bing" to "https://www.bing.com/search?q=",
        "DuckDuckGo" to "https://duckduckgo.com/?q=",
        "Perplexity" to "https://www.perplexity.ai/search?q=",
        "Wikipedia (en)" to "https://en.wikipedia.org/wiki/Special:Search?search=",
        "Brave" to "https://search.brave.com/search?q=",
        "Ecosia" to "https://www.ecosia.org/search?q=",
        "Startpage" to "https://www.startpage.com/sp/search?query=",
        "Yahoo" to "https://search.yahoo.com/search?p=",
        "Qwant" to "https://www.qwant.com/?q=",
    )

@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
internal fun BrowserChrome(
    browser: GeckoBrowser,
    settings: AppSettings,
    dialog: String,
    open: (String) -> Unit,
) {
    val tab = browser.current
    val home = tab.surface == TabSurface.HOME
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.45f
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var field by remember(tab) { mutableStateOf(TextFieldValue(tab.url)) }
    val address = field.text
    val searchEngines = settings.providers()
    var engine by remember(tab) { mutableStateOf(settings.defaultEngine(tab.privateMode)) }
    var expanded by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf<GeckoView?>(null) }
    fun go(value: String) {
        focus.clearFocus()
        browser.navigate(value, engine)
        engine = settings.defaultEngine(tab.privateMode)
    }
    val voice = rememberVoiceInput { go(it) }
    val backdrop =
        when {
            tab.privateMode -> Color(0xff39215f)
            home -> Color.Transparent
            else -> colors.background
        }
    var editing by remember(tab) { mutableStateOf(false) }
    LaunchedEffect(tab, tab.url, editing) { if (!editing) field = TextFieldValue(tab.url) }
    LaunchedEffect(browser.focusAddress) {
        if (browser.focusAddress && dialog.isNotEmpty()) open("")
    }
    val allowPreview = settings.flag("previews", true) && !home && !tab.privateMode
    var reveal by remember(dialog) { mutableStateOf(false) }
    LaunchedEffect(tab, view, tab.url, tab.captureVersion, allowPreview, dialog == "Tabs") {
        if (dialog == "Tabs") return@LaunchedEffect
        if (!allowPreview) return@LaunchedEffect
        kotlinx.coroutines.delay(260)
        view?.let { takeTabPreview(it, tab, browser) }
        if (tab.previewImage == null) {
            kotlinx.coroutines.delay(850)
            view?.let { takeTabPreview(it, tab, browser) }
        }
    }
    LaunchedEffect(tab, dialog) {
        if (dialog == "Tabs") {
            editing = false
            if (allowPreview && view != null && tab.previewImage == null) {
                view?.let { takeTabPreview(it, tab, browser) { reveal = true } }
                kotlinx.coroutines.delay(240)
            }
            reveal = true
        }
    }
    if (dialog == "Tabs" && reveal) {
        TabGrid(browser, settings.flag("previews", true), settings, open) { open("") }
        return
    }
    val requester = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val bottom = settings.choice("locationBar", "Top") == "Bottom"
    val hidden = !home && !editing && tab.hideToolbar && settings.flag("hideBar", false)
    val translate = settings.toolEnabled("translations")
    val summarize = settings.toolEnabled("summaries")
    val shortcut =
        settings.choice("actionBar", "New tab").let {
            if (it == "Translate" && !translate || it == "Summarize page" && !summarize) "None"
            else it
        }
    val group = browser.tabs.filter { it.privateMode == tab.privateMode }
    fun select(target: GeckoTab) {
        if (allowPreview) view?.let { takeTabPreview(it, tab, browser) }
        focus.clearFocus()
        browser.activate(target)
    }
    fun share() {
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, tab.url),
                "Share",
            ),
        )
    }
    LaunchedEffect(browser.focusAddress, dialog) {
        if (browser.focusAddress && dialog.isEmpty()) {
            tab.hideToolbar = false
            withFrameNanos {}
            requester.requestFocus()
            keyboard?.show()
            browser.focusAddress = false
        }
    }
    BackHandler(editing) {
        focus.clearFocus()
        field = TextFieldValue(tab.url)
    }
    if (summarize && !home && dialog.isEmpty() && settings.flag("shake", false))
        ShakeSummary(settings.choice("sensitivity", "Medium")) { open("Summary") }
    PageTools(browser, settings, dialog) { open("") }
    if (summarize && dialog == "Summary")
        AlertDialog(
            onDismissRequest = { open("") },
            title = { Text("Page highlights") },
            text = {
                Text(
                    tab.highlights.ifBlank { "No article text found on this page." },
                    Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = { TextButton(onClick = { open("") }) { Text("Close") } },
        )
    if (
        translate &&
            !home &&
            (dialog == "Translate page" || (tab.offerTranslation && dialog.isEmpty() && !editing))
    ) {
        key(tab, tab.url) {
            TranslatePage(tab, settings) {
                tab.offerTranslation = false
                open("")
            }
        }
    }

    @Composable
    fun bar() {
        if (hidden) return
        val swipe =
            Modifier.pointerInput(tab, group, editing) {
                awaitEachGesture {
                    val start = awaitFirstDown(requireUnconsumed = false)
                    var end = start.position
                    do {
                        val event =
                            awaitPointerEvent(
                                androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                            )
                        val point = event.changes.firstOrNull { it.id == start.id } ?: break
                        end = point.position
                    } while (point.pressed)
                    val delta = end - start.position
                    if (
                        !editing &&
                            kotlin.math.abs(delta.x) > 64.dp.toPx() &&
                            kotlin.math.abs(delta.x) > kotlin.math.abs(delta.y) &&
                            settings.flag("swipe", true)
                    ) {
                        val index = group.indexOf(tab) + if (delta.x < 0) 1 else -1
                        group.getOrNull(index)?.let { select(it) }
                    } else if (
                        kotlin.math.abs(delta.y) > 50.dp.toPx() && settings.flag("vertical", true)
                    ) {
                        focus.clearFocus()
                        open("Tabs")
                    }
                }
            }

        val tint = if (tab.privateMode) Color.White else colors.onBackground
        Row(
            Modifier.fillMaxWidth()
                .then(swipe)
                .padding(start = if (home || editing) 6.dp else 0.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!home && !editing)
                IconButton(onClick = { browser.home() }, modifier = Modifier.width(40.dp)) {
                    Icon(Icons.Default.Home, "Home", Modifier.size(21.dp), tint = tint)
                }
            Box(
                Modifier.weight(1f)
                    .height(maxOf(34.dp, with(LocalDensity.current) { 28.sp.toDp() }))
                    .glassMotion()
                    .lens(22, if (dark) colors.surface else Color(0xffedf1f9), .92f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        IconButton(
                            onClick = { expanded = true },
                            modifier =
                                Modifier.width(if (home || editing) 42.dp else 32.dp).semantics {
                                    contentDescription = "Search options"
                                },
                        ) {
                            if (home)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ProviderIcon(engine, searchEngines[engine])
                                    Icon(
                                        Icons.Default.KeyboardArrowDown,
                                        null,
                                        Modifier.size(14.dp),
                                    )
                                }
                            else Icon(Icons.Default.Search, null, Modifier.size(17.dp))
                        }
                        DropdownMenu(expanded, { expanded = false }) {
                            Text("This time search in", Modifier.padding(16.dp))
                            (searchEngines.keys.filter {
                                    it == settings.defaultEngine(tab.privateMode) ||
                                        settings.flag("show_" + it, true)
                                } + listOf("Bookmarks", "Tabs", "History", "Search settings"))
                                .forEach { name ->
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            if (name in searchEngines)
                                                ProviderIcon(name, searchEngines[name])
                                            else
                                                Icon(
                                                    when (name) {
                                                        "Bookmarks" -> Icons.Default.Star
                                                        "History" -> Icons.Default.DateRange
                                                        "Tabs" -> Icons.Default.List
                                                        else -> Icons.Default.Settings
                                                    },
                                                    null,
                                                )
                                        },
                                        text = { Text(name) },
                                        onClick = {
                                            expanded = false
                                            if (name in searchEngines) {
                                                engine = name
                                                if (address == tab.url) field = TextFieldValue("")
                                                requester.requestFocus()
                                                keyboard?.show()
                                            } else open(name)
                                        },
                                    )
                                }
                        }
                    }
                    BasicTextField(
                        field,
                        { field = it },
                        modifier =
                            Modifier.weight(1f).focusRequester(requester).onFocusChanged {
                                if (it.isFocused && !editing && address == tab.url)
                                    field = TextFieldValue("")
                                editing = it.isFocused
                            },
                        singleLine = true,
                        textStyle =
                            MaterialTheme.typography.bodyMedium.copy(
                                color =
                                    if (editing && address == tab.url)
                                        Color(if (dark) 0xff87bdff else 0xff125ecc)
                                    else colors.onSurface,
                            ),
                        cursorBrush = SolidColor(colors.primary),
                        keyboardOptions =
                            KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go,
                            ),
                        keyboardActions = KeyboardActions(onGo = { go(address) }),
                        decorationBox = { inner ->
                            Box {
                                if (address.isEmpty())
                                    Text(
                                        if (editing) "Search $engine or type URL"
                                        else if (engine == "Google") "Search" else engine,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                inner()
                            }
                        },
                    )
                    if (
                        engine == "Google" &&
                            !settings.flag("blockTools", false) &&
                            settings.flag("lens", false) &&
                            (home || editing) &&
                            address.isEmpty()
                    )
                        IconButton(onClick = { go("https://lens.google.com/") }) {
                            Icon(Icons.Default.Search, "Google Lens")
                        }
                    if (!home && !editing)
                        IconButton(
                            onClick = { browser.reload() },
                            modifier = Modifier.width(36.dp),
                        ) {
                            Icon(Icons.Default.Refresh, "Refresh page", Modifier.size(20.dp))
                        }
                    else if (address.isNotBlank() && address != tab.url)
                        TextButton(
                            onClick = { go(address) },
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.width(48.dp),
                        ) {
                            Text("Go")
                        }
                    else if ((home || editing) && settings.toolEnabled("voice"))
                        IconButton(onClick = voice) {
                            Canvas(
                                Modifier.size(22.dp).semantics {
                                    contentDescription = "Voice search"
                                },
                            ) {
                                val w = size.width
                                val stroke =
                                    androidx.compose.ui.graphics.drawscope.Stroke(w * .085f)
                                drawRoundRect(
                                    colors.onSurface,
                                    androidx.compose.ui.geometry.Offset(w * .35f, w * .05f),
                                    androidx.compose.ui.geometry.Size(w * .3f, w * .53f),
                                    androidx.compose.ui.geometry.CornerRadius(w * .15f),
                                    style = stroke,
                                )
                                drawArc(
                                    colors.onSurface,
                                    0f,
                                    180f,
                                    false,
                                    androidx.compose.ui.geometry.Offset(w * .19f, w * .14f),
                                    androidx.compose.ui.geometry.Size(w * .62f, w * .62f),
                                    style = stroke,
                                )
                                drawLine(
                                    colors.onSurface,
                                    center.copy(y = w * .76f),
                                    center.copy(y = w * .98f),
                                    w * .085f,
                                )
                            }
                        }
                }
            }
            if (editing)
                IconButton(
                    onClick = {
                        focus.clearFocus()
                        browser.newTab(privateMode = tab.privateMode)
                        browser.focusAddress = true
                    },
                ) {
                    Icon(Icons.Default.Add, "New tab", tint = tint)
                }
            else if (!home && shortcut != "None" && shortcut != "Homepage")
                IconButton(
                    modifier = Modifier.width(40.dp),
                    onClick = {
                        when (shortcut) {
                            "Share" -> share()
                            "Add bookmark" -> {
                                settings.save(
                                    "bookmarks",
                                    listOf(tab.url) + settings.values("bookmarks"),
                                )
                                android.widget.Toast.makeText(
                                        context,
                                        "Bookmarked",
                                        android.widget.Toast.LENGTH_SHORT,
                                    )
                                    .show()
                            }
                            "Translate" -> open("Translate page")
                            "Homepage" -> browser.home()
                            "Back" -> browser.goBack(tab)
                            "Summarize page" -> open("Summary")
                            else -> browser.newTab(privateMode = tab.privateMode)
                        }
                    },
                ) {
                    Icon(
                        when (shortcut) {
                            "Share" -> Icons.Default.Share
                            "Add bookmark" -> Icons.Default.Star
                            "Translate" -> Icons.Default.Edit
                            "Homepage" -> Icons.Default.Home
                            "Back" -> Icons.Default.ArrowBack
                            "Summarize page" -> Icons.Default.List
                            else -> Icons.Default.Add
                        },
                        shortcut,
                        tint = tint,
                    )
                }
            if (!editing)
                IconButton(
                    onClick = {
                        open("Tabs")
                    },
                    modifier = Modifier.width(42.dp).semantics { contentDescription = "Tabs" },
                ) {
                    Text(
                        browser.tabs.count { it.privateMode == tab.privateMode }.toString(),
                        Modifier.border(1.8.dp, tint, RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp),
                        color = tint,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            if (!editing)
                IconButton(modifier = Modifier.width(36.dp), onClick = { open("Menu") }) {
                    Icon(Icons.Default.MoreVert, "Browser menu", tint = tint)
                }
        }
    }
    @Composable
    fun results() {
        if (editing && dialog.isEmpty())
            Box(
                Modifier.fillMaxSize().background(colors.background).clickable {
                    focus.clearFocus()
                },
            ) {
                Suggestions(
                    browser,
                    settings,
                    engine,
                    address,
                    { go(it) },
                    { focus.clearFocus() },
                ) {
                    field = TextFieldValue(it, androidx.compose.ui.text.TextRange(it.length))
                }
            }
    }
    val stripBottom = settings.choice("tabLocation", "Top") == "Bottom"
    @Composable
    fun strip() {
        if (!hidden && settings.flag("tabBar", false)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                group.forEach { item ->
                    FilterChip(
                        item === tab,
                        { select(item) },
                        {
                            Text(
                                item.title.ifBlank { item.url }.ifBlank { "New tab" },
                                Modifier.widthIn(max = 130.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        Modifier.padding(horizontal = 3.dp),
                    )
                }
            }
        }
    }
    Column(Modifier.fillMaxSize().background(backdrop)) {
        if (!stripBottom) strip()
        if (!bottom) bar()
        if (dialog == "Find in page") {
            var query by remember { mutableStateOf("") }
            DisposableEffect(tab) { onDispose { tab.session.finder.clear() } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    query,
                    {
                        query = it
                        if (it.isNotBlank()) tab.session.finder.find(it, 0)
                        else tab.session.finder.clear()
                    },
                    Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("Find in page") },
                )
                TextButton(
                    onClick = { tab.session.finder.find(query, 0) },
                    enabled = query.isNotBlank(),
                ) {
                    Text("Next")
                }
                IconButton(onClick = { open("") }) { Icon(Icons.Default.Close, "Close") }
            }
            BackHandler { open("") }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (home)
                Box(Modifier.fillMaxSize()) {
                    StartPage(browser, settings, dialog == "Add shortcut", open)
                }
            else {
                val domain = Uri.parse(tab.url).host.orEmpty().lowercase()
                val fill =
                    settings.flag("autofill", true) &&
                        (!tab.privateMode || settings.flag("privateFill", false)) &&
                        domain.isNotBlank() &&
                        settings.values("excludedFill").none {
                            domain == it || domain.endsWith("." + it)
                        }
                val typing by rememberUpdatedState(WindowInsets.isImeVisible)
                val touch =
                    Modifier.pointerInput(tab) {
                        awaitEachGesture {
                            val start = awaitFirstDown(false)
                            val atTop = !typing && tab.scrolled <= 0
                            var last = start.position
                            var single = true
                            do {
                                val event =
                                    awaitPointerEvent(
                                        androidx.compose.ui.input.pointer.PointerEventPass.Initial,
                                    )
                                if (event.changes.size > 1) single = false
                                val point = event.changes.firstOrNull { it.id == start.id } ?: break
                                last = point.position
                            } while (point.pressed)
                            val delta = last - start.position
                            if (
                                single &&
                                    atTop &&
                                    tab.scrolled <= 0 &&
                                    delta.y > 105.dp.toPx() &&
                                    kotlin.math.abs(delta.x) < 55.dp.toPx() &&
                                    settings.flag("pull", false)
                            )
                                browser.reload()
                            if (delta.y > 20.dp.toPx()) tab.hideToolbar = false
                        }
                    }
                AndroidView(
                    factory = { PageInput(it).also { v -> view = v } },
                    modifier = Modifier.fillMaxSize().then(touch),
                    update = { v ->
                        v.leaveToolbar = { if (editing) focus.clearFocus(force = true) }
                        v.compatibleSearch = settings.flag("searchIme", true)
                        v.privateTab = tab.privateMode
                        if (v.session !== tab.session) {
                            v.beforeSwitch()
                            v.releaseSession()
                            v.setAutofillEnabled(fill)
                            v.setSession(tab.session)
                        }
                        if (v.getAutofillEnabled() != fill) v.setAutofillEnabled(fill)
                        v.importantForAutofill =
                            if (fill) android.view.View.IMPORTANT_FOR_AUTOFILL_YES
                            else android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                    },
                    onRelease = {
                        it.leaveToolbar = {}
                        it.beforeSwitch()
                        it.releaseSession()
                        if (view === it) view = null
                    },
                )
                PageProgress(tab, Modifier.align(Alignment.TopCenter))
                if (
                    settings.flag("floating", true) &&
                        tab.videoPresent &&
                        tab.url.startsWith("http")
                ) {
                    val available =
                        tab.sources.values.count {
                            it.kind == "Video" || it.kind == "HLS" || it.kind == "DASH"
                        }
                    if (available > 0)
                        MediaHandle(if (tab.feedMode) tab.slots.size else available) {
                            open("Find media")
                        }
                }
            }
            results()
        }
        if (bottom) bar()
        if (stripBottom) strip()
        if (!hidden && !editing && settings.choice("layoutBar", "Simple") == "Expanded") {
            Row(
                Modifier.fillMaxWidth().background(colors.surface),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                IconButton(onClick = { browser.goBack(tab) }, enabled = browser.canReturn(tab)) {
                    Icon(Icons.Default.ArrowBack, "Back")
                }
                IconButton(onClick = { tab.session.goForward() }, enabled = tab.forward) {
                    Icon(Icons.Default.ArrowForward, "Forward")
                }
                IconButton(onClick = { open("Downloads") }) { DownloadGlyph(colors.onSurface) }
            }
        }
    }
    // Query the browser role outside the tap -> first frame path.
    var offerDefault by remember(context) { mutableStateOf(false) }
    val roleScope = rememberCoroutineScope()
    androidx.lifecycle.compose.LifecycleResumeEffect(context) {
        val job = roleScope.launch {
            offerDefault =
                withContext(Dispatchers.IO) {
                    val roles =
                        context.getSystemService(android.app.role.RoleManager::class.java)
                            ?: return@withContext false
                    val role = android.app.role.RoleManager.ROLE_BROWSER
                    runCatching { roles.isRoleAvailable(role) && !roles.isRoleHeld(role) }
                        .getOrDefault(false)
                }
        }
        onPauseOrDispose { job.cancel() }
    }
    if (dialog == "Menu") BrowserMenu(browser, settings, offerDefault, open)
}

@Composable
private fun PageProgress(tab: GeckoTab, modifier: Modifier) {
    val progress = tab.loadProgress
    if (progress < 100) {
        val value =
            androidx.compose.animation.core.animateFloatAsState(
                progress / 100f,
                label = "Page load",
            )
        Canvas(modifier.fillMaxWidth().height(3.dp)) {
            drawRect(Color(0xff368aff), size = size.copy(width = size.width * value.value))
        }
    }
}

@Composable
private fun MediaHandle(count: Int, onClick: () -> Unit) {
    var x by androidx.compose.runtime.saveable.rememberSaveable { mutableFloatStateOf(.94f) }
    var y by androidx.compose.runtime.saveable.rememberSaveable { mutableFloatStateOf(.94f) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val radius = with(LocalDensity.current) { 60.dp.toPx() }
        val w = (constraints.maxWidth - radius).coerceAtLeast(1f)
        val h = (constraints.maxHeight - radius).coerceAtLeast(1f)
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.offset { IntOffset((x * w).roundToInt(), (y * h).roundToInt()) }
                    .size(58.dp)
                    .pointerInput(w, h) {
                        detectDragGestures { change, delta ->
                            change.consume()
                            x = (x + delta.x / w).coerceIn(0f, 1f)
                            y = (y + delta.y / h).coerceIn(0f, 1f)
                        }
                    }
                    .glassMotion()
                    .lens(29, Color(0xff0577c8), .78f, 6)
                    .clickable(onClick = onClick)
                    .semantics { contentDescription = "Find media" },
        ) {
            BadgedBox(badge = { if (count > 0) Badge { Text(count.toString()) } }) {
                Canvas(Modifier.size(27.dp)) {
                    val pen = 2.2.dp.toPx()
                    fun stroke(x: Float, y: Float, u: Float, v: Float) =
                        drawLine(
                            Color.White,
                            androidx.compose.ui.geometry.Offset(size.width * x, size.height * y),
                            androidx.compose.ui.geometry.Offset(size.width * u, size.height * v),
                            pen,
                            StrokeCap.Round,
                        )
                    stroke(.5f, .10f, .5f, .67f)
                    stroke(.27f, .45f, .5f, .68f)
                    stroke(.73f, .45f, .5f, .68f)
                    stroke(.2f, .88f, .8f, .88f)
                }
            }
        }
    }
}

@Composable
internal fun DownloadGlyph(color: Color) {
    Canvas(Modifier.size(24.dp).semantics { contentDescription = "Downloads" }) {
        fun line(x: Float, y: Float, u: Float, v: Float) =
            drawLine(
                color,
                Offset(x, y) * size.width,
                Offset(u, v) * size.width,
                2.dp.toPx(),
                StrokeCap.Round,
            )
        line(.5f, .12f, .5f, .65f)
        line(.27f, .44f, .5f, .68f)
        line(.73f, .44f, .5f, .68f)
        line(.15f, .72f, .15f, .88f)
        line(.15f, .88f, .85f, .88f)
        line(.85f, .88f, .85f, .72f)
    }
}
